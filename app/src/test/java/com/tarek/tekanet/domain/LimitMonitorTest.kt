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
    }

    @Test
    fun `over the quota is still the last stage`() {
        assertEquals(LimitMonitor.Stage.THREE_QUARTERS, LimitMonitor.stageReached(2_000L, quota))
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
        assertEquals(LimitMonitor.Stage.THREE_QUARTERS, LimitMonitor.stageReached(5_000L, 1_000L))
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
