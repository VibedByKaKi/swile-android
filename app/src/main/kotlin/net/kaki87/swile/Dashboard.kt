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
                label = w.str("label").ifBlank { w.str("name").ifBlank { "Portefeuille" } },
                type = w.str("type"),
                balance = bal?.optDouble("value", 0.0) ?: 0.0,
                currency = bal?.optJSONObject("currency")?.optString("symbol", "€") ?: "€",
                dailyAvailable = daily?.let { if (it.has("value")) it.optDouble("value", 0.0) else null },
            )
        )
    }

    val pool = Executors.newFixedThreadPool(4)
    try {
        val futures = wallets.filter { it.id.isNotBlank() }.map { wallet ->
            pool.submit(Callable {
                try { fetchOperations(api, wallet.id) } catch (_: Exception) { emptyList() }
            })
        }
        val all = futures.flatMap { runCatching { it.get() }.getOrDefault(emptyList()) }
        val seen = HashSet<String>()
        val ops = all.filter { it.id.isBlank() || seen.add(it.id) }
            .sortedByDescending { it.date }
            .take(30)
        return SwileDashboard(wallets, ops)
    } finally {
        pool.shutdown()
    }
}

private fun fetchOperations(api: Api, walletId: String): List<OperationItem> {
    val json = api.getWalletOperations(walletId, per = 20)
    val items = json.optJSONArray("items") ?: json.optJSONArray("operations") ?: JSONArray()
    val out = mutableListOf<OperationItem>()
    for (i in 0 until items.length()) {
        val op = items.optJSONObject(i) ?: continue
        val amt = op.optJSONObject("amount")
        val label = op.str("name").ifBlank { op.str("message").ifBlank { op.str("displayType").ifBlank { "Opération" } } }
        var walletAmount: Double? = null
        var voucherAmount: Double? = null
        val txns = op.optJSONArray("transactions")
        if (txns != null) {
            for (j in 0 until txns.length()) {
                val t = txns.optJSONObject(j) ?: continue
                val tAmt = t.optJSONObject("amount")?.optDouble("value", 0.0) ?: 0.0
                val wType = t.optJSONObject("wallet")?.optString("type", "") ?: ""
                if (wType.contains("MEAL", true) || wType.contains("VOUCHER", true)) {
                    voucherAmount = (voucherAmount ?: 0.0) + tAmt
                } else if (wType.contains("CURRENCY", true) || wType.contains("WALLET", true) || wType.isNotBlank()) {
                    walletAmount = (walletAmount ?: 0.0) + tAmt
                }
            }
        }
        out.add(
            OperationItem(
                id = op.str("id"),
                label = label,
                date = op.str("date").ifBlank { op.str("createdAt") },
                amount = amt?.optDouble("value", 0.0) ?: 0.0,
                currency = amt?.optJSONObject("currency")?.optString("symbol", "€") ?: "€",
                walletAmount = walletAmount,
                voucherAmount = voucherAmount,
            )
        )
    }
    return out
}

fun fmtMoney(v: Double, sym: String = "€"): String = String.format(Locale.FRANCE, "%.2f %s", v, sym)
fun fmtDate(iso: String): String =
    Regex("""(\d{4})-(\d{2})-(\d{2})""").find(iso)?.destructured?.let { (y, m, d) -> "$d/$m/$y" } ?: iso
