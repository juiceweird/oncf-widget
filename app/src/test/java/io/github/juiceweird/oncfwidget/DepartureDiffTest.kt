package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.widget.clockChangedSince
import io.github.juiceweird.oncfwidget.widget.rowId
import io.github.juiceweird.oncfwidget.widget.rowsChanged
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DepartureDiffTest {
    private val first = DepartureItem(train = "43", scheduledMs = 60000, expectedMs = 60000, expectedText = "11:01")
    private val second = first.copy(train = "44", scheduledMs = 120000, expectedMs = 120000, expectedText = "11:02")

    @Test fun unchangedClocksAndFeedMetadataDoNotRefreshTheList() {
        val next = first.copy(delayLevel = 1, gamme = "new")
        assertFalse(rowsChanged(listOf(first), listOf(next)))
        assertFalse(next.clockChangedSince(first))
    }

    @Test fun lateDepartureReordersWithoutAnimatingItsNeighbour() {
        val late = first.copy(delayed = true, expectedMs = 180000, expectedText = "11:03")
        assertTrue(rowsChanged(listOf(first, second), listOf(second, late)))
        assertEquals(first.rowId, late.rowId)
        assertTrue(late.clockChangedSince(first))
        assertFalse(second.clockChangedSince(second))
    }

    @Test fun aNewTerminusRefreshesTheDestinationLabelWithoutAnimatingTheClock() {
        val next = first.copy(finalStationCode = "110")
        assertTrue(rowsChanged(listOf(first), listOf(next), showTrainDestination = true))
        assertFalse(rowsChanged(listOf(first), listOf(next)))
        assertFalse(next.clockChangedSince(first))
    }

    @Test fun tomorrowAndPlaceholdersHaveSeparateIdentities() {
        val tomorrow = first.copy(scheduledMs = first.scheduledMs + 86400000)
        val divider = DepartureItem(kind = DepartureItem.KIND_DIVIDER)
        val error = DepartureItem.message("Offline")
        assertNotEquals(first.rowId, tomorrow.rowId)
        assertNotEquals(divider.rowId, error.rowId)
        assertTrue(rowsChanged(listOf(first, divider, tomorrow), listOf(tomorrow)))
        assertTrue(rowsChanged(listOf(DepartureItem.message("Loading")), listOf(error)))
        assertFalse(divider.clockChangedSince(null))
    }

    @Test fun aDelayNoteCanChangeWithoutMovingTheClocks() {
        val late = first.copy(delayed = true, delayMinutes = 5)
        val revised = late.copy(delayLine = "was 10:56")
        assertTrue(rowsChanged(listOf(late), listOf(revised)))
        assertFalse(revised.clockChangedSince(late))
    }
}
