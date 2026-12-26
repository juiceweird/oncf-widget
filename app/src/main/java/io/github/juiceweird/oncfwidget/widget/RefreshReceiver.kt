package io.github.juiceweird.oncfwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.juiceweird.oncfwidget.data.Snapshot

/**
 * Handles taps on the widget's refresh and swap buttons. Both save/queue work and return
 * immediately; the actual network fetch happens in [RefreshWorker].
 */
class RefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val store = WidgetStore(context)
        when (intent.action) {
            ACTION_REFRESH -> {
                val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
                // Keep the current view untouched while fetching. The completed job publishes
                // the changed entries and freshness line together.
                if (!RefreshWorker.enqueue(context, widgetId)) {
                    val snapshot = store.snapshot(widgetId) ?: Snapshot(origin = config.origin, dest = config.dest)
                    WidgetViews.finishRefresh(context, widgetId, config, snapshot, snapshot)
                }
            }

            ACTION_SWAP -> {
                val config = (store.config(widgetId) ?: WidgetConfig.DEFAULT).swapped()
                RecheckScheduler.cancel(context, widgetId)
                store.saveConfig(widgetId, config)
                // The old rows belong to the opposite direction, so never leave them on screen.
                val placeholder = Snapshot(origin = config.origin, dest = config.dest)
                store.saveSnapshot(widgetId, placeholder)
                WidgetViews.update(context, widgetId, config, placeholder, refreshing = true)
                if (!RefreshWorker.enqueue(context, widgetId)) {
                    WidgetViews.finishRefresh(context, widgetId, config, placeholder, placeholder)
                }
            }

            else -> Unit
        }
    }

    companion object {
        const val ACTION_REFRESH = "io.github.juiceweird.oncfwidget.action.REFRESH"
        const val ACTION_SWAP = "io.github.juiceweird.oncfwidget.action.SWAP"
        const val EXTRA_WIDGET_ID = "io.github.juiceweird.oncfwidget.extra.WIDGET_ID"

        fun pendingIntent(context: Context, widgetId: Int, action: String): PendingIntent {
            val intent = Intent(context, RefreshReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_WIDGET_ID, widgetId)
            val slot = if (action == ACTION_SWAP) 2 else 1
            return PendingIntent.getBroadcast(
                context,
                (widgetId shl 2) or slot,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
