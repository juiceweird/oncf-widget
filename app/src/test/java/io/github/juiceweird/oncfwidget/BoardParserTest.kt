package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.BoardParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardParserTest {

    @Test
    fun `kenitra board parses on-time and delayed trains`() {
        val entries = BoardParser.parse(Fixtures.load("board_250.json"))

        assertEquals(10, entries.size)
        val delayed = entries.single { it.train == "130" }
        assertEquals(BoardParser.parseClock("19:00:00"), delayed.scheduledSec)
        assertEquals(1468, delayed.expectedSec - delayed.scheduledSec) // 19:24:28
        assertEquals(3, delayed.delayLevel)

        val onTime = entries.single { it.train == "52" }
        assertEquals("206", onTime.finalStationCode)
        assertEquals(onTime.scheduledSec, onTime.expectedSec)
        assertEquals(0, onTime.delayLevel)
        assertEquals(listOf("130"), entries.filter { it.delayLevel > 0 }.map { it.train })
    }

    @Test
    fun `sale board shows trains running 15 and 27 minutes late`() {
        val entries = BoardParser.parse(Fixtures.load("board_237.json"))

        assertEquals(10, entries.size)
        val t128 = entries.single { it.train == "128" }
        assertEquals(15 * 60 + 56, t128.expectedSec - t128.scheduledSec)
        assertEquals(2, t128.delayLevel)

        val t45 = entries.single { it.train == "45" }
        assertEquals(27 * 60 + 20, t45.expectedSec - t45.scheduledSec)
        assertEquals(3, t45.delayLevel)
    }

    @Test
    fun `clock parsing handles midnight and rejects garbage`() {
        assertEquals(0, BoardParser.parseClock("00:00:00"))
        assertEquals(86_400, BoardParser.parseClock("24:00:00"))
        assertEquals(47 * 3600 + 59 * 60 + 59, BoardParser.parseClock("47:59:59"))
        assertNull(BoardParser.parseClock(""))
        assertNull(BoardParser.parseClock(null))
        assertNull(BoardParser.parseClock("noon"))
        assertNull(BoardParser.parseClock("12:99:00"))
        assertNull(BoardParser.parseClock("48:00:00"))
    }

    @Test
    fun `late night delay crossing midnight counts forward`() {
        val json = """{"head":{"errorCode":0},"body":{"trains":[
            {"numTrain":"99","heureDepart":"23:58:00","realDepartureTime":"00:14:00","departureDelayLevel":2},
            {"numTrain":"98","heureDepart":"23:58:00","realDepartureTime":"24:14:00","departureDelayLevel":2},
            {"numTrain":"97","heureDepart":"23:58:00","realDepartureTime":"23:50:00","departureDelayLevel":0}
        ]}}"""
        val entries = BoardParser.parse(json).associateBy { it.train }

        assertEquals(16 * 60, entries.getValue("99").expectedSec - entries.getValue("99").scheduledSec)
        assertEquals(16 * 60, entries.getValue("98").expectedSec - entries.getValue("98").scheduledSec)
        // Real time earlier than scheduled (a train running early) is never a delay.
        assertEquals(0, entries.getValue("97").expectedSec - entries.getValue("97").scheduledSec)
        assertEquals(0, entries.getValue("97").delayLevel)
    }

    @Test
    fun `rows without a usable train number or time are skipped`() {
        val json = """{"head":{"errorCode":0},"body":{"trains":[
            {"numTrain":"","heureDepart":"10:00:00","realDepartureTime":"10:00:00"},
            {"numTrain":"77","heureDepart":"oops","realDepartureTime":"10:00:00"},
            {"numTrain":"78","heureDepart":"11:00:00","realDepartureTime":"11:05:00"}
        ]}}"""
        val entries = BoardParser.parse(json)
        assertEquals(1, entries.size)
        assertEquals("78", entries.single().train)
        assertNull(entries.single().finalStationCode)
        assertEquals(300, entries.single().expectedSec - entries.single().scheduledSec)
    }

    @Test
    fun `empty board is allowed`() {
        val json = """{"head":{"errorCode":0},"body":{"trains":[]}}"""
        assertTrue(BoardParser.parse(json).isEmpty())
    }
}
