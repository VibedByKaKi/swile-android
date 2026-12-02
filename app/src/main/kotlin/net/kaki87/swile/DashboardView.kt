package net.kaki87.swile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout

fun Context.dashboardView(d: SwileDashboard) = column().apply {
    val voucher = d.wallets.firstOrNull { it.type.contains("MEAL", true) || it.type.contains("VOUCHER", true) }
    val wallet = d.wallets.firstOrNull { it.type.contains("CURRENCY", true) || it.type.contains("WALLET", true) }
        ?: d.wallets.firstOrNull { it != voucher }

    val voucherTotal = voucher?.balance ?: 0.0
    val voucherUsable = voucher?.dailyAvailable ?: voucherTotal
    val walletUsable = wallet?.balance ?: 0.0
    val combined = voucherUsable + walletUsable

    addView(card("Balance") {
        if (d.wallets.isEmpty()) {
            note("Aucun portefeuille trouvé.")
        } else {
            if (wallet != null) row("Personal wallet", "${fmtMoney(walletUsable, wallet.currency)} usable")
            if (voucher != null) row("Meal vouchers", "${fmtMoney(voucherTotal, voucher.currency)} total, ${fmtMoney(voucherUsable, voucher.currency)} usable")
            if (voucher != null || wallet != null) row("Combined", "${fmtMoney(combined, voucher?.currency ?: wallet?.currency ?: "€")} usable")
            if (combined > 0.0) {
                addView(BalanceBar(context, voucherUsable, voucherTotal, walletUsable, combined).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dp(14)).apply {
                        topMargin = context.dp(12)
                    }
                })
            }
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

private class BalanceBar(
    context: Context,
    private val voucherUsable: Double,
    private val voucherTotal: Double,
    private val walletUsable: Double,
    private val combined: Double,
) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.DIVIDER }
    private val voucherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5B8DEF.toInt() }
    private val walletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.ACCENT }
    private val rect = RectF()
    private val path = Path()

    private fun drawRound(canvas: Canvas, r: RectF, radii: FloatArray, paint: Paint) {
        path.reset()
        path.addRoundRect(r, radii, Path.Direction.CW)
        canvas.drawPath(path, paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = height / 2f
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, r, r, bgPaint)
        if (combined <= 0.0) return

        val voucherW = (width * (voucherUsable / combined)).toFloat()
        val walletW = width - voucherW
        val leftR = floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        val rightR = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        val bothR = floatArrayOf(r, r, r, r, r, r, r, r)

        // voucher portion: filled proportionally to usable amount of the day
        if (voucherW > 0f) {
            val fill = if (voucherTotal > 0.0) (voucherUsable / voucherTotal).coerceIn(0.0, 1.0) else 1.0
            val fillW = (voucherW * fill).toFloat()
            voucherPaint.alpha = 90
            rect.set(0f, 0f, voucherW, height.toFloat())
            drawRound(canvas, rect, leftR, voucherPaint)
            voucherPaint.alpha = 255
            if (fillW > 0f) {
                rect.set(0f, 0f, fillW, height.toFloat())
                drawRound(canvas, rect, if (fillW >= voucherW - 1f) leftR else bothR, voucherPaint)
            }
        }

        // wallet portion: always filled
        if (walletW > 0f) {
            rect.set(voucherW, 0f, width.toFloat(), height.toFloat())
            drawRound(canvas, rect, if (voucherW > 0f) rightR else bothR, walletPaint)
        }
    }
}
