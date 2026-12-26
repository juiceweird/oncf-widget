package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.widget.RecheckScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecheckSchedulerTest {

    private val first = DepartureItem(expectedMs = 10_000_000L)
    private val second = DepartureItem(expectedMs = first.expectedMs + 20 * 60_000L)
    private val snapshot = Snapshot(fetchedAtMs = 1L, items = listOf(first, second))
    private val firstCheck = first.expectedMs + 5 * 60_000L

    @Test
    fun `recheck fires five minutes after the expected departure`() {
        assertEquals(firstCheck, RecheckScheduler.triggerAt(snapshot, first.expectedMs))
        assertEquals(firstCheck, RecheckScheduler.triggerAt(snapshot, firstCheck - 1L))
    }

    @Test
    fun `after the first check use the next train instead of polling the first again`() {
        assertEquals(second.expectedMs + 5 * 60_000L, RecheckScheduler.triggerAt(snapshot, firstCheck))
        assertNull(RecheckScheduler.triggerAt(snapshot.copy(items = listOf(first)), firstCheck))
    }

    @Test
    fun `a failed refresh never rearms the cached departures`() {
        assertNull(RecheckScheduler.triggerAt(snapshot.copy(state = FetchState.ERROR), first.expectedMs))
        assertNull(RecheckScheduler.triggerAt(Snapshot(), first.expectedMs))
    }
}
