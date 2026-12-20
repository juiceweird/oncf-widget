package io.github.juiceweird.oncfwidget.widget

import android.content.Context
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.SnapshotJson

/** Persists each widget's settings and its last snapshot so the list renders even offline. */
class WidgetStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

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

    fun remove(widgetId: Int) {
        prefs.edit().remove(configKey(widgetId)).remove(snapshotKey(widgetId)).apply()
    }

    private fun configKey(widgetId: Int) = "config_$widgetId"
    private fun snapshotKey(widgetId: Int) = "snapshot_$widgetId"

    companion object {
        private const val PREFS = "oncf_widgets"
    }
}
