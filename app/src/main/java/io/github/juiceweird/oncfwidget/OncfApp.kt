package io.github.juiceweird.oncfwidget

import android.app.Application
import com.google.android.material.color.DynamicColors
import io.github.juiceweird.oncfwidget.ui.LanguageChoice

class OncfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LanguageChoice.initialize(this)
        // Wallpaper-based Material You palette for the app screens (the widget follows it too).
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
