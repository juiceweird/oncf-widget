package io.github.juiceweird.oncfwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.github.juiceweird.oncfwidget.data.Snapshot

/** Pins a widget after its route and appearance have been configured in the app. */
object WidgetPin {
    fun request(context: Context, config: WidgetConfig): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false

        val callbackIntent = Intent(context, WidgetPinReceiver::class.java)
            .setAction(ACTION_PINNED)
            .setData(Uri.parse("oncfwidget://pin/${System.nanoTime()}"))
            .putExtra(EXTRA_CONFIG, config.toJson())
        val callback = PendingIntent.getBroadcast(
            context,
            0,
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val requested = manager.requestPinAppWidget(WidgetViews.provider(context), null, callback)
        if (!requested) callback.cancel()
        return requested
    }

    internal const val ACTION_PINNED = "io.github.juiceweird.oncfwidget.action.WIDGET_PINNED"
    internal const val EXTRA_CONFIG = "io.github.juiceweird.oncfwidget.extra.WIDGET_CONFIG"
}

/** Applies the pre-pin draft as soon as the launcher returns the newly allocated widget ID. */
class WidgetPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WidgetPin.ACTION_PINNED) return
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val config = intent.getStringExtra(WidgetPin.EXTRA_CONFIG)?.let(WidgetConfig::fromJson) ?: return
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        val store = WidgetStore(context)
        val snapshot = Snapshot(origin = config.origin, dest = config.dest)
        store.saveConfig(widgetId, config)
        store.saveSnapshot(widgetId, snapshot)
        WidgetViews.update(context, widgetId, config, snapshot, refreshing = true)
        RefreshWorker.enqueue(context, widgetId)
    }
}
