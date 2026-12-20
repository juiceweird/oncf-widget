package io.github.juiceweird.oncfwidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import androidx.work.WorkManager
import io.github.juiceweird.oncfwidget.data.Snapshot

/**
 * Entry point for the home-screen widget. A newly placed widget gets the default Kénitra ->
 * Salé Ville route right away and is refreshed immediately; every later update comes from the
 * refresh button or the single after-departure check scheduled by [RefreshWorker].
 */
class OncfWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val store = WidgetStore(context)
        for (widgetId in appWidgetIds) {
            val config = store.config(widgetId) ?: WidgetConfig.DEFAULT.also { store.saveConfig(widgetId, it) }
            val snapshot = store.snapshot(widgetId) ?: Snapshot(origin = config.origin, dest = config.dest)
            WidgetViews.update(context, widgetId, config, snapshot)
            RefreshWorker.enqueue(context, widgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val store = WidgetStore(context)
        for (widgetId in appWidgetIds) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(RefreshWorker.workName(widgetId))
            RecheckScheduler.cancel(context, widgetId)
            store.remove(widgetId)
        }
    }

    override fun onDisabled(context: Context) {
        // Last widget removed from the home screen: stop anything still queued.
        WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag(RefreshWorker.TAG)
    }
}
