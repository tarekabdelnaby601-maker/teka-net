package com.tarek.tekanet.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * When the filter starts without being asked.
 *
 * The rule was written in the home screen only, and the apps screen offered a button over a
 * phone with nothing to enforce. These are the four states it can be in.
 */
class FilterRuleTest {

    @Test
    fun `a blocked app on wi-fi starts the filter`() {
        assertTrue(FilterRule.shouldStart(vpnActive = false, hasBlocks = true, onWifi = true))
    }

    @Test
    fun `nothing blocked starts nothing`() {
        assertFalse(FilterRule.shouldStart(vpnActive = false, hasBlocks = false, onWifi = true))
    }

    @Test
    fun `off wi-fi nothing is started`() {
        assertFalse(FilterRule.shouldStart(vpnActive = false, hasBlocks = true, onWifi = false))
    }

    @Test
    fun `a running tunnel is left alone`() {
        assertFalse(FilterRule.shouldStart(vpnActive = true, hasBlocks = true, onWifi = true))
    }
}
