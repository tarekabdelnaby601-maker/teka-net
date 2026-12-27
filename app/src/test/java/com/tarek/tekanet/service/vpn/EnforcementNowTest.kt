package com.tarek.tekanet.service.vpn

import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether the screens should say the filter is needed.
 *
 * The defect this pins: both child screens were handed every app with a per-app limit set,
 * spent or not, and the policy turned each one into a block. A phone with one limit set and
 * nothing spent told the person "the filter is not running and a block is not enforced",
 * over a tunnel that had nothing to enforce.
 */
class EnforcementNowTest {

    private val now = 1_000_000L

    private fun settings(
        blocked: List<String> = emptyList(),
        limits: Map<String, Int> = emptyMap(),
        quotaAction: QuotaAction = QuotaAction.ALERT,
        quotaMb: Int = 0,
    ) = DeviceSettings(
        blockedApps = blocked,
        perAppDataLimitsMb = limits,
        wifiQuotaEnabled = quotaAction == QuotaAction.BLOCK_ALL,
        wifiQuotaMb = quotaMb,
        wifiQuotaAction = quotaAction,
    )

    @Test
    fun `a limit that has not run out is not a block`() {
        // The app has a limit set, and the limit is not spent: nothing is held shut.
        val enforcing = EnforcementNow.isEnforcing(
            settings = settings(limits = mapOf("com.game" to 500)),
            rules = emptySet(),
            monthBytes = 10_000L,
            nowMillis = now,
        )
        assertFalse(enforcing)
    }

    @Test
    fun `a spent cap the phone recorded is a block`() {
        val enforcing = EnforcementNow.isEnforcing(
            settings = settings(limits = mapOf("com.game" to 500)),
            rules = setOf("com.game"),
            monthBytes = 10_000L,
            nowMillis = now,
        )
        assertTrue(enforcing)
    }

    @Test
    fun `a blocked app is a block`() {
        val enforcing = EnforcementNow.isEnforcing(
            settings = settings(blocked = listOf("com.game")),
            rules = setOf("com.game"),
            monthBytes = 0L,
            nowMillis = now,
        )
        assertTrue(enforcing)
    }

    @Test
    fun `a spent month cuts`() {
        val enforcing = EnforcementNow.isEnforcing(
            settings = settings(quotaAction = QuotaAction.BLOCK_ALL, quotaMb = 1000),
            rules = emptySet(),
            // 1000 MB is a billion bytes: two megabytes is not a spent month.
            monthBytes = 2_000_000_000L,
            nowMillis = now,
        )
        assertTrue(enforcing)
    }

    @Test
    fun `an unread month is not a spent month`() {
        val enforcing = EnforcementNow.isEnforcing(
            settings = settings(quotaAction = QuotaAction.BLOCK_ALL, quotaMb = 1000),
            rules = emptySet(),
            monthBytes = null,
            nowMillis = now,
        )
        assertFalse(enforcing)
    }

    @Test
    fun `nothing set enforces nothing`() {
        assertFalse(
            EnforcementNow.isEnforcing(
                settings = settings(),
                rules = emptySet(),
                monthBytes = 0L,
                nowMillis = now,
            ),
        )
    }
}
