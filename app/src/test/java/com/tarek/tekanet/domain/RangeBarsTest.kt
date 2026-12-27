package com.tarek.tekanet.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bars a range draws, and the hard stop that keeps the builder from looping. */
class RangeBarsTest {

    private val today = LocalDate.of(2026, 3, 31)

    @Test
    fun `a 31 day range is 31 bars, oldest first`() {
        val bars = RangeMath.bars(today.minusDays(30), today, emptyMap())
        assertEquals(31, bars.size)
        assertEquals("2026-03-01", bars.first().date)
        assertEquals("2026-03-31", bars.last().date)
    }

    @Test
    fun `a long range is drawn day by day up to the hard cap`() {
        // The panel draws a from-date range of up to a year and trims the chart itself; the
        // builder's only job is to never loop for ever.
        val bars = RangeMath.bars(today.minusDays(40), today, emptyMap())
        assertEquals(41, bars.size)
        assertTrue(bars.size <= RangeMath.MAX_BARS)
    }

    @Test
    fun `a stored day is measured and a missing day is not`() {
        val bars = RangeMath.bars(today.minusDays(2), today, mapOf("2026-03-30" to 500L))
        assertEquals(3, bars.size)
        assertEquals(500L, bars.first { it.date == "2026-03-30" }.bytes)
        assertTrue(bars.first { it.date == "2026-03-30" }.measured)
        assertTrue(!bars.first { it.date == "2026-03-31" }.measured)
    }

    @Test
    fun `a start after today has no bars`() {
        assertTrue(RangeMath.bars(today.plusDays(1), today, emptyMap()).isEmpty())
    }

    @Test
    fun `the quota share is divided over measured days only`() {
        val start = today.minusDays(6)
        val bars = RangeMath.bars(start, today, mapOf("2026-03-30" to 1L))
        val measured = RangeMath.measuredDays(bars)
        assertEquals(1, measured)
        // The number the ring is drawn against: one measured day of March's 31, not a
        // week's worth of quota for a week with one day of data in it.
        assertEquals(
            12_000_000_000L / 31,
            RangeMath.quotaShare(12_000_000_000L, measured, start, today),
        )
    }
}
