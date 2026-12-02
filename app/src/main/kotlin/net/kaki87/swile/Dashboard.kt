package net.kaki87.swile

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors

data class WalletItem(
    val id: String,
    val label: String,
    val type: String,
    val balance: Double,
    val currency: String,
    val dailyAvailable: Double?,
)

data class OperationItem(
    val id: String,
    val label: String,
    val date: String,
    val amount: Double,
    val currency: String,
    val walletAmount: Double?,
    val voucherAmount: Double?,
    val iconUrl: String?,
    val iconCategory: String?,
    val raw: JSONObject,
)

data class SwileDashboard(
    val wallets: List<WalletItem>,
    val operations: List<OperationItem>,
)

fun loadSwileDashboard(api: Api): SwileDashboard {
    val walletsJson = api.getWallets()
    val walletsArr = walletsJson.optJSONArray("wallets") ?: JSONArray()
    val wallets = mutableListOf<WalletItem>()
    for (i in 0 until walletsArr.length()) {
        val w = walletsArr.optJSONObject(i) ?: continue
        val bal = w.optJSONObject("balance")
        val daily = w.optJSONObject("dailyAvailableBalance")
        wallets.add(
            WalletItem(
                id = w.str("id"),
                label = w.str("label").ifBlank { w.str("name").ifBlank { "Wallet" } },
                type = w.str("type"),
                balance = bal?.optDouble("value", 0.0) ?: 0.0,
                currency = bal?.optJSONObject("currency")?.optString("symbol", "€") ?: "€",
                dailyAvailable = daily?.let { if (it.has("value")) it.optDouble("value", 0.0) else null },
            )
        )
    }

    var ops = runCatching { fetchOperations(api.getUserOperations(per = 30)) }.getOrElse { e ->
        if (e is ApiException && e.status == 401) throw e
        emptyList()
    }
    if (ops.isEmpty()) {
        ops = runCatching { fetchOperations(api.getUserOperationsV3(per = 30)) }.getOrElse { e ->
            if (e is ApiException && e.status == 401) throw e
            emptyList()
        }
    }
    if (ops.isEmpty()) {
        ops = fetchOperationsPerWallet(api, wallets)
    }
    return SwileDashboard(wallets, ops)
}

private fun fetchOperations(json: JSONObject): List<OperationItem> {
    val items = json.optJSONArray("items") ?: json.optJSONArray("operations") ?: JSONArray()
    val out = mutableListOf<OperationItem>()
    for (i in 0 until items.length()) {
        val op = items.optJSONObject(i) ?: continue
        val amtObj = op.optJSONObject("amount")
        val amtCurrencyObj = amtObj?.optJSONObject("currency")
        val amtIsCents = amtCurrencyObj?.has("iso_3") == true
        val rawAmt = when {
            amtObj != null -> amtObj.optDouble("value", 0.0)
            op.has("amount") -> op.optDouble("amount", 0.0)
            else -> 0.0
        }
        val amtValue = if (amtIsCents) rawAmt / 100.0 else rawAmt
        val amtCurrency = amtCurrencyObj?.optString("symbol", "€")
            ?: op.optJSONObject("currency")?.optString("symbol", "€") ?: "€"
        val label = op.str("name").ifBlank { op.str("message").ifBlank { op.str("displayType").ifBlank { op.str("display_type").ifBlank { "Operation" } } } }
        var walletAmount: Double? = null
        var voucherAmount: Double? = null
        val txns = op.optJSONArray("transactions")
        if (txns != null) {
            for (j in 0 until txns.length()) {
                val t = txns.optJSONObject(j) ?: continue
                val tAmtObj = t.optJSONObject("amount")
                val tCents = tAmtObj?.optJSONObject("currency")?.has("iso_3") == true
                val tRaw = tAmtObj?.optDouble("value", 0.0) ?: 0.0
                val tAmt = if (tCents) tRaw / 100.0 else tRaw
                val wType = t.optJSONObject("wallet")?.optString("type", "") ?: ""
                if (wType.contains("MEAL", true) || wType.contains("VOUCHER", true)) {
                    voucherAmount = (voucherAmount ?: 0.0) + tAmt
                } else if (wType.contains("CURRENCY", true) || wType.contains("WALLET", true) || wType.isNotBlank()) {
                    walletAmount = (walletAmount ?: 0.0) + tAmt
                }
            }
        }
        // The original app draws the list row from large_icon, not small_icon.
        val iconObj = op.optJSONObject("large_icon") ?: op.optJSONObject("largeIcon")
        val iconUrl = iconObj?.str("url")?.ifBlank { null }
        val iconCategory = iconObj?.str("category")?.ifBlank { null }
        out.add(
            OperationItem(
                id = op.str("id"),
                label = label,
                date = op.str("date").ifBlank { op.str("createdAt") },
                amount = amtValue,
                currency = amtCurrency,
                walletAmount = walletAmount,
                voucherAmount = voucherAmount,
                iconUrl = iconUrl,
                iconCategory = iconCategory,
                raw = op,
            )
        )
    }
    return out
}

