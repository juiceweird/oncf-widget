package io.github.juiceweird.oncfwidget.data

import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

class OncfApiException(message: String) : RuntimeException(message)

object ScheduleParser {

    /**
     * ONCF sends local Moroccan wall-clock times with a bogus "+00:00" suffix: "18:00:00+00:00"
     * really means 18:00 in Casablanca (the live departure board agrees). We therefore parse the
     * first 19 characters as a local date-time and pin them to the given zone, ignoring the offset.
     */
    fun parseWallClock(value: String?, zone: ZoneId = MOROCCO): Long? {
        if (value == null || value.length < 19) return null
        return try {
            LocalDateTime.parse(value.substring(0, 19)).atZone(zone).toInstant().toEpochMilli()
        } catch (e: Exception) {
            null
        }
    }

    /** Throws [OncfApiException] when the envelope reports an error (or is missing). */
    fun checkEnvelope(root: JSONObject) {
        val head = root.optJSONObject("head") ?: throw OncfApiException("ONCF sent an unexpected response")
        val code = head.optString("errorCode", "")
        if (code.isNotEmpty() && code != "0") {
            val message = head.optString("errorMessage", "").ifBlank { head.optString("errorMessage_En", "") }
            throw OncfApiException(message.ifBlank { "ONCF error $code" })
        }
    }

    /**
     * Extracts direct legs for [origin] -> [dest] from a ``/mobile/schedule`` response.
     *
     * ONCF also returns itineraries with changes, but their segment timestamps are frequently
     * nonsensical (a leg that arrives before it departs), so v1 keeps single-segment legs only.
     */
    fun parseLegs(json: String, origin: String, dest: String, zone: ZoneId = MOROCCO): List<Leg> {
        val root = JSONObject(json)
        checkEnvelope(root)
        val paths = root.optJSONObject("body")?.optJSONArray("departurePath") ?: return emptyList()
        val legs = ArrayList<Leg>(paths.length())
        for (i in 0 until paths.length()) {
            val path = paths.optJSONObject(i) ?: continue
            val segments = path.optJSONArray("listSegments") ?: continue
            if (segments.length() != 1) continue
            val seg = segments.optJSONObject(0) ?: continue
            if (seg.optString("codeGareDepart") != origin || seg.optString("codeGareArrivee") != dest) continue
            val train = seg.optString("numeroCommercial").trim()
            if (train.isEmpty()) continue
            val depart = parseWallClock(path.optString("dateTimeDepart"), zone)
                ?: parseWallClock(seg.optString("dateHeureDepart"), zone) ?: continue
            val arrive = parseWallClock(path.optString("dateTimeArrivee"), zone)
                ?: parseWallClock(seg.optString("dateHeureArrivee"), zone) ?: continue
            if (arrive <= depart) continue
            legs.add(Leg(train = train, gamme = seg.optString("codeGamme").trim(), departMs = depart, arriveMs = arrive))
        }
        return legs.distinctBy { it.train to it.departMs }
    }
}
