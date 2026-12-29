package io.github.juiceweird.oncfwidget.widget

import android.content.Context
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.SnapshotJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Persists widget settings, offline snapshots and the shared backup feed preference. */
class WidgetStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var useBackupFeed: Boolean
        get() = prefs.getBoolean(USE_BACKUP_FEED, true)
        set(enabled) {
            prefs.edit().putBoolean(USE_BACKUP_FEED, enabled).apply()
        }

    fun config(widgetId: Int): WidgetConfig? =
        prefs.getString(configKey(widgetId), null)?.let { WidgetConfig.fromJson(it) }

    fun saveConfig(widgetId: Int, config: WidgetConfig) {
        prefs.edit().putString(configKey(widgetId), config.toJson()).apply()
    }

    fun snapshot(widgetId: Int): Snapshot? =
        prefs.getString(snapshotKey(widgetId), null)?.let { SnapshotJson.fromJson(it) }

    fun saveSnapshot(widgetId: Int, snapshot: Snapshot) {
        prefs.edit().putString(snapshotKey(widgetId), SnapshotJson.toJson(snapshot)).apply()
    }

    /** Wait for outstanding apply() writes without overwriting any newer route or snapshot. */
    suspend fun awaitPendingWrites() = withContext(Dispatchers.IO) {
        prefs.edit().commit()
    }

    fun renderedBackdrop(widgetId: Int): Int? =
        backdropKey(widgetId).takeIf(prefs::contains)?.let { prefs.getInt(it, 0) }

    fun saveRenderedBackdrop(widgetId: Int, color: Int) {
        prefs.edit().putInt(backdropKey(widgetId), color).apply()
    }

    fun remove(widgetId: Int) {
        prefs.edit().remove(configKey(widgetId)).remove(snapshotKey(widgetId)).remove(backdropKey(widgetId)).apply()
    }

    private fun configKey(widgetId: Int) = "config_$widgetId"
    private fun snapshotKey(widgetId: Int) = "snapshot_$widgetId"
    private fun backdropKey(widgetId: Int) = "backdrop_$widgetId"

    companion object {
        private const val PREFS = "oncf_widgets"
        private const val USE_BACKUP_FEED = "use_backup_feed"
    }
}
