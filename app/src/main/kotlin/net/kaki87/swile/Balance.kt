package net.kaki87.swile

/** The rows and bar values shown by the Balance card and the home screen widget. */
data class BalanceSummary(
    val rows: List<Pair<String, String>>,
    val voucherTotal: Double,
    val voucherUsable: Double,
    val walletUsable: Double,
    val combined: Double,
)

fun balanceSummary(wallets: List<WalletItem>): BalanceSummary {
    val voucher = wallets.firstOrNull { it.type.contains("MEAL", true) || it.type.contains("VOUCHER", true) }
    val wallet = wallets.firstOrNull { it.type.contains("CURRENCY", true) || it.type.contains("WALLET", true) }
        ?: wallets.firstOrNull { it != voucher }

    val voucherTotal = voucher?.balance ?: 0.0
    val voucherUsable = voucher?.dailyAvailable ?: voucherTotal
    val walletTotal = wallet?.balance ?: 0.0
    // Without usable meal vouchers, the personal wallet cannot be spent either.
    val walletUsable = if (voucherUsable <= 0.0) 0.0 else walletTotal
    val combined = voucherUsable + walletUsable

    val rows = buildList {
        if (wallet != null) add("Personal wallet" to "${fmtMoney(walletTotal, wallet.currency)} total, ${fmtMoney(walletUsable, wallet.currency)} usable")
        if (voucher != null) add("Meal vouchers" to "${fmtMoney(voucherTotal, voucher.currency)} total, ${fmtMoney(voucherUsable, voucher.currency)} usable")
        if (voucher != null || wallet != null) add("Combined" to "${fmtMoney(combined, voucher?.currency ?: wallet?.currency ?: "€")} usable")
    }
    return BalanceSummary(rows, voucherTotal, voucherUsable, walletUsable, combined)
}
