package io.github.juiceweird.oncfwidget.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.core.content.ContextCompat
import io.github.juiceweird.oncfwidget.R

/**
 * Colours for one widget build. A per-widget light/dark override must not depend on the launcher's
 * night mode, so every colour is pushed into the RemoteViews explicitly instead of relying on the
 * night-qualified resources (which follow the phone, not the widget).
 */
data class WidgetPalette(
    val backgroundRes: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val amber: Int,
    val divider: Int,
    val opacity: Float,
) {
    companion object {
        fun forConfig(context: Context, config: WidgetConfig): WidgetPalette {
            val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (config.theme) {
                WidgetTheme.LIGHT -> false
                WidgetTheme.DARK -> true
                WidgetTheme.AUTO -> night
            }
            val opacity = WidgetConfig.clampOpacity(config.opacity) / 100f
            return if (dark) {
                WidgetPalette(
                    backgroundRes = R.drawable.bg_widget_dark,
                    textPrimary = Color.WHITE,
                    textSecondary = 0xD9FFFFFF.toInt(),
                    accent = ContextCompat.getColor(context, R.color.accent_dark),
                    amber = ContextCompat.getColor(context, R.color.delay_amber_dark),
                    divider = 0x3DFFFFFF,
                    opacity = opacity,
                )
            } else {
                WidgetPalette(
                    backgroundRes = R.drawable.bg_widget_light,
                    textPrimary = ContextCompat.getColor(context, R.color.text_primary_light),
                    textSecondary = ContextCompat.getColor(context, R.color.text_secondary_light),
                    accent = ContextCompat.getColor(context, R.color.accent_light),
                    amber = ContextCompat.getColor(context, R.color.delay_amber_light),
                    divider = 0x24000000,
                    opacity = opacity,
                )
            }
        }
    }
}
