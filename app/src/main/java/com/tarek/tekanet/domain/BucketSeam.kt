package com.tarek.tekanet.domain

/**
 * Which of the system's traffic buckets belong to one day's window.
 *
 * The counters are bucketed by Android on a grid that does not line up with midnight, so
 * one bucket can hold bytes from both sides of it. A bucket cannot be split, so it is
 * assigned to the day it ends in: the earlier day drops it, the later day keeps it as its
 * head bucket. Counted in both, one bucket a day was added twice and a month read higher
 * than the sum of its days - the child was cut before the quota was gone.
 */
object BucketSeam {

    /** A bucket's bounds in the counters' own clock. */
    data class Span(val start: Long, val end: Long)

    /**
     * The spans inside [from]..[to].
     *
     * There is no live-window exception: a span that ends after [to] belongs to the next
     * window whether this one has closed or still ends now. Keeping the last span of a
     * window that ends now put the pre-midnight part of the straddling span in today's row
     * and the next window then counted the same bytes again.
     *
     * [keepTrailing] is the explicit opt-in to that double count. No production path asks
     * for it: finalizing a finished day and filling a missed one both pass false.
     */
    fun keep(
        spans: List<Span>,
        from: Long,
        to: Long,
        keepTrailing: Boolean,
    ): List<Span> = spans.filter { span ->
        // Entirely before this window.
        if (span.end <= from) return@filter false
        // Starts at or after the end: it belongs to the next day.
        if (span.start >= to) return@filter false
        // Ends past this window: the next day owns it in full, as its head bucket.
        if (!keepTrailing && span.end > to) return@filter false
        true
    }
}
