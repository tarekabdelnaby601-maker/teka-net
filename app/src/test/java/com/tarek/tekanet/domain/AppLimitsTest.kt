package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.DeviceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A cap blocks the app it is set on, and nothing else. */
class AppLimitsTest {

    private fun settings(vararg limits: Pair<String, Int>) = DeviceSettings(
        perAppDataLimitsEnabled = true,
        perAppDataLimitsMb = limits.toMap(),
    )

    @Test
    fun `a cap of zero blocks nothing`() {
        // Zero is an unset cap, not "block at once": a cleared field used to read as a cap
        // the app was already over.
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 0),
            bytesByPackage = mapOf("com.a" to 5_000_000L),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `under the cap nothing is blocked`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2),
            bytesByPackage = mapOf("com.a" to 1_000_000L),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `at the cap the app is blocked`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2),
            bytesByPackage = mapOf("com.a" to 2_000_000L),
        )
        assertEquals(setOf("com.a"), blocked.keys)
    }

    @Test
    fun `an app with no row is not blocked by another app's use`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2),
            bytesByPackage = mapOf("com.b" to 9_000_000L),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `caps switched off block nothing`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 1).copy(perAppDataLimitsEnabled = false),
            bytesByPackage = mapOf("com.a" to 9_000_000L),
        )
        assertTrue(blocked.isEmpty())
    }

    // ---- the cap-vs-block distinction that caused two separate defects -------------

    @Test
    fun `a cap of zero is not a cap`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 0),
            bytesByPackage = mapOf("com.a" to 9_000_000L),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `a package with no bytes is not blocked`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2),
            bytesByPackage = emptyMap(),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `one byte under the cap is not blocked`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2),
            bytesByPackage = mapOf("com.a" to 1_999_999L),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `one byte over the cap is blocked`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2),
            bytesByPackage = mapOf("com.a" to 2_000_001L),
        )
        assertTrue("com.a" in blocked)
    }

    @Test
    fun `limits switched off block nothing whatever the usage`() {
        val blocked = AppLimits.blocked(
            settings = DeviceSettings(
                perAppDataLimitsEnabled = false,
                perAppDataLimitsMb = mapOf("com.a" to 1),
            ),
            bytesByPackage = mapOf("com.a" to 99_000_000L),
        )
        assertTrue(blocked.isEmpty())
    }

    @Test
    fun `only the app over its own cap is blocked`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 2, "com.b" to 2),
            bytesByPackage = mapOf("com.a" to 3_000_000L, "com.b" to 1_000_000L),
        )
        assertEquals(setOf("com.a"), blocked.keys)
    }

    @Test
    fun `the block carries the cap it ran out of`() {
        val blocked = AppLimits.blocked(
            settings = settings("com.a" to 3),
            bytesByPackage = mapOf("com.a" to 3_000_000L),
        )
        assertEquals(3, blocked.getValue("com.a").limitMb)
    }

    @Test
    fun `a block is not the parent's own block list`() {
        // Two different mechanisms: a cap is recomputed from the counter every check and
        // resets at midnight, a parent block lives in the document until it is lifted.
        val blocked = AppLimits.blocked(
            settings = DeviceSettings(
                perAppDataLimitsEnabled = true,
                perAppDataLimitsMb = mapOf("com.a" to 2),
                blockedApps = listOf("com.b"),
            ),
            bytesByPackage = mapOf("com.a" to 2_500_000L),
        )
        assertEquals(setOf("com.a"), blocked.keys)
    }
}
