package com.tarek.tekanet.data

import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.SettingsWrite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What one settings save writes.
 *
 * The screen holds a copy from the moment it opened. Writing every key that differs from
 * that copy let a page opened minutes ago put its stale value back over a key another
 * screen had just changed.
 */
class SettingsWriteTest {

    private val document = DeviceSettings(
        monitoringEnabled = true,
        wifiQuotaEnabled = true,
        wifiQuotaMb = 5000,
        blockedApps = listOf("com.parent.blocked"),
        whitelist = listOf("com.keep"),
    )

    @Test
    fun `only the touched keys are written`() {
        // This screen flipped one switch; the other phone changed the quota meanwhile.
        val screen = document.copy(monitoringEnabled = false)
        val written = SettingsWrite.fieldsToWrite(screen, document, setOf("monitoringEnabled"))
        assertEquals(setOf("monitoringEnabled"), written.keys)
        assertEquals(false, written["monitoringEnabled"])
    }

    @Test
    fun `a stale copy of an untouched key is not written`() {
        val screen = document.copy(monitoringEnabled = false, wifiQuotaMb = 999)
        val written = SettingsWrite.fieldsToWrite(screen, document, setOf("monitoringEnabled"))
        assertFalse("wifiQuotaMb" in written)
    }

    @Test
    fun `an unreadable document writes every key the caller holds`() {
        val screen = document.copy(monitoringEnabled = false)
        val written = SettingsWrite.fieldsToWrite(screen, null, null)
        assertTrue("monitoringEnabled" in written)
        assertEquals(false, written["monitoringEnabled"])
    }

    @Test
    fun `an unreadable document still honours the touched keys`() {
        // Nothing is known to be unchanged, but the screen still knows what it moved: only
        // those keys go, not its whole stale copy.
        val screen = document.copy(monitoringEnabled = false, wifiQuotaMb = 999)
        val written = SettingsWrite.fieldsToWrite(screen, null, setOf("monitoringEnabled"))
        assertEquals(setOf("monitoringEnabled"), written.keys)
        assertEquals(false, written["monitoringEnabled"])
    }

    @Test
    fun `no touched keys means nothing is written`() {
        val screen = document.copy(monitoringEnabled = false)
        assertTrue(SettingsWrite.fieldsToWrite(screen, document, emptySet()).isEmpty())
    }

    @Test
    fun `a whole-document write diffs against the document it read`() {
        val screen = document.copy(wifiQuotaMb = 7000)
        val written = SettingsWrite.fieldsToWrite(screen, document, null)
        assertEquals(setOf("wifiQuotaMb"), written.keys)
        assertEquals(7000, written["wifiQuotaMb"])
    }
}
