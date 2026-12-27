package com.tarek.tekanet.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The midnight seam: one bucket that holds bytes from both days must be counted in exactly
 * one of them, or a month reads higher than the sum of its days.
 */
class BucketSeamTest {

    private val hour = 3_600_000L
    private val day1From = 0L
    private val midnight = 24 * hour
    private val day2To = 48 * hour

    // One bucket that starts at 23:00 and ends at 01:00: it straddles the seam.
    private val straddling = BucketSeam.Span(midnight - hour, midnight + hour)

    @Test
    fun `the earlier day drops the bucket that ends after it`() {
        val kept = BucketSeam.keep(listOf(straddling), day1From, midnight, keepTrailing = false)
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `the later day keeps it as its head bucket`() {
        val kept = BucketSeam.keep(listOf(straddling), midnight, day2To, keepTrailing = false)
        assertEquals(1, kept.size)
    }

    @Test
    fun `across both days the bucket is counted once, not twice`() {
        val day1 = BucketSeam.keep(listOf(straddling), day1From, midnight, keepTrailing = false)
        val day2 = BucketSeam.keep(listOf(straddling), midnight, day2To, keepTrailing = false)
        assertEquals(1, day1.size + day2.size)
    }

    @Test
    fun `an explicit keepTrailing still keeps it, and that is the double count`() {
        // The parameter exists but no production path asks for it: keeping the trailing
        // bucket of one window while the next keeps its head bucket counts it twice, which
        // is the bug this object exists to prevent.
        val day1 = BucketSeam.keep(listOf(straddling), day1From, midnight, keepTrailing = true)
        val day2 = BucketSeam.keep(listOf(straddling), midnight, day2To, keepTrailing = false)
        assertEquals(2, day1.size + day2.size)
    }

    @Test
    fun `a window that ends now still drops the bucket that ends after it`() {
        // The live path used to keep its last bucket, so the pre-midnight part of the
        // straddling bucket sat in today's row and the whole bucket came back tomorrow.
        // The rule is the same for a window that ends now and one that closed.
        val kept = BucketSeam.keep(listOf(straddling), day1From, midnight, keepTrailing = false)
        assertTrue(kept.isEmpty())
    }

    @Test
    fun `the bucket still filling at the end of today is dropped, not counted early`() {
        val filling = BucketSeam.Span(day2To - hour, day2To + hour)
        assertTrue(BucketSeam.keep(listOf(filling), midnight, day2To, keepTrailing = false).isEmpty())
    }

    @Test
    fun `a bucket that starts at the end belongs to the next day`() {
        val next = BucketSeam.Span(midnight, midnight + hour)
        assertTrue(BucketSeam.keep(listOf(next), day1From, midnight, keepTrailing = false).isEmpty())
        assertEquals(1, BucketSeam.keep(listOf(next), midnight, day2To, keepTrailing = false).size)
    }

    @Test
    fun `several buckets are split between the two days, none counted twice`() {
        val spans = listOf(
            BucketSeam.Span(day1From, hour),                    // wholly day 1
            BucketSeam.Span(midnight - 2 * hour, midnight - hour), // wholly day 1
            straddling,                                          // the seam
            BucketSeam.Span(midnight + hour, midnight + 2 * hour), // wholly day 2
            BucketSeam.Span(midnight + 2 * hour, day2To),         // wholly day 2
        )
        val day1 = BucketSeam.keep(spans, day1From, midnight, keepTrailing = false)
        val day2 = BucketSeam.keep(spans, midnight, day2To, keepTrailing = false)
        assertEquals(2, day1.size)
        assertEquals(3, day2.size)
        assertEquals(spans.size, day1.size + day2.size)
    }

    @Test
    fun `one bucket covering the whole window belongs to the day it ends in`() {
        // It ends after midnight, so the earlier day drops it and the later day keeps it:
        // kept by both, the same bytes were counted twice.
        val whole = BucketSeam.Span(day1From - hour, midnight + hour)
        assertEquals(0, BucketSeam.keep(listOf(whole), day1From, midnight, keepTrailing = false).size)
        assertEquals(1, BucketSeam.keep(listOf(whole), midnight, day2To, keepTrailing = false).size)
    }

    @Test
    fun `a bucket entirely before the window is dropped`() {
        val early = BucketSeam.Span(day1From, day1From + hour)
        assertTrue(BucketSeam.keep(listOf(early), midnight, day2To, keepTrailing = true).isEmpty())
    }
}
