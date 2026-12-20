package io.github.juiceweird.oncfwidget.widget

import io.github.juiceweird.oncfwidget.data.Brand
import org.json.JSONArray
import org.json.JSONObject

/** Per-widget settings: which two stations, in which direction, and which train types to show. */
data class WidgetConfig(
    val origin: String,
    val dest: String,
    val brands: Set<Brand>,
) {
    fun swapped(): WidgetConfig = copy(origin = dest, dest = origin)

    fun toJson(): String = JSONObject().apply {
        put("origin", origin)
        put("dest", dest)
        put("brands", JSONArray().apply { brands.sortedBy { it.key }.forEach { put(it.key) } })
    }.toString()

    companion object {
        val ALL_BRANDS: Set<Brand> = setOf(Brand.TNR, Brand.AL_ATLAS, Brand.AL_BORAQ)

        /** Kénitra -> Salé Ville with every train type, used for a freshly placed widget. */
        val DEFAULT = WidgetConfig(origin = "250", dest = "237", brands = ALL_BRANDS)

        fun fromJson(text: String): WidgetConfig? = try {
            val o = JSONObject(text)
            val origin = o.optString("origin").trim()
            val dest = o.optString("dest").trim()
            if (origin.isEmpty() || dest.isEmpty()) {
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
                WidgetConfig(origin = origin, dest = dest, brands = brands)
            }
        } catch (e: Exception) {
            null
        }
    }
}
