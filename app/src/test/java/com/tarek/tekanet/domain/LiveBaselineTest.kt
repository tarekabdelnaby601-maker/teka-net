package com.tarek.tekanet.domain

import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.domain.selfcheck.LiveBaseline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The settings a live run writes down, and what a killed run puts back.
 *
 * The run records a baseline before it changes anything, because a finally never runs when
 * Android kills the app. A restore is only as good as what that string carries.
 */
class LiveBaselineTest {

    private val before = DeviceSettings(
        monitoringEnabled = true,
        syncEnabled = true,
        blockedApps = listOf("com.parent.blocked"),
        perAppDataLimitsEnabled = false,
        perAppDataLimitsMb = mapOf("com.a" to 200),
        whitelist = listOf("com.keep"),
    )

    @Test
    fun `the document comes back as it was written down`() {
        val restored = LiveBaseline.decode(LiveBaseline.of(before, null).encode())
        assertEquals(before.blockedApps, restored?.blockedApps)
        assertEquals(before.perAppDataLimitsMb, restored?.perAppDataLimitsMb)
        assertEquals(before.perAppDataLimitsEnabled, restored?.perAppDataLimitsEnabled)
        assertEquals(true, restored?.monitoringEnabled)
        assertEquals(true, restored?.syncEnabled)
    }

    @Test
    fun `a run that turned monitoring and sync off puts them back on`() {
        val changed = before.copy(monitoringEnabled = false, syncEnabled = false)
        val restored = LiveBaseline.decode(LiveBaseline.of(before, null).encode())
            ?.applyTo(changed)
        assertEquals(true, restored?.monitoringEnabled)
        assertEquals(true, restored?.syncEnabled)
    }

    @Test
    fun `the cap map and its switch come back whole, not one package removed`() {
        val changed = before.copy(
            perAppDataLimitsEnabled = true,
            perAppDataLimitsMb = before.perAppDataLimitsMb + ("com.tested" to 1),
        )
        val restored = LiveBaseline.decode(LiveBaseline.of(before, null).encode())
            ?.applyTo(changed)
        assertEquals(mapOf("com.a" to 200), restored?.perAppDataLimitsMb)
        assertEquals(false, restored?.perAppDataLimitsEnabled)
    }

    @Test
    fun `a field the run never touched is left alone`() {
        val changed = before.copy(whitelist = listOf("com.keep", "com.also"))
        val restored = LiveBaseline.decode(LiveBaseline.of(before, null).encode())
            ?.applyTo(changed)
        assertEquals(listOf("com.keep", "com.also"), restored?.whitelist)
    }

    @Test
    fun `a child's own list is recorded, and the document's list is not it`() {
        // The run writes this phone's own list on a child. Recording the document's list as
        // the thing to restore erased every app the child had cut himself and turned the
        // parent's blocks into local ones.
        val marker = LiveBaseline.of(before, setOf("com.child.cut")).encode()
        val restored = LiveBaseline.decode(marker)
        assertEquals(setOf("com.child.cut"), restored?.childBlocks)
        assertEquals(listOf("com.parent.blocked"), restored?.blockedApps)
    }

    @Test
    fun `an empty child list is a list, not a missing one`() {
        val marker = LiveBaseline.of(before, emptySet()).encode()
        val restored = LiveBaseline.decode(marker)
        assertEquals(emptySet<String>(), restored?.childBlocks)
    }

    @Test
    fun `a marker from before the child's list existed still decodes, without one`() {
        val old = "blocked=com.a;mon=1;sync=1;capOn=0;caps="
        val restored = LiveBaseline.decode(old)
        assertEquals(listOf("com.a"), restored?.blockedApps)
        // Null is "nothing says what the list was": the restore leaves it alone rather
        // than writing the document's list over it.
        assertNull(restored?.childBlocks)
    }

    @Test
    fun `a string that is not a baseline is refused`() {
        assertNull(LiveBaseline.decode(""))
        assertNull(LiveBaseline.decode("garbage"))
        assertNull(LiveBaseline.decode("blocked=com.a"))
        assertTrue(LiveBaseline.decode("blocked=com.a;mon=1;sync=1;capOn=0") != null)
    }
}
