package io.github.juiceweird.oncfwidget.widget

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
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
        fun forConfig(context: Context, config: WidgetConfig, width: Int): WidgetPalette {
            val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (config.theme) {
                WidgetTheme.LIGHT, WidgetTheme.GLASS -> false
                WidgetTheme.DARK -> true
                WidgetTheme.AUTO -> night
            }
            val opacity = WidgetConfig.clampOpacity(config.opacity) / 100f
            val background = if (dark) R.drawable.bg_widget_dark else R.drawable.bg_widget_light
            // Only translucent dark backgrounds adapt to wallpaper brightness.
            // Light and Glass each have their own foreground rules.
            val wallpaper = if (dark && WidgetViews.isCompact(width) && opacity < 0.5f) {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                    ?.primaryColor?.toArgb()
            } else null
            val lightText = when {
                config.theme == WidgetTheme.GLASS -> opacity < 0.5f
                wallpaper == null -> dark
                else -> {
                    val glass = ContextCompat.getColor(context, R.color.glass_dark)
                    val surface = ColorUtils.blendARGB(wallpaper, glass, opacity)
                    ColorUtils.calculateLuminance(surface) < 0.18
                }
            }
            return if (lightText) {
                WidgetPalette(
                    backgroundRes = background,
                    listSurface = 0x27FFFFFF,
                    textPrimary = Color.WHITE,
                    textSecondary = 0xC2FFFFFF.toInt(),
                    amber = ContextCompat.getColor(context, R.color.delay_amber_dark),
                    divider = 0x52FFFFFF,
                    opacity = opacity,
                )
            } else {
                WidgetPalette(
                    backgroundRes = background,
                    listSurface = if (opacity < 0.65f) 0x27FFFFFF else 0x0C000000,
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
