package io.github.juiceweird.oncfwidget.data

import org.json.JSONObject

/**
 * One row of ONCF's live departure board for a single station.
 * Clock values are seconds since local midnight; [expectedSec] is the real departure time once a
 * delay is known (equal to [scheduledSec] when the train is on time, and may exceed 86400 when the
 * delay pushes the departure past midnight).
 */
data class BoardEntry(
    val train: String,
    val scheduledSec: Int,
    val expectedSec: Int,
    val delayLevel: Int,
    val finalStationCode: String? = null,
)

object BoardParser {

    private const val DAY_SEC = 86_400

    fun parseClock(value: String?): Int? {
        if (value.isNullOrBlank()) return null
        val parts = value.trim().split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = parts.getOrNull(2)?.toIntOrNull() ?: 0
        if (h !in 0..47 || m !in 0..59 || s !in 0..59) return null
        return h * 3600 + m * 60 + s
    }

    fun parse(json: String): List<BoardEntry> {
        val root = JSONObject(json)
        ScheduleParser.checkEnvelope(root)
        val trains = root.optJSONObject("body")?.optJSONArray("trains") ?: return emptyList()
        val out = ArrayList<BoardEntry>(trains.length())
        for (i in 0 until trains.length()) {
            val t = trains.optJSONObject(i) ?: continue
            val train = t.optString("numTrain").trim()
            if (train.isEmpty()) continue
            val scheduled = parseClock(t.optString("heureDepart")) ?: continue
            var real = parseClock(t.optString("realDepartureTime")) ?: scheduled
            // ONCF may report a delayed late-night train as "00:14:00" instead of "24:14:00".
            if (real < scheduled && scheduled - real > 12 * 3600) real += DAY_SEC
            val level = t.opt("departureDelayLevel")?.toString()?.toIntOrNull() ?: 0
            val finalStation = t.optString("codeGareFinale", "").trim()
                .takeUnless { t.isNull("codeGareFinale") || it.isEmpty() }
            if (real > scheduled) {
                out.add(BoardEntry(train, scheduled, real, level.coerceIn(0, 3), finalStation))
            } else {
                out.add(BoardEntry(train, scheduled, scheduled, 0, finalStation))
            }
        }
        return out
    }
}
