package io.github.juiceweird.oncfwidget.data

import java.time.ZoneId

/** ONCF publishes Moroccan local time; the app always reasons in this zone. */
val MOROCCO: ZoneId = ZoneId.of("Africa/Casablanca")

/** ONCF service brands, keyed by the ``codeGamme`` values the API returns. */
enum class Brand(val key: String, val label: String, val color: Int) {
    TNR("tnr", "TNR", 0xFF4A20AA.toInt()),
    AL_ATLAS("atlas", "Al Atlas", 0xFFF87820.toInt()),
    AL_BORAQ("boraq", "Al Boraq", 0xFFE82030.toInt()),
    OTHER("other", "Other", 0xFF8A8A8E.toInt());

    companion object {
        fun fromGamme(code: String?): Brand = when (code?.trim()) {
            "48" -> TNR
            "58" -> AL_ATLAS
            "10002" -> AL_BORAQ
            else -> OTHER
        }

        fun fromKey(key: String?): Brand = entries.firstOrNull { it.key == key } ?: OTHER
    }
}

/** A single direct train between two stations. */
data class Leg(
    val train: String,
    val gamme: String,
    val departMs: Long,
    val arriveMs: Long,
)
