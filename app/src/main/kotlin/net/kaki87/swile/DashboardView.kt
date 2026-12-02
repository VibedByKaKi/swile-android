package net.kaki87.swile

import android.content.Context
import android.widget.LinearLayout

fun Context.dashboardView(d: SwileDashboard) = column().apply {
    val voucher = d.wallets.firstOrNull { it.type.contains("MEAL", true) || it.type.contains("VOUCHER", true) }
    val wallet = d.wallets.firstOrNull { it.type.contains("CURRENCY", true) || it.type.contains("WALLET", true) }
        ?: d.wallets.firstOrNull { it != voucher }

    addView(card("Soldes") {
        if (d.wallets.isEmpty()) {
            note("Aucun portefeuille trouvé.")
        } else {
            d.wallets.forEach { w ->
                subtitle(w.label)
                row("Type", typeLabel(w.type))
                row("Solde", fmtMoney(w.balance, w.currency))
                if (w.dailyAvailable != null) {
                    row("Plafond journalier restant", fmtMoney(w.dailyAvailable, w.currency))
                }
            }
        }
    })

    addView(card("Plafond journalier") {
        val voucherDaily = voucher?.dailyAvailable
        if (voucherDaily != null) {
            row("Restant titres-resto", fmtMoney(voucherDaily, voucher.currency))
            val walletBal = wallet?.balance ?: 0.0
            val combined = voucherDaily + walletBal
            row("Titres-resto + portefeuille", fmtMoney(combined, voucher.currency))
        } else {
            note("Aucun plafond journalier titres-resto disponible.")
        }
    })

    addView(card("Historique des opérations") {
        if (d.operations.isEmpty()) {
            note("Aucune opération.")
        } else {
            d.operations.forEachIndexed { idx, op ->
                if (idx > 0) divider()
                subtitle(op.label)
                if (op.date.isNotBlank()) row("Date", fmtDate(op.date))
                row("Montant", fmtMoney(op.amount, op.currency))
                if (op.voucherAmount != null) row("Titres-resto", fmtMoney(op.voucherAmount, op.currency))
                if (op.walletAmount != null) row("Portefeuille", fmtMoney(op.walletAmount, op.currency))
            }
        }
    })
}

private fun typeLabel(type: String): String = when {
    type.contains("MEAL", true) || type.contains("VOUCHER", true) -> "Titres-resto"
    type.contains("CURRENCY", true) -> "Portefeuille"
    type.contains("GIFT", true) -> "Cadeaux"
    type.contains("MOBILITY", true) -> "Mobilité"
    type.isBlank() -> "Inconnu"
    else -> type
}
