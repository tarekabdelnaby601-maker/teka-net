package com.tarek.tekanet.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The panel's arithmetic: the year's months, and one number per day from two tables. */
class RangePanelTest {

    private val today = LocalDate.of(2026, 3, 14)

    @Test
    fun `a year is twelve months up to today`() {
        val bars = RangeMath.monthBars(2026, today, mapOf("2026-01" to 5L))
        assertEquals(3, bars.size)
        assertEquals("2026-01", bars.first().date)
        assertTrue(bars.first().measured)
        assertEquals(5L, bars.first().bytes)
        // A month with no stored day is unmeasured, not a measured zero.
        assertFalse(bars[1].measured)
    }

    @Test
    fun `a finished year is twelve bars`() {
        val bars = RangeMath.monthBars(2025, today, emptyMap())
        assertEquals(12, bars.size)
        assertTrue(bars.none { it.measured })
    }

    @Test
    fun `the year starts on the first of january`() {
        assertEquals(
            LocalDate.of(2026, 1, 1),
            RangeMath.startOf(RangeMath.Kind.YEAR, today, null),
        )
    }

    @Test
    fun `the day row wins over the app rows`() {
        val perDay = RangeTotals.perDay(
            dayTotals = mapOf("2026-03-13" to 900L),
            appTotals = mapOf("2026-03-13" to 700L, "2026-03-12" to 400L),
        )
        assertEquals(900L, perDay["2026-03-13"])
        assertEquals(400L, perDay["2026-03-12"])
        assertEquals(1_300L, RangeTotals.total(perDay))
        assertEquals(2, RangeTotals.measured(perDay))
    }

    @Test
    fun `a day only the app rows know still counts`() {
        // Beyond 31 days there are no day rows at all: the year is the per-app sum.
        val perDay = RangeTotals.perDay(emptyMap(), mapOf("2026-01-04" to 250L))
        assertEquals(250L, perDay["2026-01-04"])
        assertEquals(1, RangeTotals.measured(perDay))
    }
}
