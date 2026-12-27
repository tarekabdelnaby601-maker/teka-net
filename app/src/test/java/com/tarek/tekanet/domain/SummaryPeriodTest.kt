package com.tarek.tekanet.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The five periods, and what each one covers on the days that are easy to get wrong. */
class SummaryPeriodTest {

    private val today = LocalDate.of(2026, 3, 2)

    @Test
    fun `today is one day and never more`() {
        assertEquals(listOf("2026-03-02"), SummaryPeriod.Today.days(today))
    }

    @Test
    fun `the week is the last seven days, oldest first`() {
        val days = SummaryPeriod.ThisWeek.days(today)
        assertEquals(7, days.size)
        assertEquals("2026-02-24", days.first())
        assertEquals("2026-03-02", days.last())
    }

    @Test
    fun `this month stops at today, not at the end of the month`() {
        val days = SummaryPeriod.ThisMonth.days(today)
        assertEquals(2, days.size)
        assertEquals("2026-03-01", days.first())
        assertEquals("2026-03-02", days.last())
    }

    @Test
    fun `a past month is its whole length, including the 31st`() {
        val days = SummaryPeriod.OneMonth("2026-01").days(today)
        assertEquals(31, days.size)
        assertEquals("2026-01-31", days.last())
    }

    @Test
    fun `february is 28 days in a plain year and 29 in a leap year`() {
        assertEquals(28, SummaryPeriod.OneMonth("2026-02").days(today).size)
        assertEquals(29, SummaryPeriod.OneMonth("2024-02").days(today).size)
    }

    @Test
    fun `a future day has nothing`() {
        assertTrue(SummaryPeriod.OneDay("2026-03-03").days(today).isEmpty())
    }

    @Test
    fun `a future month has nothing`() {
        assertTrue(SummaryPeriod.OneMonth("2026-04").days(today).isEmpty())
    }

    @Test
    fun `a month that is still running is capped at today`() {
        val days = SummaryPeriod.OneMonth("2026-03").days(today)
        assertEquals(2, days.size)
        assertEquals("2026-03-02", days.last())
    }

    @Test
    fun `a key that is not a date has nothing, not a crash`() {
        assertTrue(SummaryPeriod.OneDay("not-a-date").days(today).isEmpty())
        assertTrue(SummaryPeriod.OneMonth("2026-13").days(today).isEmpty())
    }

    @Test
    fun `the pickers offer newest first`() {
        assertEquals(listOf("2026-03-02", "2026-03-01"), SummaryPeriod.recentDays(today, 2))
        assertEquals(listOf("2026-03", "2026-02"), SummaryPeriod.recentMonths(today, 2))
    }
}
