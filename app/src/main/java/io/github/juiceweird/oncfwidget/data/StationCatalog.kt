package io.github.juiceweird.oncfwidget.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/**
 * The bundled ONCF station list (from `/cache/stations`), searchable in French, English and Arabic.
 */
class StationCatalog(private val stations: List<Station>) {

    data class Station(val code: String, val fr: String, val en: String, val ar: String) {
        val rawName: String get() = en.ifBlank { fr }.ifBlank { ar }

        /** Human-friendly label, e.g. "Casa Voyageurs" or "Salé Ville". Computed once per station. */
        val label: String = LABEL_BY_CODE[code] ?: prettify(rawName)

        internal val searchKey: String = normalize("$fr $en $ar")
    }

    private val byCode: Map<String, Station> = stations.associateBy { it.code }

    fun all(): List<Station> = stations
    fun station(code: String): Station? = byCode[code]
    fun label(code: String): String = byCode[code]?.label ?: code

    /** Every whitespace-separated token of [query] must appear in the French, English or Arabic name. */
    fun search(query: String): List<Station> {
        val tokens = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return stations
        return stations.filter { s -> tokens.all { it in s.searchKey } }
    }

    companion object {
        /** The main Salé station is known as Salé Ville; ONCF only stores "SALE". */
        private val LABEL_BY_CODE = mapOf("237" to "Salé Ville")

        /** French accents for station words ONCF only ships in ASCII capitals. */
        private val ACCENTED_WORDS = mapOf(
            "AEROPORT" to "Aéroport",
            "BENI" to "Béni",
            "FES" to "Fès",
            "KENITRA" to "Kénitra",
            "MEKNES" to "Meknès",
            "SALE" to "Salé",
            "TETOUAN" to "Tétouan",
        )

        @Volatile
        private var cached: StationCatalog? = null

        fun get(context: Context): StationCatalog =
            cached ?: synchronized(this) {
                cached ?: StationCatalog(
                    parseStations(
                        context.applicationContext.assets.open("stations.json")
                            .bufferedReader(Charsets.UTF_8).use { it.readText() }
                    )
                ).also { cached = it }
            }

        /** Parses the `[{code,fr,en,ar,city}]` array bundled as `assets/stations.json`. */
        fun parseStations(json: String): List<Station> {
            val arr = JSONArray(json)
            val out = ArrayList<Station>(arr.length())
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val o: JSONObject = arr.optJSONObject(i) ?: continue
                val code = o.optString("code").trim()
                if (code.isEmpty() || !seen.add(code)) continue
                out.add(
                    Station(
                        code = code,
                        fr = o.optString("fr").trim(),
                        en = o.optString("en").trim(),
                        ar = o.optString("ar").trim(),
                    )
                )
            }
            return out
        }

        /**
         * "KENITRA" -> "Kénitra", "CASA VOYAGEURS" -> "Casa Voyageurs", "AEROPORT Med V" -> "Aéroport Med V".
         * Words that already carry their own mixed casing are left alone.
         */
        fun prettify(name: String): String =
            name.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ") { word ->
                when {
                    word.length == 1 -> word.uppercase(Locale.ROOT)
                    word.any { it.isLowerCase() } -> word // already has its own casing, e.g. "Med"
                    else -> titleWord(word)
                }
            }.replace("(Suprat.)", "(Supratours)")

        private fun titleWord(word: String): String {
            ACCENTED_WORDS[word.uppercase(Locale.ROOT)]?.let { return it }
            val sb = StringBuilder(word.length)
            var seenLetter = false
            for (ch in word) {
                if (ch.isLetter()) {
                    sb.append(if (seenLetter) ch.lowercaseChar() else ch.uppercaseChar())
                    seenLetter = true
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        /**
         * Lowercases, removes Arabic diacritics/tatweel, folds Arabic letter variants, and turns
         * every run of punctuation into a single space so "casa-voyageurs" also matches.
         */
        fun normalize(text: String): String {
            val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
            val sb = StringBuilder(decomposed.length)
            var pendingSpace = false
            for (raw in decomposed) {
                if (raw.code in 0x0300..0x036F) continue // Latin combining accents after NFKD
                val ch: Char = when (raw.code) {
                    in 0x064B..0x065F, 0x0670, 0x0640 -> continue // Arabic tashkeel, dagger alef, tatweel
                    0x0622, 0x0623, 0x0625, 0x0671 -> 'ا' // آ أ إ ٱ
                    0x0649, 0x0626 -> 'ي' // ى ئ
                    0x0629 -> 'ه' // ة
                    0x0624 -> 'و' // ؤ
                    else -> raw
                }
                if (ch.isLetterOrDigit()) {
                    if (pendingSpace && sb.isNotEmpty()) sb.append(' ')
                    pendingSpace = false
                    sb.append(ch)
                } else {
                    pendingSpace = true
                }
            }
            return sb.toString()
        }

        private val WHITESPACE = Regex("\\s+")
    }
}
