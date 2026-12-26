package com.tarek.tekanet.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The ladder behind both locks.
 *
 * The app lock's password and the parent's code each had their own copy of these numbers,
 * so a phone could be walked through one of them faster than the other.
 */
class LockoutTest {

    @Test
    fun `the first two wrong tries are free`() {
        assertEquals(0L, Lockout.waitMillis(0))
        assertEquals(0L, Lockout.waitMillis(1))
        assertEquals(0L, Lockout.waitMillis(2))
    }

    @Test
    fun `the wait doubles from five seconds and stops at a minute`() {
        assertEquals(5_000L, Lockout.waitMillis(3))
        assertEquals(10_000L, Lockout.waitMillis(4))
        assertEquals(20_000L, Lockout.waitMillis(5))
        assertEquals(40_000L, Lockout.waitMillis(6))
        assertEquals(60_000L, Lockout.waitMillis(7))
        assertEquals(60_000L, Lockout.waitMillis(20))
    }

    @Test
    fun `a lockout starts at thirty seconds and stops at eight minutes`() {
        assertEquals(30, Lockout.lockoutSeconds(1))
        assertEquals(60, Lockout.lockoutSeconds(2))
        assertEquals(120, Lockout.lockoutSeconds(3))
        assertEquals(240, Lockout.lockoutSeconds(4))
        assertEquals(480, Lockout.lockoutSeconds(5))
        assertEquals(480, Lockout.lockoutSeconds(9))
    }

    @Test
    fun `five wrong tries is what starts a lockout`() {
        assertEquals(5, Lockout.MAX_ATTEMPTS)
    }
}
