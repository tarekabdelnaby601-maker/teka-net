package com.tarek.tekanet.domain

/**
 * Whether a day may be written lower than the row it replaces.
 *
 * A day measured from a live counter may only grow: an earlier read can hold bytes the
 * system has since rolled up differently, and a document pulled from the family used to
 * replace a larger local row and lift a quota cut that should have been in force.
 *
 * A finished day whose window has closed is the one exception, and it is the whole point:
 * the live row can still hold the bucket that straddles midnight, so it is too high, and
 * nothing reads that day again to correct it - the settled marker stops the second read.
 */
object DayFloor {

    fun keep(stored: Long?, fresh: Long, keepFloor: Boolean): Long =
        if (keepFloor && stored != null && stored > fresh) stored else fresh
}
