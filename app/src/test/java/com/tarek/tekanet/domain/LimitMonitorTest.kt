package com.tarek.tekanet.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ladder is monotonic and never fires before the first quarter. */
class LimitMonitorTest {

    private val quota = 1_000L

    @Test
    fun `nothing before a quarter`() {
        assertNull(LimitMonitor.stageReached(0L, quota))
        assertNull(LimitMonitor.stageReached(249L, quota))
    }

    @Test
    fun `each stage fires at its own threshold`() {
        assertEquals(LimitMonitor.Stage.QUARTER, LimitMonitor.stageReached(250L, quota))
        assertEquals(LimitMonitor.Stage.HALF, LimitMonitor.stageReached(500L, quota))
        assertEquals(LimitMonitor.Stage.THREE_QUARTERS, LimitMonitor.stageReached(750L, quota))
        // The last stage sits where the ring turns red, so the notice and the colour agree.
        assertEquals(LimitMonitor.Stage.THREE_QUARTERS, LimitMonitor.stageReached(899L, quota))
        assertEquals(LimitMonitor.Stage.CRITICAL, LimitMonitor.stageReached(900L, quota))
        assertEquals(LimitMonitor.Stage.CRITICAL, LimitMonitor.stageReached(quota, quota))
    }

    @Test
    fun `over the quota is still the last stage`() {
        // The last stage is the one at 90 now, so past the quota does not fall back to
        // three quarters and stay there.
        assertEquals(LimitMonitor.Stage.CRITICAL, LimitMonitor.stageReached(2_000L, quota))
    }

    @Test
    fun `no quota means no stage`() {
        assertNull(LimitMonitor.stageReached(500L, 0L))
    }

    // ---- boundaries and the cases a phone really reaches --------------------------

    @Test
    fun `exactly a quarter fires`() {
        assertEquals(LimitMonitor.Stage.QUARTER, LimitMonitor.stageReached(250L, 1_000L))
    }

    @Test
    fun `exactly a half fires the half`() {
        assertEquals(LimitMonitor.Stage.HALF, LimitMonitor.stageReached(500L, 1_000L))
    }

    @Test
    fun `exactly three quarters fires the three quarters`() {
        assertEquals(LimitMonitor.Stage.THREE_QUARTERS, LimitMonitor.stageReached(750L, 1_000L))
    }

    @Test
    fun `over the quota still reads as the last stage`() {
        assertEquals(LimitMonitor.Stage.CRITICAL, LimitMonitor.stageReached(5_000L, 1_000L))
    }

    @Test
    fun `a zero quota has no stage`() {
        assertNull(LimitMonitor.stageReached(0L, 0L))
        assertNull(LimitMonitor.stageReached(10L, 0L))
    }

    @Test
    fun `a negative quota has no stage`() {
        assertNull(LimitMonitor.stageReached(10L, -1L))
    }

    @Test
    fun `the stages never go backwards as usage grows`() {
        var last = -1
        for (used in 0L..1_000L step 5) {
            val stage = LimitMonitor.stageReached(used, 1_000L)?.percent ?: 0
            assertTrue("stage went backwards at $used", stage >= last)
            last = stage
        }
    }
}

/** The ladder's table: every stage has its own notice, its own marker, and its own kind. */
class LimitLadderKeysTest {

    @Test
    fun `each stage has a kind of its own`() {
        val kinds = LimitMonitor.Stage.entries.map { LimitMonitor.kindOf(it) }
        assertEquals(LimitMonitor.Stage.entries.size, kinds.toSet().size)
        assertEquals(
            com.tarek.tekanet.data.model.AlertKind.LIMIT_NINETY,
            LimitMonitor.kindOf(LimitMonitor.Stage.CRITICAL),
        )
    }

    @Test
    fun `each stage has a marker of its own, per month`() {
        val markers = LimitMonitor.Stage.entries.map { LimitMonitor.markerOf(it, "2026-03") }
        assertEquals(LimitMonitor.Stage.entries.size, markers.toSet().size)
        assertTrue(markers.all { it.startsWith("quotaStage:2026-03:") })
        assertTrue(
            markers.none { it == LimitMonitor.markerOf(LimitMonitor.Stage.QUARTER, "2026-04") },
        )
    }
}
