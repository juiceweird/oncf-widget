package io.github.juiceweird.oncfwidget

import android.app.Application
import com.google.android.material.color.DynamicColors

class OncfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Wallpaper-based Material You palette for the app screens (the widget follows it too).
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
