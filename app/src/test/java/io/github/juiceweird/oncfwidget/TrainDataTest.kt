package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.BoardEntry
import io.github.juiceweird.oncfwidget.data.Leg
import io.github.juiceweird.oncfwidget.data.LiveBoards
import io.github.juiceweird.oncfwidget.data.TimetableCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.LocalDate

class TrainDataTest {
    @get:Rule val folder = TemporaryFolder()
    private val day = LocalDate.of(2026, 12, 20)
    private val now = casablanca(2026, 12, 20, 8, 0)
    private val legs = listOf(Leg("1", "58", now, now + 1_800_000))

    @Test
    fun `cache separates dates directions and backup preferences and recovers from corruption`() = runBlocking {
        val cache = TimetableCache(folder.root, true)
        cache.get("237", "250", day, now) { legs }
        assertEquals(legs, cache.get("237", "250", day, now) { error("unexpected fetch") }.legs)
        assertTrue(cache.get("250", "237", day, now) { emptyList() }.legs.isEmpty())
        assertTrue(cache.get("237", "250", day.plusDays(1), now) { emptyList() }.legs.isEmpty())
        assertTrue(TimetableCache(folder.root, false).get("237", "250", day, now) { emptyList() }.legs.isEmpty())
        folder.root.listFiles()!!.single().writeText("interrupted write")
        assertTrue(cache.get("237", "250", day, now) { emptyList() }.legs.isEmpty())
    }

    @Test
    fun `expired timetable is rechecked and usable on failure while cancellation is never swallowed`() = runBlocking {
        val cache = TimetableCache(folder.root, false)
        cache.get("237", "250", day, now) { legs }
        val later = now + 6 * 3600_000
        val stale = cache.get("237", "250", day, later) { throw IOException() }
        assertTrue(stale.stale)
        assertEquals(legs, stale.legs)
        val cancelled = runCatching { cache.get("237", "250", day, later) { throw kotlinx.coroutines.CancellationException() } }
        assertTrue(cancelled.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        val fresh = cache.get("237", "250", day, later) { legs }
        assertFalse(fresh.stale)
        assertEquals(legs, cache.get("237", "250", day, later) { error("unexpected fetch") }.legs)
    }

    @Test
    fun `only simultaneous board requests share the same result`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val entries = listOf(BoardEntry("1", 300, 600, 2))
        val first = async { LiveBoards.fetch("250", 1, true) { gate.await(); entries } }
        val second = async { LiveBoards.fetch("250", 1, true) { error("duplicate request") } }
        yield()
        assertTrue(LiveBoards.fetch("250", 1, false) { emptyList() }.isEmpty())
        assertTrue(LiveBoards.fetch("250", 2, true) { emptyList() }.isEmpty())
        gate.complete(Unit)
        assertEquals(entries, first.await())
        assertEquals(entries, second.await())
        assertTrue(LiveBoards.fetch("250", 1, true) { emptyList() }.isEmpty())
    }

    @Test
    fun `a widget swap cannot cancel another widget's live check`() = runBlocking {
        val first = async { LiveBoards.fetch("250", 1, true) { kotlinx.coroutines.awaitCancellation() } }
        val second = async { LiveBoards.fetch("250", 1, true) { emptyList() } }
        yield()
        first.cancelAndJoin()
        assertTrue(second.await().isEmpty())
    }
}
