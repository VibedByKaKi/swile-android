package net.kaki87.swile

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.net.URL

fun Context.dashboardView(d: SwileDashboard, authToken: String? = null, updatedAt: Long = System.currentTimeMillis()) = column().apply {
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
    val voucher = d.wallets.firstOrNull { it.type.contains("MEAL", true) || it.type.contains("VOUCHER", true) }
    val wallet = d.wallets.firstOrNull { it.type.contains("CURRENCY", true) || it.type.contains("WALLET", true) }
        ?: d.wallets.firstOrNull { it != voucher }

    val voucherTotal = voucher?.balance ?: 0.0
    val voucherUsable = voucher?.dailyAvailable ?: voucherTotal
    val walletUsable = wallet?.balance ?: 0.0
    val combined = voucherUsable + walletUsable

    val updated = text("", 12f, Palette.MUTED).apply {
        gravity = Gravity.END
        textAlignment = View.TEXT_ALIGNMENT_TEXT_END
        keepRelativeTime(updatedAt)
    }
    addView(card("Balance", trailing = updated) {
        if (d.wallets.isEmpty()) {
            note("No wallets found.")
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

    addView(card("Operations history") {}.apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            setMargins(dp(12), dp(6), dp(12), dp(12))
        }
        if (d.operations.isEmpty()) {
            note("No operations.")
        } else {
            addView(android.widget.ScrollView(context).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                isVerticalScrollBarEnabled = true
                addView(column().apply {
                    d.operations.forEachIndexed { idx, op ->
                        if (idx > 0) divider()
                        addView(operationRow(op, authToken))
                    }
                })
            })
        }
    })
}

// Category names are the snake_case serial names of the Swile BackendOperationCategoryIcon enum.
// Icons follow the original app's DSIcon mapping.
private fun categoryIcon(category: String?): Int = when (category?.lowercase()?.replace("-", "_")) {
    "meal_voucher" -> R.drawable.ic_fork_knife_ds
    "gift", "pot" -> R.drawable.ic_gift_ds
    "currency", "emission", "decommission", "expiration" -> R.drawable.ic_wallet_ds
    "credit_card" -> R.drawable.ic_card_ds
    "wire_transfer" -> R.drawable.ic_bank_ds
    "refund", "cashback" -> R.drawable.ic_refund_ds
    "pending" -> R.drawable.ic_time_ds
    "pizza" -> R.drawable.ic_pizza_ds
    "sushi" -> R.drawable.ic_sushi_ds
    "market" -> R.drawable.ic_supermarket_ds
    "burger" -> R.drawable.ic_burger_ds
    "bakery" -> R.drawable.ic_croissant_ds
    "butchery" -> R.drawable.ic_chopper_knife_ds
    "restaurant" -> R.drawable.ic_grocery_ds
    "error" -> R.drawable.ic_error_ds
    "donation" -> R.drawable.ic_donation_ds
    "shopping" -> R.drawable.ic_shopping_bag_ds
    "mobility", "bike" -> R.drawable.ic_bike_ds
    "train" -> R.drawable.ic_subway_ds
    "car" -> R.drawable.ic_car_rental_ds
    "scooter" -> R.drawable.ic_scooter_ds
    "invoice", "receipt" -> R.drawable.ic_receipt_ds
    "fuel" -> R.drawable.ic_fuel_ds
    "update" -> R.drawable.ic_update_ds
    "holiday" -> R.drawable.ic_holiday_voucher_ds
    "spare_change" -> R.drawable.ic_spare_change_ds
    else -> R.drawable.ic_receipt_ds
}

/** Keeps "Last updated …" current while the view is on screen, redrawing every 30 seconds. */
private fun TextView.keepRelativeTime(at: Long) {
    val refresh = object : Runnable {
        override fun run() {
            text = "Last updated ${relativeTime(at)}"
            postDelayed(this, 30_000)
        }
    }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            refresh.run()
        }

        override fun onViewDetachedFromWindow(v: View) {
            removeCallbacks(refresh)
        }
    })
}

private fun relativeTime(at: Long): String {
    val diff = ((System.currentTimeMillis() - at) / 1000).coerceAtLeast(0)
    return when {
        diff < 60 -> "just now"
        diff < 3600 -> "${diff / 60} min ago"
        diff < 86400 -> "${diff / 3600} h ago"
        else -> "${diff / 86400} d ago"
    }
}

private fun Context.operationRow(op: OperationItem, authToken: String?): LinearLayout = column().apply {
    setPadding(0, dp(8), 0, dp(8))
    setOnClickListener { showRawOperation(op) }

    addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        val iconSize = dp(36)
        val iconPad = dp(8)
        val iconRes = categoryIcon(op.iconCategory)
        val iconWrap = android.widget.FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply { marginEnd = dp(10) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Palette.DIVIDER)
            }
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        iconWrap.addView(ImageView(context).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(iconSize, iconSize)
            setPadding(iconPad, iconPad, iconPad, iconPad)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageResource(iconRes)
            imageTintList = android.content.res.ColorStateList.valueOf(Palette.TEXT)
        })
        val iconImg = ImageView(context).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(iconSize, iconSize)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        iconWrap.addView(iconImg)
        addView(iconWrap)
        loadIcon(iconImg, op.iconUrl, authToken)

        addView(text(op.label, 14f, Palette.TEXT, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (op.date.isNotBlank()) {
            addView(text(fmtDate(op.date), 12f, Palette.MUTED).apply {
                gravity = Gravity.END
                textAlignment = View.TEXT_ALIGNMENT_TEXT_END
            })
        }
    })

    addView(LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(6), 0, 0)

        fun pair(label: String, value: String) = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(context.text(label, 12f, Palette.MUTED))
            addView(context.text(" $value", 13f, Palette.TEXT))
        }

        val left = pair("Meal vouchers", fmtSignedMoney(op.voucherAmount ?: 0.0, op.currency))
        val mid = pair("Wallet", fmtSignedMoney(op.walletAmount ?: 0.0, op.currency))
        val right = pair("Total", fmtSignedMoney(op.amount, op.currency))

        addView(left)
        addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) })
        addView(mid)
        addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) })
        addView(right)
    })
}

private fun Context.showRawOperation(op: OperationItem) {
    val body = text(op.raw.toString(2), 12f, Palette.TEXT).apply {
        typeface = android.graphics.Typeface.MONOSPACE
        setTextIsSelectable(true)
        setPadding(dp(16), dp(8), dp(16), dp(8))
    }
    val dialog = android.app.AlertDialog.Builder(this)
        .setTitle(op.label)
        .setView(android.widget.ScrollView(this).apply { addView(body) })
        .setNegativeButton("Copy", null)
        .setPositiveButton("Close", null)
        .show()
    // Null listeners keep Copy from dismissing the dialog, so the JSON stays on screen.
    dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
        copy(body.text.toString(), "Operation copied")
    }
}

private fun loadIcon(view: ImageView, url: String?, authToken: String?) {
    if (url.isNullOrBlank()) return
    Thread {
        try {
            val conn = URL(url).openConnection() as java.net.HttpURLConnection
            if (!authToken.isNullOrBlank()) conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
            conn.disconnect()
            if (bmp == null) return@Thread
            view.post {
                view.background = null
                view.setImageBitmap(bmp)
            }
        } catch (_: Exception) {
        }
    }.start()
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
