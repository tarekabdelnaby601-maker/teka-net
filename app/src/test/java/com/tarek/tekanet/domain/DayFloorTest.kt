package com.tarek.tekanet.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** The rule that failed in the repository: max for a live day, replace for a closed one. */
class DayFloorTest {

    @Test
    fun `a live day never goes down`() {
        assertEquals(900L, DayFloor.keep(stored = 900L, fresh = 400L, keepFloor = true))
    }

    @Test
    fun `a live day still grows`() {
        assertEquals(1_200L, DayFloor.keep(stored = 900L, fresh = 1_200L, keepFloor = true))
    }

    @Test
    fun `a closed day is replaced even when it is lower`() {
        assertEquals(400L, DayFloor.keep(stored = 900L, fresh = 400L, keepFloor = false))
    }

    @Test
    fun `no stored row means the fresh number is written`() {
        assertEquals(400L, DayFloor.keep(stored = null, fresh = 400L, keepFloor = true))
    }
}
