package io.github.juiceweird.oncfwidget

import android.app.Application
import io.github.juiceweird.oncfwidget.ui.LanguageChoice

class OncfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        LanguageChoice.initialize(this)
    }
}
