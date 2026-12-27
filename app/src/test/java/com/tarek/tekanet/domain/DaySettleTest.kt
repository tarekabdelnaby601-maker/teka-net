package com.tarek.tekanet.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The midnight seam: what a finished day's row becomes, and which days a month is missing.
 *
 * Both rules were inline in the sync manager, where nothing could hold them: the bucket that
 * straddles midnight was counted in two days, and a gap in the middle of a month was never
 * filled.
 */
class DaySettleTest {

    @Test
    fun `a closed window replaces the row, higher or lower`() {
        assertEquals(DaySettle.Action.REPLACE, DaySettle.decide(true, 900L, 800L))
        assertEquals(DaySettle.Action.REPLACE, DaySettle.decide(true, 800L, 900L))
        assertEquals(DaySettle.Action.REPLACE, DaySettle.decide(true, null, 900L))
    }

    @Test
    fun `an open window only ever grows the row`() {
        // The straddling bucket is still filling, so the day may not shrink between reads.
        assertEquals(DaySettle.Action.KEEP, DaySettle.decide(false, 900L, 900L))
        assertEquals(DaySettle.Action.KEEP, DaySettle.decide(false, 950L, 900L))
        assertEquals(DaySettle.Action.REPAIR, DaySettle.decide(false, 900L, 950L))
        assertEquals(DaySettle.Action.REPAIR, DaySettle.decide(false, null, 950L))
    }

    @Test
    fun `today is never a day to fill`() {
        val today = LocalDate.of(2026, 12, 25)
        val stored = setOf("2026-12-24")
        val missing = DaySettle.missingDays(today, stored, 35)
        // Oldest first, the order the walk fills them in.
        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04",
            "2026-12-05", "2026-12-06", "2026-12-07", "2026-12-08", "2026-12-09",
            "2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13", "2026-12-14",
            "2026-12-15", "2026-12-16", "2026-12-17", "2026-12-18", "2026-12-19",
            "2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23"), missing.map { it.toString() })
    }

    @Test
    fun `a gap in the middle of the month is filled, not only the days after the newest row`() {
        val today = LocalDate.of(2026, 12, 25)
        val stored = setOf("2026-12-01", "2026-12-02", "2026-12-20", "2026-12-24")
        val missing = DaySettle.missingDays(today, stored, 35).map { it.toString() }
        assertEquals("2026-12-03", missing.first())
        assertEquals("2026-12-19", missing[16])
        assertEquals("2026-12-23", missing.last())
        assertEquals(20, missing.size)
    }

    @Test
    fun `the walk starts in the month before when the tail is missing`() {
        // The phone stopped reporting on the 28th: on the 2nd the 29th to the 31st are still
        // unmeasured, and a walk that began on the 1st left them short for ever.
        val today = LocalDate.of(2027, 1, 2)
        val stored = setOf("2026-12-28")
        val missing = DaySettle.missingDays(today, stored, 35).map { it.toString() }
        assertEquals("2026-12-29", missing.first())
        assertEquals("2027-01-01", missing.last())
    }

    @Test
    fun `nothing missing on a phone that is up to date`() {
        val today = LocalDate.of(2026, 12, 25)
        val stored = (1..24).map { "2026-12-%02d".format(it) }.toSet()
        assertEquals(emptyList<LocalDate>(), DaySettle.missingDays(today, stored, 35))
    }
}
