package io.github.juiceweird.oncfwidget.widget

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import io.github.juiceweird.oncfwidget.R

/**
 * Colours for one widget build. A per-widget light/dark override must not depend on the launcher's
 * night mode, so every colour is pushed into the RemoteViews explicitly instead of relying on the
 * night-qualified resources (which follow the phone, not the widget).
 */
data class WidgetPalette(
    val backgroundRes: Int,
    val listSurface: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val amber: Int,
    val divider: Int,
    val opacity: Float,
) {
    companion object {
        fun forConfig(context: Context, config: WidgetConfig): WidgetPalette {
            val dark = config.theme == WidgetTheme.DARK
            val opacity = WidgetConfig.clampOpacity(config.opacity) / 100f
            val background = if (dark) R.drawable.bg_widget_dark else R.drawable.bg_widget_light
            val surface = if (opacity < 0.8f) {
                runCatching {
                    WallpaperManager.getInstance(context)
                        .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                        ?.primaryColor?.toArgb()
                }.getOrNull()?.let { wallpaper ->
                    val glass = ContextCompat.getColor(
                        context,
                        if (dark) R.color.glass_dark else R.color.glass_light,
                    )
                    ColorUtils.blendARGB(wallpaper, glass, opacity)
                }
            } else null
            val lightText = surface?.let { ColorUtils.calculateLuminance(it) < 0.18 } ?: dark
            // Keep the dark list just slightly lighter than its card, even at full opacity.
            val listSurface = when {
                dark -> 0x0BFFFFFF
                lightText || opacity < 0.65f -> 0x27FFFFFF
                else -> 0x0C000000
            }
            return if (lightText) {
                WidgetPalette(
                    backgroundRes = background,
                    listSurface = listSurface,
                    textPrimary = Color.WHITE,
                    textSecondary = 0xC2FFFFFF.toInt(),
                    amber = ContextCompat.getColor(context, R.color.delay_amber_dark),
                    divider = 0x52FFFFFF,
                    opacity = opacity,
                )
            } else {
                WidgetPalette(
                    backgroundRes = background,
                    listSurface = listSurface,
                    textPrimary = ContextCompat.getColor(context, R.color.text_primary_light),
                    textSecondary = ContextCompat.getColor(context, R.color.text_secondary_light),
                    amber = ContextCompat.getColor(context, R.color.delay_amber_light),
                    divider = 0x30000000,
                    opacity = opacity,
                )
            }
        }
    }
}
