package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DepartureItem
import io.github.juiceweird.oncfwidget.data.FetchState
import io.github.juiceweird.oncfwidget.data.Snapshot
import io.github.juiceweird.oncfwidget.data.SnapshotJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotJsonTest {

    private val snapshot = Snapshot(
        state = FetchState.ERROR,
        fetchedAtMs = 1_797_777_777_000L,
        items = listOf(
            DepartureItem(
                kind = DepartureItem.KIND_DEPARTURE,
                train = "130",
                brand = "atlas",
                gamme = "58",
                scheduledMs = 1000L,
                expectedMs = 1000L + 1_468_000L,
                delayed = true,
                delayMinutes = 24,
                delayLevel = 3,
                scheduledText = "19:00",
                expectedText = "19:24",
                delayLine = "was 19:00 · +24 min",
                finalStationCode = "110",
            ),
            DepartureItem(kind = DepartureItem.KIND_DIVIDER, dividerText = "Tomorrow"),
            DepartureItem(
                kind = DepartureItem.KIND_DEPARTURE,
                train = "TM",
                brand = "atlas",
                gamme = "58",
                scheduledMs = 5000L,
                expectedMs = 5000L,
                scheduledText = "04:50",
                expectedText = "04:50",
            ),
        ),
        message = "ONCF unreachable (timeout)",
        origin = "250",
        dest = "237",
    )

    @Test
    fun `snapshot survives a json round trip`() {
        val restored = SnapshotJson.fromJson(SnapshotJson.toJson(snapshot))
        assertEquals(snapshot, restored)
    }

    @Test
    fun `changing filters while offline hides cached trains without removing the cache`() {
        val visible = snapshot.visibleFor(setOf(Brand.TNR))
        assertTrue(visible.items.isEmpty())
        assertEquals(FetchState.ERROR, visible.state)
        assertEquals(3, snapshot.items.size)
    }

    @Test
    fun `a cached terminus only fills in the same service of the same route`() {
        val known = snapshot.items.first()
        val same = known.copy(finalStationCode = null)
        val tomorrow = same.copy(scheduledMs = same.scheduledMs + 86_400_000L)
        val current = snapshot.copy(items = listOf(same, tomorrow))
        val merged = current.withKnownDestinations(snapshot)
        assertEquals(known.finalStationCode, merged.items.first().finalStationCode)
        assertNull(merged.items.last().finalStationCode)
        assertNull(current.copy(dest = "200").withKnownDestinations(snapshot).items.first().finalStationCode)
    }

    @Test
    fun `defaults keep old or minimal payloads readable`() {
        val restored = SnapshotJson.fromJson("""{"state":"OK","fetchedAtMs":123,"items":[]}""")!!
        assertEquals(FetchState.OK, restored.state)
        assertEquals(123L, restored.fetchedAtMs)
        assertTrue(restored.items.isEmpty())
        assertNull(restored.message)
        assertEquals("", restored.origin)
        assertEquals("", restored.dest)
    }

    @Test
    fun `garbage is rejected instead of crashing the widget`() {
        assertNull(SnapshotJson.fromJson("not json"))
        assertNull(SnapshotJson.fromJson(""))
        assertNull(SnapshotJson.fromJson("[1,2,3]"))
    }

    @Test
    fun `copy keeps the list for the error state`() {
        val offline = snapshot.copy(state = FetchState.ERROR, message = "offline")
        val restored = SnapshotJson.fromJson(SnapshotJson.toJson(offline))!!
        assertEquals(FetchState.ERROR, restored.state)
        assertEquals("offline", restored.message)
        assertEquals(snapshot.items, restored.items)
        assertFalse(restored.items.isEmpty())
    }
}
