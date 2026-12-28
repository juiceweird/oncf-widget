package io.github.juiceweird.oncfwidget.widget

import io.github.juiceweird.oncfwidget.data.Brand
import org.json.JSONArray
import org.json.JSONObject

/** How the widget paints its glass card. */
enum class WidgetTheme(val key: String) {
    LIGHT("light"),
    DARK("dark");

    companion object {
        // Existing widgets used auto and glass keys. They now migrate to the One UI light glass.
        fun fromKey(key: String?): WidgetTheme = when (key) {
            DARK.key -> DARK
            else -> LIGHT
        }
    }
}

/**
 * Per-widget settings: route, train types, and the look of the glass card. The theme and opacity
 * are stored with the widget so two widgets on the same home screen can look different.
 */
data class WidgetConfig(
    val origin: String,
    val dest: String,
    val brands: Set<Brand>,
    val theme: WidgetTheme = WidgetTheme.LIGHT,
    val opacity: Int = DEFAULT_OPACITY,
    val showTrainDestination: Boolean = false,
) {
    val hasStations: Boolean get() = origin.isNotBlank() && dest.isNotBlank()

    fun swapped(): WidgetConfig = copy(origin = dest, dest = origin)

    fun toJson(): String = JSONObject().apply {
        put("origin", origin)
        put("dest", dest)
        put("brands", JSONArray().apply { brands.sortedBy { it.key }.forEach { put(it.key) } })
        put("theme", theme.key)
        put("opacity", clampOpacity(opacity))
        put("showTrainDestination", showTrainDestination)
    }.toString()

    companion object {
        val ALL_BRANDS: Set<Brand> = setOf(Brand.TNR, Brand.AL_ATLAS, Brand.AL_BORAQ)

        /** Surface opacity in percent: 100 is nearly solid, 20 still lets the wallpaper through. */
        const val DEFAULT_OPACITY = 70
        const val MIN_OPACITY = 20
        const val MAX_OPACITY = 100
        const val OPACITY_STEP = 5

        fun clampOpacity(value: Int): Int = value.coerceIn(MIN_OPACITY, MAX_OPACITY)

        /** Clamps to the slider range and rounds to the nearest slider step. */
        fun snapOpacity(value: Int): Int {
            val clamped = clampOpacity(value)
            return ((clamped - MIN_OPACITY + OPACITY_STEP / 2) / OPACITY_STEP) * OPACITY_STEP + MIN_OPACITY
        }

        /** A fresh widget starts with no stations selected. */
        val DEFAULT = WidgetConfig(origin = "", dest = "", brands = ALL_BRANDS)

        fun fromJson(text: String, allowIncomplete: Boolean = false): WidgetConfig? = try {
            val o = JSONObject(text)
            val origin = o.optString("origin").trim()
            val dest = o.optString("dest").trim()
            if (!allowIncomplete && (origin.isEmpty() || dest.isEmpty())) {
                null
            } else {
                val arr = o.optJSONArray("brands")
                val brands = if (arr == null) {
                    ALL_BRANDS
                } else {
                    (0 until arr.length())
                        .map { Brand.fromKey(arr.optString(it)) }
                        .filter { it in ALL_BRANDS }
                        .toSet()
                }
                WidgetConfig(
                    origin = origin,
                    dest = dest,
                    brands = brands,
                    theme = WidgetTheme.fromKey(o.optString("theme")),
                    opacity = clampOpacity(o.optInt("opacity", DEFAULT_OPACITY)),
                    showTrainDestination = o.optBoolean("showTrainDestination", false),
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}
