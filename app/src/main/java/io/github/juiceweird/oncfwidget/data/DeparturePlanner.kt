package io.github.juiceweird.oncfwidget.data

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

/** A direct train enriched with what the live board knows about its actual departure. */
data class Candidate(
    val train: String,
    val brand: Brand,
    val gamme: String,
    val scheduledMs: Long,
    val expectedMs: Long,
    val delayMinutes: Int,
    val delayLevel: Int,
    val finalStationCode: String? = null,
) {
    /** A one-minute wobble is not a delay worth flagging; ONCF rounds the same way. */
    val delayed: Boolean get() = delayMinutes >= MIN_DELAY_MINUTES

    companion object {
        const val MIN_DELAY_MINUTES = 2
    }
}

object DeparturePlanner {
    /**
     * A train stays listed until this long after its expected departure, even once ONCF has
     * dropped it from the live board. Trains are sometimes late without ONCF saying so.
     */
    const val GRACE_MS = 5 * 60_000L

    /**
     * A train ONCF's live board still lists is kept a little longer than the grace period (the
     * board lags real life), but never forever — otherwise a stale board row could pin the widget.
     */
    const val MAX_KEEP_MS = 30 * 60_000L

    const val DEFAULT_LIMIT = 12

    private const val DAY_SEC = 86_400
    private const val MAX_TRUSTED_DELAY_SEC = 6 * 3600
    private const val FINAL_STATION_MATCH_TOLERANCE_SEC = 60
    private val HHMM = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * Joins timetable legs with the live board by train number. The board is for one station and
     * lists every departure in the next few minutes regardless of final destination, so the
     * timetable remains the source of truth for *which* trains serve the route.
     *
     * Trains whose gamme ONCF does not map to a known brand are kept regardless of [allowed]:
     * the filter chips only exist for TNR / Al Atlas / Al Boraq, and other routes should still
     * show whatever ONCF returns.
     */
    fun candidates(
        legs: List<Leg>,
        board: List<BoardEntry>,
        zone: ZoneId,
        allowed: Set<Brand>,
    ): List<Candidate> = legs.mapNotNull { leg ->
        val brand = Brand.fromGamme(leg.gamme)
        if (brand != Brand.OTHER && brand !in allowed) return@mapNotNull null
        val legSec = LocalTime.ofInstant(Instant.ofEpochMilli(leg.departMs), zone).toSecondOfDay()
        val entry = board.asSequence()
            .filter { it.train == leg.train }
            .minByOrNull { circularDiff(it.scheduledSec, legSec) }

        var deltaSec = 0
        var level = 0
        if (entry != null) {
            val d = entry.expectedSec - entry.scheduledSec
            if (d in 1..MAX_TRUSTED_DELAY_SEC) {
                deltaSec = d
                level = entry.delayLevel
            }
        }
        val delayMin = (deltaSec / 60.0).roundToInt()
        val delayed = delayMin >= Candidate.MIN_DELAY_MINUTES
        Candidate(
            train = leg.train,
            brand = brand,
            gamme = leg.gamme,
            scheduledMs = leg.departMs,
            expectedMs = if (delayed) leg.departMs + deltaSec * 1000L else leg.departMs,
            delayMinutes = if (delayed) delayMin else 0,
            delayLevel = if (delayed) level else 0,
            // A reused train number alone cannot identify the endpoint of this service.
            finalStationCode = entry?.takeIf {
                circularDiff(it.scheduledSec, legSec) <= FINAL_STATION_MATCH_TOLERANCE_SEC
            }?.finalStationCode,
        )
    }

    /** Drops trains that have left and returns the rest in expected-departure order. */
    fun upcoming(candidates: List<Candidate>, nowMs: Long, boardTrains: Set<String>): List<Candidate> =
        candidates.filter { c ->
            c.expectedMs + GRACE_MS > nowMs ||
                (c.train in boardTrains && nowMs < c.expectedMs + MAX_KEEP_MS)
        }.sortedWith(compareBy<Candidate> { it.expectedMs }.thenBy { it.train })

    fun plan(
        nowMs: Long,
        zone: ZoneId,
        limit: Int = DEFAULT_LIMIT,
        todayLegs: List<Leg>,
        tomorrowLegs: List<Leg> = emptyList(),
        board: List<BoardEntry>,
        allowed: Set<Brand>,
        previousItems: List<DepartureItem> = emptyList(),
    ): List<DepartureItem> {
        val boardTrains = board.map { it.train }.toSet()
        // A missing board row is not confirmation that a delayed train is back on time.
        // Use the exact service only, before filtering past trains and sorting by departure.
        val known = previousItems.filter { it.delayed && it.train !in boardTrains }
            .associateBy { it.train to it.scheduledMs }
        val current = candidates(todayLegs, board, zone, allowed).map { candidate ->
            val last = known[candidate.train to candidate.scheduledMs] ?: return@map candidate
            candidate.copy(
                expectedMs = last.expectedMs,
                delayMinutes = last.delayMinutes,
                delayLevel = last.delayLevel,
            )
        }
        val today = upcoming(current, nowMs, boardTrains)
        val items = ArrayList<DepartureItem>()
        today.take(limit).forEach { items.add(toItem(it, zone)) }
        if (items.size < limit && tomorrowLegs.isNotEmpty()) {
            // Tomorrow's trains must never inherit today's delays: pass an empty board.
            val tomorrow = candidates(tomorrowLegs, emptyList(), zone, allowed).sortedBy { it.expectedMs }
            val rest = tomorrow.take(limit - items.size)
            if (rest.isNotEmpty()) {
                items.add(DepartureItem(kind = DepartureItem.KIND_DIVIDER, dividerText = "Tomorrow"))
                rest.forEach { items.add(toItem(it, zone)) }
            }
        }
        return items
    }

    private fun toItem(c: Candidate, zone: ZoneId): DepartureItem {
        val scheduled = formatTime(c.scheduledMs, zone)
        val expected = formatTime(c.expectedMs, zone)
        return DepartureItem(
            kind = DepartureItem.KIND_DEPARTURE,
            train = c.train,
            brand = c.brand.key,
            gamme = c.gamme,
            scheduledMs = c.scheduledMs,
            expectedMs = c.expectedMs,
            delayed = c.delayed,
            delayMinutes = c.delayMinutes,
            delayLevel = c.delayLevel,
            finalStationCode = c.finalStationCode,
            scheduledText = scheduled,
            expectedText = expected,
            delayLine = if (c.delayed) "was $scheduled · +${c.delayMinutes} min" else "",
        )
    }

    fun formatTime(ms: Long, zone: ZoneId = MOROCCO): String = HHMM.format(Instant.ofEpochMilli(ms).atZone(zone))

    private fun circularDiff(a: Int, b: Int): Int {
        val d = Math.floorMod(a - b, DAY_SEC)
        return min(d, DAY_SEC - d)
    }
}
