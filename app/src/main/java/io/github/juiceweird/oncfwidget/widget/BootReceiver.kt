package io.github.juiceweird.oncfwidget.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.juiceweird.oncfwidget.data.Snapshot

/**
 * AlarmManager forgets alarms across reboots and app updates, so re-arm the after-departure
 * check for every widget from its stored snapshot.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                val store = WidgetStore(context)
                val appContext = context.applicationContext
                for (widgetId in WidgetViews.placedWidgetIds(appContext)) {
                    val config = store.config(widgetId) ?: continue
                    val snapshot = store.snapshot(widgetId) ?: Snapshot(origin = config.origin, dest = config.dest)
                    // The widget service needs a complete baseline after a reboot or app update.
                    WidgetViews.update(appContext, widgetId, config, snapshot)
                    RecheckScheduler.schedule(appContext, widgetId, snapshot.visibleFor(config.brands))
                }
            }
        }
    }
}
