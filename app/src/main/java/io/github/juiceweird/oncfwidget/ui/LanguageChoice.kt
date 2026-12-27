package io.github.juiceweird.oncfwidget.ui

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetStore
import io.github.juiceweird.oncfwidget.widget.WidgetViews

object LanguageChoice {
    private const val PREFS = "app_preferences"
    private const val KEY_LANGUAGE = "language"
    private val tags = listOf("fr", "en")

    fun initialize(app: Application) {
        val saved = app.getSharedPreferences(PREFS, 0).getString(KEY_LANGUAGE, null)
        val tag = saved ?: "fr"
        val manager = app.getSystemService(LocaleManager::class.java)
        val current = manager.applicationLocales.toLanguageTags()
        if (current.substringBefore(',').substringBefore('-') != tag) {
            manager.applicationLocales = LocaleList.forLanguageTags(tag)
        }
    }

    fun bindToolbarFlags(activity: AppCompatActivity) {
        val buttons = listOf(
            activity.findViewById<ImageButton>(R.id.btn_lang_french),
            activity.findViewById<ImageButton>(R.id.btn_lang_english),
        )
        buttons.zip(tags).forEach { (button, tag) ->
            button.isSelected = activeTag(activity) == tag
            button.setOnClickListener {
                if (activeTag(activity) != tag) applyLanguage(activity, tag)
            }
        }
    }

    fun showFirstRun(activity: AppCompatActivity, onReady: () -> Unit) {
        val prefs = activity.getSharedPreferences(PREFS, 0)
        if (prefs.contains(KEY_LANGUAGE)) {
            onReady()
            return
        }

        var selected = tags.indexOf(activeTag(activity)).coerceAtLeast(0)
        var languageUnchanged = false
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.language_title)
            .setSingleChoiceItems(R.array.language_names, selected) { _, which -> selected = which }
            .setPositiveButton(R.string.language_continue) { _, _ ->
                val tag = tags[selected]
                languageUnchanged = tag == activeTag(activity)
                applyLanguage(activity, tag)
            }
            .setCancelable(false)
            .create()
        dialog.setOnDismissListener {
            // A new locale recreates the activity, which calls onReady in that locale.
            if (languageUnchanged && !activity.isFinishing && !activity.isDestroyed) onReady()
        }
        dialog.show()
    }

    private fun activeTag(context: Context): String = context.getSystemService(LocaleManager::class.java)
        .applicationLocales[0]?.language ?: tags.first()

    private fun applyLanguage(activity: AppCompatActivity, tag: String) {
        val locales = LocaleList.forLanguageTags(tag)
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LANGUAGE, tag).apply()
        activity.getSystemService(LocaleManager::class.java).applicationLocales = locales
        val configuration = Configuration().apply { setLocales(locales) }
        refreshWidgets(activity.applicationContext.createConfigurationContext(configuration))
    }

    private fun refreshWidgets(context: Context) {
        val store = WidgetStore(context)
        for (widgetId in WidgetViews.placedWidgetIds(context)) {
            val config = store.config(widgetId) ?: WidgetConfig.DEFAULT
            val snapshot = store.snapshot(widgetId)
                ?: Snapshot(origin = config.origin, dest = config.dest)
            WidgetViews.update(context, widgetId, config, snapshot)
        }
    }
}

abstract class LocalizedActivity : AppCompatActivity() {
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        LanguageChoice.showFirstRun(this, ::onLanguageReady)
    }

    protected open fun onLanguageReady() = Unit
}
