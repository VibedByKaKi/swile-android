package net.kaki87.swile

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS = "balance_widget"
private const val SNAPSHOT_KEY = "snapshot"
private const val REFRESH_ACTION = "net.kaki87.swile.REFRESH_BALANCE_WIDGET"
private const val LABEL_ACTION = "net.kaki87.swile.REDRAW_BALANCE_WIDGET"
private const val LABEL_INTERVAL_MS = 60_000L

/** The wallets from the last successful load, so the widget can draw without a network call. */
object BalanceSnapshot {
    fun save(context: Context, wallets: List<WalletItem>, at: Long) {
        val json = JSONObject()
            .put("updatedAt", at)
            .put("wallets", JSONArray(wallets.map { it.toJson() }))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(SNAPSHOT_KEY, json.toString()).apply()
    }

    fun load(context: Context): Pair<List<WalletItem>, Long>? = try {
        val json = JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(SNAPSHOT_KEY, null) ?: return null)
        val wallets = json.optJSONArray("wallets") ?: return null
        val items = (0 until wallets.length()).mapNotNull { wallets.optJSONObject(it)?.toWalletItem() }
        items to json.optLong("updatedAt")
    } catch (_: Exception) {
        null
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(SNAPSHOT_KEY).apply()
    }
}

private fun WalletItem.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("label", label)
    .put("type", type)
    .put("balance", balance)
    .put("currency", currency)
    .put("dailyAvailable", dailyAvailable ?: JSONObject.NULL)

private fun JSONObject.toWalletItem(): WalletItem = WalletItem(
    id = str("id"),
    label = str("label"),
    type = str("type"),
    balance = optDouble("balance", 0.0),
    currency = optString("currency", "€"),
    dailyAvailable = if (isNull("dailyAvailable")) null else optDouble("dailyAvailable"),
)

/** Draws the Balance card's content into the home screen widget. */
object BalanceWidget {
    /** Called after the app loads wallets, so the widget shows the same numbers as the card. */
    fun onWalletsLoaded(context: Context, wallets: List<WalletItem>) {
        BalanceSnapshot.save(context, wallets, System.currentTimeMillis())
        renderAll(context)
        // Widgets placed before the label alarm existed only get it once wallets load.
        if (hasWidgets(context)) schedule(context)
    }

    private fun hasWidgets(context: Context): Boolean =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, BalanceWidgetProvider::class.java)).isNotEmpty()

    fun onSignedOut(context: Context) {
        BalanceSnapshot.clear(context)
        renderAll(context)
    }

    fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, BalanceWidgetProvider::class.java))
        if (ids.isNotEmpty()) manager.updateAppWidget(ids, buildViews(context))
    }

    /** Fetches the wallets in the background, as the widget's 15-minute refresh does. */
    fun refreshFromNetwork(context: Context) {
        val api = Api(Session(context))
        val wallets = runCatching { parseWallets(api.getWallets()) }
            .recoverCatching { e ->
                if (e is ApiException && e.status == 401 && api.refresh()) parseWallets(api.getWallets()) else throw e
            }
            .getOrNull() ?: return
        onWalletsLoaded(context, wallets)
    }

    /** Fetches wallets every 15 minutes and redraws the "Last updated" label every minute. */
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            refreshIntent(context),
        )
        alarms.setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME,
            SystemClock.elapsedRealtime() + LABEL_INTERVAL_MS,
            LABEL_INTERVAL_MS,
            labelIntent(context),
        )
    }

    fun cancelSchedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(refreshIntent(context))
        alarms.cancel(labelIntent(context))
    }

    private fun refreshIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, BalanceWidgetRefreshReceiver::class.java).setAction(REFRESH_ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun labelIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        2,
        Intent(context, BalanceWidgetRefreshReceiver::class.java).setAction(LABEL_ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun buildViews(context: Context): RemoteViews {
        Palette.init(context)
        val views = RemoteViews(context.packageName, R.layout.widget_balance)
        views.setInt(R.id.logo, "setColorFilter", Palette.ACCENT)
        views.setInt(R.id.reload, "setColorFilter", Palette.ACCENT)
        views.setTextColor(R.id.updated, Palette.MUTED)
        views.setTextColor(R.id.message, Palette.MUTED)
        views.setOnClickPendingIntent(
            R.id.root,
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        // The reload button fetches wallets in the background, the same as the 15-minute refresh.
        views.setOnClickPendingIntent(
            R.id.reload,
            PendingIntent.getBroadcast(
                context,
                1,
                Intent(context, BalanceWidgetRefreshReceiver::class.java).setAction(REFRESH_ACTION),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )

        val snapshot = BalanceSnapshot.load(context)
        if (snapshot == null) {
            views.setViewVisibility(R.id.updated, View.GONE)
            views.setViewVisibility(R.id.rows, View.GONE)
            views.setViewVisibility(R.id.bar, View.GONE)
            views.setViewVisibility(R.id.message, View.VISIBLE)
            views.setTextViewText(R.id.message, "Open Swile to load your balances.")
            return views
        }

        val (wallets, at) = snapshot
        val summary = balanceSummary(wallets)
        views.setViewVisibility(R.id.updated, View.VISIBLE)
        views.setTextViewText(R.id.updated, "Last updated ${relativeTime(at)}")

        views.removeAllViews(R.id.rows)
        summary.rows.forEach { (label, value) ->
            val row = RemoteViews(context.packageName, R.layout.widget_balance_row)
            row.setTextViewText(R.id.label, label)
            row.setTextColor(R.id.label, Palette.MUTED)
            row.setTextViewText(R.id.value, value)
            row.setTextColor(R.id.value, Palette.TEXT)
            views.addView(R.id.rows, row)
        }
        views.setViewVisibility(R.id.rows, View.VISIBLE)

        val hasRows = wallets.isNotEmpty()
        views.setViewVisibility(R.id.message, if (hasRows) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.message, "No wallets found.")
        if (hasRows && summary.combined > 0.0) {
            views.setImageViewBitmap(R.id.bar, barBitmap(context, summary))
            views.setViewVisibility(R.id.bar, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.bar, View.GONE)
        }
        return views
    }

    /** Renders the same bar view as the card, into a bitmap that RemoteViews can show. */
    private fun barBitmap(context: Context, summary: BalanceSummary): Bitmap {
        val width = context.dp(240)
        val height = context.dp(14)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val bar = BalanceBar(context, summary.voucherUsable, summary.voucherTotal, summary.walletUsable, summary.combined)
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        bar.layout(0, 0, width, height)
        bar.draw(Canvas(bitmap))
        return bitmap
    }
}

class BalanceWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { manager.updateAppWidget(it, BalanceWidget.buildViews(context)) }
    }

    override fun onEnabled(context: Context) {
        BalanceWidget.schedule(context)
    }

    override fun onDisabled(context: Context) {
        BalanceWidget.cancelSchedule(context)
    }
}

class BalanceWidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == LABEL_ACTION) {
            // Redraws from the stored snapshot only, so the label moves without a network call.
            BalanceWidget.renderAll(context)
            return
        }
        val pending = goAsync()
        Thread {
            try {
                BalanceWidget.refreshFromNetwork(context.applicationContext)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
