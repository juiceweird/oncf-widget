package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.widget.RecheckScheduler
import org.junit.Assert.assertEquals
import org.junit.Test

class RecheckSchedulerTest {

    private val expected = 10_000_000L

    @Test
    fun `recheck fires five minutes after the expected departure`() {
        val now = expected - 10 * 60_000L
        assertEquals(expected + 5 * 60_000L, RecheckScheduler.triggerAt(expected, now))
        assertEquals(expected + 5 * 60_000L, RecheckScheduler.triggerAt(expected, expected))
    }

    @Test
    fun `a target that is about to be due is still used as is`() {
        val target = expected + 5 * 60_000L
        assertEquals(target, RecheckScheduler.triggerAt(expected, target - 15_001L))
        assertEquals(target, RecheckScheduler.triggerAt(expected, target - 60_000L))
    }

    @Test
    fun `a target already within the margin retries in a minute instead`() {
        val target = expected + 5 * 60_000L
        val almostDue = target - 15_000L
        assertEquals(almostDue + 60_000L, RecheckScheduler.triggerAt(expected, almostDue))
        assertEquals(target + 60_000L, RecheckScheduler.triggerAt(expected, target))
        assertEquals(target + 60_001L, RecheckScheduler.triggerAt(expected, target + 1))
    }

    @Test
    fun `a train that should have left long ago still rechecks every minute`() {
        // While a stale train is still listed, the check keeps running a minute ahead until the
        // train drops out of the list (at most 30 minutes after its expected departure).
        val longPast = expected + 25 * 60_000L
        assertEquals(longPast + 60_000L, RecheckScheduler.triggerAt(expected, longPast))
        assertEquals(5 * 60_000L, RecheckScheduler.RECHECK_DELAY_MS)
        assertEquals(60_000L, RecheckScheduler.PAST_RETRY_MS)
    }
}
