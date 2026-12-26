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
    val contrastOpacity: Float,
) {
    companion object {
        private const val NEAR_WHITE_CHANNEL = 220
        private const val TEXT_CONTRAST = 4.5

        fun forConfig(context: Context, config: WidgetConfig, backdrop: Int): WidgetPalette {
            val dark = config.theme == WidgetTheme.DARK
            val opacity = WidgetConfig.clampOpacity(config.opacity) / 100f
            val background = if (dark) R.drawable.bg_widget_dark else R.drawable.bg_widget_light
            val shade = ContextCompat.getColor(context, R.color.glass_dark)
            val glass = if (dark) shade else ContextCompat.getColor(context, R.color.glass_light)
            val surface = if (opacity == 1f) glass else {
                val opaqueBackdrop = ColorUtils.setAlphaComponent(backdrop, 255)
                ColorUtils.blendARGB(opaqueBackdrop, glass, opacity)
            }
            // Even a bright, saturated wallpaper is not the same as a near-white card.
            val lightText = minOf(Color.red(surface), Color.green(surface), Color.blue(surface)) < NEAR_WHITE_CHANNEL
            // Keep the dark list just slightly lighter than its card, even at full opacity.
            val listSurface = when {
                dark -> 0x0BFFFFFF
                lightText -> 0x27FFFFFF
                else -> 0x0C000000
            }
            val contrastOpacity = if (lightText) contrastOpacity(surface, shade, listSurface) else 0f
            val headerSurface = ColorUtils.blendARGB(surface, shade, contrastOpacity)
            val rowSurface = ColorUtils.compositeColors(listSurface, headerSurface)
            val foreground = if (lightText) Color.WHITE else ContextCompat.getColor(context, R.color.text_primary_light)
            val amber = ContextCompat.getColor(context, if (lightText) R.color.delay_amber_dark else R.color.delay_amber_light)
            return WidgetPalette(
                backgroundRes = background,
                listSurface = listSurface,
                textPrimary = foreground,
                textSecondary = if (lightText) Color.WHITE else ContextCompat.getColor(context, R.color.text_secondary_light),
                amber = if (textContrast(amber, headerSurface, rowSurface) >= TEXT_CONTRAST) amber else foreground,
                divider = if (lightText) 0x52FFFFFF else 0x30000000,
                opacity = opacity,
                contrastOpacity = contrastOpacity,
            )
        }

        fun wallpaperColor(context: Context): Int = runCatching {
            WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                ?.primaryColor?.toArgb()
        }.getOrNull() ?: Color.BLACK

        /** Add only as much charcoal as needed for white text on both glass layers. */
        private fun contrastOpacity(surface: Int, shade: Int, listSurface: Int): Float {
            if (textContrast(Color.WHITE, surface, ColorUtils.compositeColors(listSurface, surface)) >= TEXT_CONTRAST) {
                return 0f
            }
            var lower = 0f
            var upper = 1f
            repeat(8) {
                val opacity = (lower + upper) / 2f
                val headerSurface = ColorUtils.blendARGB(surface, shade, opacity)
                val rowSurface = ColorUtils.compositeColors(listSurface, headerSurface)
                if (textContrast(Color.WHITE, headerSurface, rowSurface) >= TEXT_CONTRAST) upper = opacity
                else lower = opacity
            }
            return upper
        }

        private fun textContrast(text: Int, header: Int, row: Int): Double =
            minOf(ColorUtils.calculateContrast(text, header), ColorUtils.calculateContrast(text, row))
    }
}
