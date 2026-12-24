package com.tarek.tekanet.domain

import java.time.LocalDate

/**
 * The five periods the summary can show, and the exact days each one covers.
 *
 * Every period is a run of day keys, because that is the only thing stored: one document
 * per device per day. A day with no row is a day this app did not measure, and the summary
 * says so instead of counting it as zero, which is the difference between "he used nothing"
 * and "nobody wrote it down".
 */
sealed interface SummaryPeriod {

    /** The days this period covers, oldest first, never later than [today]. */
    fun days(today: LocalDate): List<String>

    data object Today : SummaryPeriod {
        override fun days(today: LocalDate): List<String> = listOf(key(today))
    }

    /** The app's week is the last seven days, the same seven the dashboard adds up. */
    data object ThisWeek : SummaryPeriod {
        override fun days(today: LocalDate): List<String> =
            (6L downTo 0L).map { key(today.minusDays(it)) }
    }

    data object ThisMonth : SummaryPeriod {
        override fun days(today: LocalDate): List<String> =
            run(today.withDayOfMonth(1), today)
    }

    data class OneDay(val date: String) : SummaryPeriod {
        override fun days(today: LocalDate): List<String> {
            val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return emptyList()
            return if (parsed > today) emptyList() else listOf(key(parsed))
        }
    }

    data class OneMonth(val month: String) : SummaryPeriod {
        override fun days(today: LocalDate): List<String> {
            val parsed = runCatching { java.time.YearMonth.parse(month) }.getOrNull() ?: return emptyList()
            val start = parsed.atDay(1)
            val end = parsed.atEndOfMonth()
            val capped = if (end > today) today else end
            return if (start > capped) emptyList() else run(start, capped)
        }
    }

    companion object {
        fun key(date: LocalDate): String = date.toString()

        /** The keys the day picker offers: the last [count] days, newest first. */
        fun recentDays(today: LocalDate, count: Int): List<String> =
            (0 until count).map { key(today.minusDays(it.toLong())) }

        /** The keys the month picker offers: this month and the [count] before it. */
        fun recentMonths(today: LocalDate, count: Int): List<String> =
            (0 until count).map { back ->
                java.time.YearMonth.from(today).minusMonths(back.toLong()).toString()
            }

        private fun run(start: LocalDate, end: LocalDate): List<String> {
            val out = mutableListOf<String>()
            var day = start
            while (!day.isAfter(end)) {
                out += key(day)
                day = day.plusDays(1)
            }
            return out
        }
    }
}
