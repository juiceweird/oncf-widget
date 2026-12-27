package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.BoardEntry
import io.github.juiceweird.oncfwidget.data.BoardParser
import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.DeparturePlanner
import io.github.juiceweird.oncfwidget.data.Leg
import io.github.juiceweird.oncfwidget.data.MOROCCO
import io.github.juiceweird.oncfwidget.data.ScheduleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeparturePlannerTest {

    private val allBrands = setOf(Brand.TNR, Brand.AL_ATLAS, Brand.AL_BORAQ)

    private fun at(hour: Int, minute: Int, second: Int = 0): Long =
        casablanca(2026, 12, 20, hour, minute, second)

    private fun leg(train: String, gamme: String, hour: Int, minute: Int, durationMin: Int = 22): Leg =
        Leg(train, gamme, at(hour, minute), at(hour, minute) + durationMin * 60_000L)

    private fun boardEntry(train: String, hour: Int, minute: Int, delaySec: Int, level: Int = if (delaySec > 0) 2 else 0): BoardEntry {
        val scheduled = hour * 3600 + minute * 60
        return BoardEntry(train, scheduled, scheduled + delaySec, level)
    }

    private fun outboundLegs(): List<Leg> =
        ScheduleParser.parseLegs(Fixtures.load("schedule_250_237.json"), "250", "237")

    private fun outboundBoard(): List<BoardEntry> = BoardParser.parse(Fixtures.load("board_250.json"))

    private fun returnLegs(): List<Leg> =
        ScheduleParser.parseLegs(Fixtures.load("schedule_237_250.json"), "237", "250")

    private fun returnBoard(): List<BoardEntry> = BoardParser.parse(Fixtures.load("board_237.json"))

    private fun nextDay(legs: List<Leg>): List<Leg> =
        legs.map { it.copy(departMs = it.departMs + 86_400_000L, arriveMs = it.arriveMs + 86_400_000L) }

    @Test
    fun `the station board identifies the train terminus beyond the chosen stop`() {
        val rows = DeparturePlanner.plan(
            nowMs = at(18, 15),
            zone = MOROCCO,
            todayLegs = outboundLegs(),
            board = outboundBoard(),
            allowed = allBrands,
        )
        assertEquals("206", rows.single { it.train == "52" }.finalStationCode)

        val wrongRun = boardEntry("52", 21, 0, 0).copy(finalStationCode = "110")
        val candidate = DeparturePlanner.candidates(listOf(leg("52", "48", 18, 22)), listOf(wrongRun), MOROCCO, allBrands)
        assertNull(candidate.single().finalStationCode)
    }

    @Test
    fun `live board delay is joined to the timetable by train number`() {
        val candidates = DeparturePlanner.candidates(outboundLegs(), outboundBoard(), MOROCCO, allBrands)

        assertEquals(43, candidates.size)
        val late130 = candidates.single { it.train == "130" }
        assertTrue(late130.delayed)
        assertEquals(24, late130.delayMinutes) // 1468 s = 24 min 28 s
        assertEquals(3, late130.delayLevel)
        assertEquals(Brand.AL_ATLAS, late130.brand)
        assertEquals(late130.scheduledMs + 1468_000L, late130.expectedMs)

        val onTime52 = candidates.single { it.train == "52" }
        assertFalse(onTime52.delayed)
        assertEquals(0, onTime52.delayMinutes)
        assertEquals(0, onTime52.delayLevel)
        assertEquals(onTime52.scheduledMs, onTime52.expectedMs)

        // Board rows for trains that do not serve this route (e.g. Al Boraq 1045) must not leak in.
        assertTrue(candidates.none { it.train == "1045" || it.train == "2049" })
        assertEquals(1, candidates.count { it.delayed })
    }

    @Test
    fun `return direction joins its own board`() {
        val candidates = DeparturePlanner.candidates(returnLegs(), returnBoard(), MOROCCO, allBrands)

        assertEquals(44, candidates.size)
        val late45 = candidates.single { it.train == "45" }
        assertTrue(late45.delayed)
        assertEquals(27, late45.delayMinutes) // 1640 s = 27 min 20 s
        assertEquals(3, late45.delayLevel)
        assertEquals(late45.scheduledMs + 1640_000L, late45.expectedMs)

        // Board 128 / 130 do not appear in the 237 -> 250 timetable, so they cannot show up.
        assertTrue(candidates.none { it.train == "128" || it.train == "130" })
        assertEquals(1, candidates.count { it.delayed })
    }

    @Test
    fun `one minute wobble is not a delay but two minutes is`() {
        val legs = listOf(leg("A", "48", 10, 0), leg("B", "48", 10, 10), leg("C", "48", 10, 20))
        val board = listOf(
            boardEntry("A", 10, 0, 60),
            boardEntry("B", 10, 10, 119),
            boardEntry("C", 10, 20, 120),
        )
        val byTrain = DeparturePlanner.candidates(legs, board, MOROCCO, allBrands).associateBy { it.train }

        val a = byTrain.getValue("A")
        assertFalse(a.delayed)
        assertEquals(0, a.delayMinutes)
        assertEquals(at(10, 0), a.expectedMs)

        val b = byTrain.getValue("B")
        assertTrue(b.delayed)
        assertEquals(2, b.delayMinutes)
        assertEquals(at(10, 10) + 119_000L, b.expectedMs)

        val c = byTrain.getValue("C")
        assertTrue(c.delayed)
        assertEquals(2, c.delayMinutes)
        assertEquals(at(10, 20) + 120_000L, c.expectedMs)
    }

    @Test
    fun `implausible delays are ignored`() {
        val legs = listOf(leg("A", "48", 10, 0), leg("B", "48", 11, 0), leg("C", "48", 12, 0))
        val board = listOf(
            boardEntry("A", 10, 0, 7 * 3600, 3), // more than six hours: bad data
            boardEntry("B", 11, 0, -300, 0), // running early
            boardEntry("C", 12, 0, 6 * 3600, 3), // exactly the cap: trusted
        )
        val byTrain = DeparturePlanner.candidates(legs, board, MOROCCO, allBrands).associateBy { it.train }

        assertFalse(byTrain.getValue("A").delayed)
        assertEquals(at(10, 0), byTrain.getValue("A").expectedMs)
        assertFalse(byTrain.getValue("B").delayed)
        assertEquals(at(11, 0), byTrain.getValue("B").expectedMs)
        assertTrue(byTrain.getValue("C").delayed)
        assertEquals(360, byTrain.getValue("C").delayMinutes)
    }

    @Test
    fun `brand filters keep only selected brands and always keep unknown ones`() {
        val legs = listOf(
            leg("T", "48", 10, 0),
            leg("A", "58", 10, 10),
            leg("B", "10002", 10, 20),
            leg("S", "1000", 10, 30),
        )

        assertEquals(listOf("T", "S"), DeparturePlanner.candidates(legs, emptyList(), MOROCCO, setOf(Brand.TNR)).map { it.train })
        assertEquals(
            listOf("A", "S"),
            DeparturePlanner.candidates(legs, emptyList(), MOROCCO, setOf(Brand.AL_ATLAS)).map { it.train },
        )
        assertEquals(
            listOf("T", "A", "B", "S"),
            DeparturePlanner.candidates(legs, emptyList(), MOROCCO, setOf(Brand.TNR, Brand.AL_ATLAS, Brand.AL_BORAQ)).map { it.train },
        )
        // Other gammes are shown whatever the chips say.
        assertEquals(listOf("S"), DeparturePlanner.candidates(legs, emptyList(), MOROCCO, emptySet()).map { it.train })
        assertEquals(Brand.OTHER, DeparturePlanner.candidates(legs, emptyList(), MOROCCO, allBrands).single { it.train == "S" }.brand)
    }

    @Test
    fun `trains stay five minutes after expected departure then drop`() {
        val candidates = DeparturePlanner.candidates(listOf(leg("A", "48", 18, 0)), emptyList(), MOROCCO, allBrands)

        assertEquals(1, DeparturePlanner.upcoming(candidates, at(18, 4, 59), emptySet()).size)
        // At exactly 18:05:00 the five-minute grace is over.
        assertTrue(DeparturePlanner.upcoming(candidates, at(18, 5, 0), emptySet()).isEmpty())
        assertTrue(DeparturePlanner.upcoming(candidates, at(18, 5, 1), emptySet()).isEmpty())
    }

    @Test
    fun `board listed train lingers at most thirty minutes past expected`() {
        val candidates = DeparturePlanner.candidates(listOf(leg("A", "48", 18, 0)), emptyList(), MOROCCO, allBrands)

        // Still on ONCF's live board: kept past the grace period...
        assertEquals(1, DeparturePlanner.upcoming(candidates, at(18, 10, 0), setOf("A")).size)
        assertEquals(1, DeparturePlanner.upcoming(candidates, at(18, 29, 59), setOf("A")).size)
        // ...but never longer than 30 minutes, so a stale board row cannot pin the widget.
        assertTrue(DeparturePlanner.upcoming(candidates, at(18, 30, 0), setOf("A")).isEmpty())
        // And once the board drops it, only the five-minute grace applies.
        assertTrue(DeparturePlanner.upcoming(candidates, at(18, 5, 0), emptySet()).isEmpty())
    }

    @Test
    fun `expected departure order is used and delay text is formatted`() {
        val items = DeparturePlanner.plan(at(18, 5), MOROCCO, 12, outboundLegs(), emptyList(), outboundBoard(), allBrands)

        assertEquals(11, items.size)
        assertTrue(items.none { it.isDivider })
        assertEquals(
            listOf("168", "52", "54", "56", "130", "132", "60", "134", "62", "206", "138"),
            items.map { it.train },
        )
        // 128 left at 18:00 and is not on ONCF's board; at 18:05 its five-minute grace is over.
        assertTrue(items.none { it.train == "128" })

        val first = items.first()
        assertEquals(DepartureItem.KIND_DEPARTURE, first.kind)
        assertEquals("18:10", first.expectedText)
        assertFalse(first.delayed)
        assertEquals("", first.delayLine)

        val late = items.single { it.train == "130" }
        assertTrue(late.delayed)
        assertEquals(24, late.delayMinutes)
        assertEquals(3, late.delayLevel)
        assertEquals("19:24", late.expectedText)
        assertEquals("19:00", late.scheduledText)
        assertEquals("was 19:00 · +24 min", late.delayLine)
        assertEquals("atlas", late.brand)
        assertEquals("58", late.gamme)
        // Sorted by expected departure: the delayed 19:00 train now leaves between 19:22 and 20:00.
        assertEquals(listOf("56", "130", "132"), items.subList(3, 6).map { it.train })

        val onTime = items.single { it.train == "52" }
        assertEquals("18:22", onTime.expectedText)
        assertEquals("18:22", onTime.scheduledText)
        assertEquals("", onTime.delayLine)
        assertEquals("tnr", onTime.brand)
        assertEquals(at(18, 22), onTime.expectedMs)
    }

    @Test
    fun `at 17_50 the 18_00 train is still listed during its grace period`() {
        val items = DeparturePlanner.plan(at(17, 50), MOROCCO, 12, outboundLegs(), emptyList(), outboundBoard(), allBrands)

        assertEquals(12, items.size)
        assertEquals("128", items.first().train)
        assertEquals("18:00", items.first().expectedText)
        assertFalse(items.first().delayed) // not on the board, so no delay is invented
        assertEquals(listOf("128", "168", "52"), items.take(3).map { it.train })
        assertEquals(1, items.count { it.delayed })
    }

    @Test
    fun `return direction orders the delayed 18_52 train after 19_29`() {
        val items = DeparturePlanner.plan(at(18, 5), MOROCCO, 12, returnLegs(), emptyList(), returnBoard(), allBrands)

        assertEquals(12, items.size)
        assertEquals(
            listOf("43", "620", "45", "47", "622", "49", "51", "624", "55", "626", "57", "MA"),
            items.map { it.train },
        )
        val late45 = items.single { it.train == "45" }
        assertTrue(late45.delayed)
        assertEquals(27, late45.delayMinutes)
        assertEquals("19:19", late45.expectedText)
        assertEquals("18:52", late45.scheduledText)
        assertEquals("was 18:52 · +27 min", late45.delayLine)
        assertEquals(1, items.count { it.delayed })
    }

    @Test
    fun `late evening list is topped up with tomorrow after a divider`() {
        val today = outboundLegs()
        val items = DeparturePlanner.plan(at(19, 5), MOROCCO, 12, today, nextDay(today), outboundBoard(), allBrands)

        assertEquals(13, items.size)
        // 19:05: 54, 56, 130 (delayed), 132, 60, 134, 62, 206, 138
        assertEquals(listOf("54", "56", "130", "132", "60", "134", "62", "206", "138"), items.take(9).map { it.train })
        assertEquals(DepartureItem.KIND_DIVIDER, items[9].kind)
        assertTrue(items[9].isDivider)
        assertEquals("Tomorrow", items[9].dividerText)
        assertEquals(listOf("TM", "507", "AM"), items.drop(10).map { it.train })
        assertEquals(listOf("04:50", "05:43", "06:07"), items.drop(10).map { it.expectedText })
    }

    @Test
    fun `tomorrow never inherits today's delays and has no divider when today is full`() {
        val today = outboundLegs()
        val tomorrow = nextDay(today)

        // Late at night nothing is left today: divider first, then only tomorrow's trains.
        val late = DeparturePlanner.plan(at(23, 30), MOROCCO, 40, today, tomorrow, outboundBoard(), allBrands)
        assertEquals(41, late.size)
        assertTrue(late.first().isDivider)
        assertEquals("divider", late.first().kind)
        val tomorrowTrains = late.drop(1)
        assertEquals(40, tomorrowTrains.size)
        assertTrue(tomorrowTrains.all { it.kind == DepartureItem.KIND_DEPARTURE && !it.delayed && it.delayLine.isEmpty() })
        assertEquals("TM", tomorrowTrains.first().train)
        assertEquals("04:50", tomorrowTrains.first().expectedText)
        // Today's board says 130 leaves 24 minutes late at 19:24; tomorrow's 130 is on time at 19:00.
        val tomorrow130 = tomorrowTrains.single { it.train == "130" }
        assertFalse(tomorrow130.delayed)
        assertEquals("19:00", tomorrow130.expectedText)
        assertEquals(0, tomorrow130.delayMinutes)
        assertEquals(at(19, 0) + 86_400_000L, tomorrow130.expectedMs)

        // 17:50 still has 12 trains today, so tomorrow is not mixed in at all.
        val full = DeparturePlanner.plan(at(17, 50), MOROCCO, 12, today, tomorrow, outboundBoard(), allBrands)
        assertEquals(12, full.size)
        assertTrue(full.none { it.isDivider })
    }
}
