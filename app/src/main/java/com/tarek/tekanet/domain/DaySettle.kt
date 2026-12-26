package com.tarek.tekanet.domain

import java.time.LocalDate

/**
 * What to do with a finished day's row, and which days a month is missing.
 *
 * Pure, and out of the sync manager because this is the arithmetic the midnight seam is
 * made of: the bucket that straddles midnight belongs to the day it ends in, a day may only
 * grow while its window is still open, and a closed window is the final word.
 */
object DaySettle {

    enum class Action {
        /** The closed window's number replaces the row, higher or lower. */
        REPLACE,

        /** Nothing new: the row already holds at least this much. */
        KEEP,

        /** The row is written up to the larger of the two. */
        REPAIR,
    }

    fun decide(windowClosed: Boolean, stored: Long?, fresh: Long): Action = when {
        // A closed window is the final word: the live row may still hold the straddling
        // bucket, so it is replaced rather than max-ed.
        windowClosed -> Action.REPLACE
        stored != null && stored >= fresh -> Action.KEEP
        else -> Action.REPAIR
    }

    /**
     * The days between the month's start and today that have no stored row.
     *
     * From the earliest gap, which on the 2nd of a month is often the tail of the month
     * before: a phone that stopped reporting on the 28th left the 29th to the 31st
     * unmeasured for ever when the walk always began on the 1st. Today is excluded - the
     * live collector writes a row for it every few seconds - and [maxFillDays] only caps
     * how far back the walk starts, not how old a day may be.
     */
    fun missingDays(today: LocalDate, stored: Set<String>, maxFillDays: Int): List<LocalDate> {
        val monthStart = today.withDayOfMonth(1)
        val lookback = today.minusDays(maxFillDays.toLong()).toString()
        val latestStored = stored.asSequence()
            .filter { it != today.toString() && it >= lookback }
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .maxOrNull()
        // Never earlier than the cap: with a stored day inside the window the start is the
        // month's first, so the cap only bites when the window is longer than a month.
        val floor = today.minusDays(maxFillDays.toLong())
        val start = maxOf(
            if (latestStored == null) monthStart else minOf(monthStart, latestStored.plusDays(1)),
            floor,
        )
        return generateSequence(start) { it.plusDays(1) }
            .takeWhile { it.isBefore(today) }
            .filter { it.toString() !in stored }
            .toList()
    }
}
