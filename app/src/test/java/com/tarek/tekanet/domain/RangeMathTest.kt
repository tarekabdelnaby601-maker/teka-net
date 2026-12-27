package com.tarek.tekanet.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The child home's selector: the window, the bars and the colour it leads to. */
class RangeMathTest {

    private val today = LocalDate.of(2026, 12, 25)

    @Test
    fun `a week is the last seven days by the calendar`() {
        val start = RangeMath.startOf(RangeMath.Kind.WEEK, today, null)
        assertEquals(LocalDate.of(2026, 12, 19), start)
    }

    @Test
    fun `a week across the turn of the month keeps seven days`() {
        val start = RangeMath.startOf(RangeMath.Kind.WEEK, LocalDate.of(2027, 1, 3), null)
        assertEquals(LocalDate.of(2026, 12, 28), start)
    }

    @Test
    fun `a month starts on the first`() {
        assertEquals(
            LocalDate.of(2026, 12, 1),
            RangeMath.startOf(RangeMath.Kind.MONTH, today, null),
        )
    }

    @Test
    fun `a chosen date older than a year is clamped to the year, not honoured`() {
        // The day rows keep 31 days, but the per-app rows keep 366 and a range is added up
        // from those: the floor is the year, not the month.
        val start = RangeMath.startOf(RangeMath.Kind.FROM, today, "2024-01-01")
        assertEquals(today.minusDays((RangeMath.RANGE_DAYS - 1).toLong()), start)
    }

    @Test
    fun `a chosen date inside the year is kept`() {
        assertEquals(
            LocalDate.of(2026, 6, 1),
            RangeMath.startOf(RangeMath.Kind.FROM, today, "2026-06-01"),
        )
    }

    @Test
    fun `a chosen date inside the stored window is kept`() {
        assertEquals(
            LocalDate.of(2026, 12, 10),
            RangeMath.startOf(RangeMath.Kind.FROM, today, "2026-12-10"),
        )
    }

    @Test
    fun `every day in the window gets a bar and missing days are unmeasured`() {
        val start = LocalDate.of(2026, 12, 19)
        val stored = mapOf("2026-12-19" to 10L, "2026-12-25" to 40L)
        val bars = RangeMath.bars(start, today, stored)
        assertEquals(7, bars.size)
        assertEquals("2026-12-19", bars.first().date)
        assertEquals("2026-12-25", bars.last().date)
        assertTrue(bars.first().measured)
        assertFalse(bars[1].measured)
        assertEquals(0L, bars[1].bytes)
    }

    @Test
    fun `the total only adds measured days`() {
        val start = LocalDate.of(2026, 12, 23)
        val stored = mapOf("2026-12-24" to 500L, "2026-12-25" to 300L)
        assertEquals(800L, RangeMath.total(RangeMath.bars(start, today, stored)))
    }

    @Test
    fun `the quota share uses the days of the month each day falls in`() {
        // 7 days of a 31-day December at 12 GB a month.
        assertEquals(
            12_000_000_000L * 7 / 31,
            RangeMath.quotaShare(12_000_000_000L, 7, LocalDate.of(2026, 12, 19), today),
        )
        // A window from 25 January to 3 February: seven days of January's 31 and three of
        // February's 28. It used to take ten days out of 28, which is neither month.
        assertEquals(
            12_000_000_000L * 7 / 31 + 12_000_000_000L * 3 / 28,
            RangeMath.quotaShare(
                12_000_000_000L,
                10,
                LocalDate.of(2027, 1, 25),
                LocalDate.of(2027, 2, 3),
            ),
        )
    }

    @Test
    fun `no quota means no share`() {
        assertEquals(
            0L,
            RangeMath.quotaShare(0L, 7, LocalDate.of(2026, 12, 19), today),
        )
    }

    @Test
    fun `the share is divided over the measured days the caller sends`() {
        // ChildHomeViewModel sends RangeMath.measuredDays(bars), so a week with two
        // measured days carries two days of quota, not seven.
        val start = LocalDate.of(2026, 12, 19)
        val stored = mapOf("2026-12-24" to 500L, "2026-12-25" to 300L)
        val measured = RangeMath.measuredDays(RangeMath.bars(start, today, stored))
        assertEquals(2, measured)
        assertEquals(
            12_000_000_000L * 2 / 31,
            RangeMath.quotaShare(12_000_000_000L, measured, start, today),
        )
    }

    @Test
    fun `a window with no measured day still has a share of one day, not zero`() {
        // The ring divides by this: zero days would be a division by zero, and the screen
        // shows a dash in that case, but the number itself must stay sane.
        assertEquals(
            12_000_000_000L / 31,
            RangeMath.quotaShare(12_000_000_000L, 0, LocalDate.of(2026, 12, 19), today),
        )
    }

    @Test
    fun `the warning is the month against the month's quota`() {
        val quota = 12_000_000_000L
        assertEquals(RangeMath.Warning.NONE, RangeMath.warning(quota / 2, quota))
        assertEquals(RangeMath.Warning.HIGH, RangeMath.warning(quota * 8 / 10, quota))
        assertEquals(RangeMath.Warning.CRITICAL, RangeMath.warning(quota * 95 / 100, quota))
    }

    @Test
    fun `exactly three quarters is orange and exactly ninety is red`() {
        // The notice ladder fires its last stage at 90, so the ring turns at 90 too: the two
        // used to disagree on the same number.
        val quota = 1000L
        assertEquals(RangeMath.Warning.HIGH, RangeMath.warning(750L, quota))
        assertEquals(RangeMath.Warning.NONE, RangeMath.warning(749L, quota))
        assertEquals(RangeMath.Warning.HIGH, RangeMath.warning(899L, quota))
        assertEquals(RangeMath.Warning.CRITICAL, RangeMath.warning(900L, quota))
    }

    @Test
    fun `a start after today has no bars`() {
        assertTrue(
            RangeMath.bars(LocalDate.of(2026, 12, 26), today, emptyMap()).isEmpty(),
        )
    }

    @Test
    fun `an empty chosen date falls back to today`() {
        assertEquals(today, RangeMath.startOf(RangeMath.Kind.FROM, today, null))
        assertEquals(today, RangeMath.startOf(RangeMath.Kind.FROM, today, ""))
        assertEquals(today, RangeMath.startOf(RangeMath.Kind.FROM, today, "not-a-date"))
    }

    @Test
    fun `measured days count only the days with a row`() {
        val start = LocalDate.of(2026, 12, 19)
        val stored = mapOf("2026-12-19" to 10L, "2026-12-25" to 40L)
        val bars = RangeMath.bars(start, today, stored)
        assertEquals(2, RangeMath.measuredDays(bars))
    }

    @Test
    fun `no quota never warns`() {
        assertEquals(RangeMath.Warning.NONE, RangeMath.warning(5_000L, 0L))
    }
}
