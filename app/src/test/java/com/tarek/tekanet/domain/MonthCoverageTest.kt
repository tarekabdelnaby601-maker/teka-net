package com.tarek.tekanet.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The month rule every quota screen uses: no rows is unknown, short is shown with its coverage. */
class MonthCoverageTest {

    @Test
    fun `a month with no rows is not shown`() {
        assertFalse(MonthCoverage.isKnown(0))
        assertFalse(MonthCoverage.isShowable("2026-12", "2026-12", 0))
    }

    @Test
    fun `a month with any row is shown`() {
        assertTrue(MonthCoverage.isKnown(1))
        assertTrue(MonthCoverage.isShowable("2026-12", "2026-12", 1))
    }

    @Test
    fun `last month's number is never this month's`() {
        assertFalse(MonthCoverage.isShowable("2026-11", "2026-12", 30))
    }

    @Test
    fun `a month short of days is shown but not complete`() {
        assertTrue(MonthCoverage.isShowable("2026-12", "2026-12", 5))
        assertFalse(MonthCoverage.isComplete(5, "2026-12-08"))
        assertTrue(MonthCoverage.isComplete(8, "2026-12-08"))
    }

    @Test
    fun `days elapsed comes from the trusted day key`() {
        assertEquals(1, MonthCoverage.daysElapsed("2026-12-01"))
        assertEquals(31, MonthCoverage.daysElapsed("2026-12-31"))
    }

    // ---- what the dashboard, the hub and the stats card all ask -------------------

    @Test
    fun `a month with no rows is not showable`() {
        assertFalse(MonthCoverage.isShowable("2026-12", "2026-12", 0))
    }

    @Test
    fun `a partial month is showable`() {
        assertTrue(MonthCoverage.isShowable("2026-12", "2026-12", 3))
    }

    @Test
    fun `last month's key is not this month`() {
        assertFalse(MonthCoverage.isShowable("2026-11", "2026-12", 30))
    }

    @Test
    fun `a missing key is not showable`() {
        assertFalse(MonthCoverage.isShowable(null, "2026-12", 30))
    }

    @Test
    fun `an empty key is not showable`() {
        assertFalse(MonthCoverage.isShowable("", "2026-12", 30))
    }

    @Test
    fun `a month is complete only when it covers the days elapsed`() {
        assertTrue(MonthCoverage.isComplete(5, "2026-12-05"))
        assertFalse(MonthCoverage.isComplete(4, "2026-12-05"))
    }

    @Test
    fun `the straddling day counts in the month it is keyed to`() {
        // The day key is the trusted one: a row keyed to the 1st belongs to the new month
        // even though its buckets started in the old one.
        assertTrue(MonthCoverage.isShowable("2026-12", "2026-12", 1))
        assertFalse(MonthCoverage.isShowable("2026-11", "2026-12", 31))
    }
}
