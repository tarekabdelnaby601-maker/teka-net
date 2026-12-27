package com.tarek.tekanet.domain

/**
 * The wait after wrong passwords and wrong codes.
 *
 * One place for both locks: the app lock's password and the parent's code each had their
 * own copy of the ladder, so the two could drift apart with nothing to notice. The numbers
 * are his: no wait for the first two tries, then a doubling wait, and a lockout that starts
 * at thirty seconds and doubles to eight minutes.
 */
object Lockout {

    /** Wrong tries allowed before a wait starts. */
    const val MAX_ATTEMPTS = 5

    /** The first lockout, doubled per further lockout up to eight minutes. */
    const val FIRST_SECONDS = 30

    /**
     * The wait after [failures] wrong tries in a row.
     *
     * Zero for the first two, so a fat finger is not punished; then five seconds doubling
     * to a minute.
     */
    fun waitMillis(failures: Int): Long = when {
        failures <= 2 -> 0L
        else -> minOf(60_000L, 5_000L shl (failures - 3).coerceAtMost(4))
    }

    /** The wait after the [count]-th lockout, in seconds: 30, 60, ... capped at 480. */
    fun lockoutSeconds(count: Int): Int = FIRST_SECONDS shl (count - 1).coerceAtMost(4)
}
