package io.github.juiceweird.oncfwidget.ui

import android.app.LocaleManager
import android.appwidget.AppWidgetManager
import android.os.LocaleList
import com.google.android.material.appbar.MaterialToolbar
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetViews

object LanguageChoice {
    private const val PREFS = "app_preferences"
    private const val KEY_LANGUAGE = "language"
    private val tags = listOf("fr", "en")

    fun initialize(app: android.app.Application) {
        val saved = app.getSharedPreferences(PREFS, 0).getString(KEY_LANGUAGE, null)
        val tag = saved ?: "fr"
        val manager = app.getSystemService(LocaleManager::class.java)
        val current = manager.applicationLocales.toLanguageTags()
        if (current.substringBefore(',').substringBefore('-') != tag) {
            manager.applicationLocales = LocaleList.forLanguageTags(tag)
        }
    }

    fun addToolbarAction(activity: AppCompatActivity, id: Int) {
        val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.menu.add(0, id, 0, R.string.action_language)
            .setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId != id) false else {
                show(activity, false)
                true
            }
        }
    }

    fun showFirstRun(activity: AppCompatActivity) {
        val prefs = activity.getSharedPreferences(PREFS, 0)
        if (!prefs.contains(KEY_LANGUAGE)) show(activity, true)
    }

    private fun show(activity: AppCompatActivity, firstRun: Boolean) {
        val manager = activity.getSystemService(LocaleManager::class.java)
        val current = manager.applicationLocales.toLanguageTags()
        val selectedTag = current.substringBefore(',').substringBefore('-').ifBlank { "fr" }
        var selected = tags.indexOf(selectedTag).coerceAtLeast(0)
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.language_title)
            .setSingleChoiceItems(R.array.language_names, selected) { _, which -> selected = which }
            .setPositiveButton(R.string.language_continue) { _, _ ->
                val tag = tags[selected]
                activity.getSharedPreferences(PREFS, 0).edit().putString(KEY_LANGUAGE, tag).apply()
                manager.applicationLocales = LocaleList.forLanguageTags(tag)
                refreshWidgets(activity)
            }
        if (!firstRun) builder.setNegativeButton(R.string.config_cancel, null)
        else builder.setCancelable(false)
        builder.show()
    }

    private fun refreshWidgets(activity: AppCompatActivity) {
        val context = activity.applicationContext
        val store = WidgetStore(context)
        for (widgetId in WidgetViews.placedWidgetIds(context)) {
            val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
            val snapshot = store.snapshot(widgetId)
                ?: io.github.juiceweird.oncfwidget.data.Snapshot(origin = config.origin, dest = config.dest)
            WidgetViews.update(context, widgetId, config, snapshot)
        }
    }
}

abstract class LocalizedActivity : AppCompatActivity() {
    override fun onPostCreate(savedInstanceState: android.os.Bundle?) {
        super.onPostCreate(savedInstanceState)
        LanguageChoice.showFirstRun(this)
    }
}