// Same page size and endpoint the dashboard uses. list-user-operations rejects this app's API version.
private const val EXPORT_PAGE_SIZE = 30
private const val EXPORT_MAX_PAGES = 500

/**
 * Pages through every user operation through the v3 endpoint and returns the raw objects.
 * Paging stops when a page is empty, a page only repeats operations already seen, or the response
 * has no string key named like a cursor. The last operation gets an export_debug property describing how paging ended.
 */
fun loadAllOperations(api: Api): JSONArray {
    val all = JSONArray()
    val seen = HashSet<String>()
    var cursor: String? = null
    var note: String? = null
    for (page in 0 until EXPORT_MAX_PAGES) {
        val json = api.getUserOperationsV3(cursor, per = EXPORT_PAGE_SIZE)
        val items = json.optJSONArray("items") ?: json.optJSONArray("operations") ?: JSONArray()
        val fresh = (0 until items.length())
            .mapNotNull { items.optJSONObject(it) }
            .filter { seen.add(it.str("id").ifBlank { it.toString() }) }
        if (fresh.isEmpty()) {
            if (cursor != null) note = "Page ${page + 1} gave no new operations. Sent cursor: $cursor"
            break
        }
        fresh.forEach { all.put(it) }
        val cursorKey = json.keys().asSequence()
            .firstOrNull { (it.contains("cursor", true) || it.contains("next", true)) && (json.opt(it) as? String)?.isNotBlank() == true }
        cursor = cursorKey?.let { json.optString(it) }
        if (cursor == null) {
            note = "No cursor in response keys: ${json.keys().asSequence().toList()}"
            break
        }
        note = "Cursor key: $cursorKey"
    }
    note?.let { all.optJSONObject(all.length() - 1)?.put("export_debug", it) }
    return all
}

private fun fetchOperations(api: Api, walletId: String): List<OperationItem> =
    fetchOperations(api.getWalletOperations(walletId, per = 20))

private fun fetchOperationsPerWallet(api: Api, wallets: List<WalletItem>): List<OperationItem> {
    val pool = Executors.newFixedThreadPool(4)
    try {
        val futures = wallets.filter { it.id.isNotBlank() }.map { wallet ->
            pool.submit(Callable<List<OperationItem>> {
                try {
                    fetchOperations(api.getWalletOperations(wallet.id, per = 20))
                } catch (e: ApiException) {
                    if (e.status == 401) throw e
                    emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
            })
        }
        val all = mutableListOf<OperationItem>()
        for (f in futures) {
            try {
                all.addAll(f.get())
            } catch (e: java.util.concurrent.ExecutionException) {
                val cause = e.cause
                if (cause is ApiException && cause.status == 401) throw cause
            }
        }
        val seen = HashSet<String>()
        return all.filter { it.id.isBlank() || seen.add(it.id) }.sortedByDescending { it.date }.take(30)
    } finally {
        pool.shutdown()
    }
}

fun fmtMoney(v: Double, sym: String = "€"): String = String.format(Locale.US, "%.2f %s", v, sym)
fun fmtSignedMoney(v: Double, sym: String = "€"): String = (if (v > 0) "+" else "") + fmtMoney(v, sym)
fun fmtDate(iso: String): String {
    val d = Regex("""(\d{4})-(\d{2})-(\d{2})""").find(iso)?.destructured?.let { (y, m, day) -> "$day/$m/$y" } ?: return iso
    val t = Regex("""T(\d{2}):(\d{2}(?::\d{2})?)""").find(iso)?.destructured?.let { (h, rest) -> "$h:$rest" }
    return if (t != null) "$d $t" else d
}
