package com.tarek.tekanet.service.vpn

import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.data.repository.CutReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A manual stop really stops.
 *
 * The child blocks one of his own apps, then lifts it again from inside the app, and the
 * app stayed cut: the tunnel kept dropping its packets after the list was empty. The stop
 * path is only as good as the decision behind it, so the decision is tested here for every
 * input the app can re-derive from afterwards - a check tick, a boot rebuild, a foreground
 * sample, a screen-off sample, a package change and a settings snapshot. None of them may
 * find anything to enforce once the list is empty, because every one of them is a path that
 * could put the tunnel back up.
 *
 * The second half pins the other rule that keeps an app shut: a block set by the main
 * device survives the child lifting his own, so the child's screen has to say which block
 * it is instead of refusing the tap silently.
 */
class VpnStopTest {

    private val game = "com.example.game"

    private fun settings(
        blocked: List<String> = emptyList(),
        whitelist: List<String> = emptyList(),
        foregroundOnly: Boolean = false,
        quotaAction: QuotaAction = QuotaAction.ALERT,
        quotaMb: Int = 0,
        cutMode: CutMode = CutMode.AUTO,
        cutInternet: Boolean = false,
    ) = DeviceSettings(
        blockedApps = blocked,
        whitelist = whitelist,
        foregroundOnly = foregroundOnly,
        wifiQuotaEnabled = quotaMb > 0,
        wifiQuotaMb = quotaMb,
        wifiQuotaAction = quotaAction,
        cutMode = cutMode,
        cutInternet = cutInternet,
    )

    private fun environment(
        onWifi: Boolean = true,
        foregroundPackage: String? = game,
        quotaExhausted: Boolean = false,
        nothingInFront: Boolean = false,
    ) = VpnEnvironment(
        onWifi = onWifi,
        foregroundPackage = foregroundPackage,
        quotaExhausted = quotaExhausted,
        nowMillis = 1_000_000L,
        nothingInFront = nothingInFront,
    )

    // ---- the block, then the stop ----------------------------------------------------

    @Test
    fun `the child's own block puts the tunnel up around that app`() {
        val plan = VpnPolicy(settings(), setOf(game)).plan(environment())
        assertTrue(plan.active)
        assertEquals(setOf(game), plan.blocked)
        assertFalse(plan.cutAll)
    }

    @Test
    fun `lifting it leaves nothing to enforce, so the tunnel has to be down`() {
        val plan = VpnPolicy(settings(), emptySet()).plan(environment())
        assertFalse(plan.active)
        assertTrue(plan.blocked.isEmpty())
        assertTrue(plan.excluded.isEmpty())
        assertFalse(plan.cutAll)
        assertEquals(CutReason.NONE, plan.reason)
    }

    /**
     * Every way the app can ask again, after the stop.
     *
     * Each of these is a real trigger in the app: the fifteen-minute check, the boot and
     * always-on rebuild, the five-second foreground loop, the screen-off sample, the
     * package-change receiver and a settings snapshot. The answer has to be "nothing to
     * enforce" for all of them, or one of them puts the tunnel back up over a lifted block.
     */
    @Test
    fun `no restart path rebuilds a tunnel over a lifted block`() {
        val cases = mapOf(
            "check tick" to environment(),
            "boot rebuild, no sample yet" to environment(foregroundPackage = null),
            "foreground sample" to environment(foregroundPackage = "com.example.other"),
            "screen off" to environment(foregroundPackage = null, nothingInFront = true),
            "package change" to environment(foregroundPackage = null),
        )
        cases.forEach { (name, environment) ->
            val plan = VpnPolicy(settings(), emptySet()).plan(environment)
            assertFalse("$name must not enforce anything", plan.active)
        }
    }

    @Test
    fun `off wi-fi nothing may be enforced at all`() {
        // The policy has no Wi-Fi rule and never had: the tunnel's own first decision is
        // what answers this, so it lives in one place and the test can hold it. The case
        // that used to sit in the table above passed because there was nothing to enforce
        // anyway, which proved nothing about Wi-Fi.
        assertTrue(VpnPolicy.mayEnforce(environment(onWifi = true)))
        assertFalse(VpnPolicy.mayEnforce(environment(onWifi = false)))
    }

    @Test
    fun `a settings snapshot with no rules does not enforce anything either`() {
        val plan = VpnPolicy(settings(foregroundOnly = false), emptySet()).plan(environment())
        assertFalse(plan.active)
    }

    // ---- what still holds an app shut after the child lifts his own -------------------

    @Test
    fun `a block set by the main device survives the child lifting his own`() {
        val plan = VpnPolicy(settings(blocked = listOf(game)), emptySet()).plan(environment())
        assertTrue(plan.active)
        assertEquals(setOf(game), plan.blocked)
    }

    @Test
    fun `a spent quota still cuts after the child lifts his own block`() {
        val plan = VpnPolicy(
            settings(quotaAction = QuotaAction.BLOCK_ALL, quotaMb = 1000),
            emptySet(),
        ).plan(environment(quotaExhausted = true))
        assertTrue(plan.active)
        assertTrue(plan.cutAll)
        assertEquals(CutReason.QUOTA, plan.reason)
    }

    @Test
    fun `a parent cut still cuts after the child lifts his own block`() {
        val plan = VpnPolicy(
            settings(cutMode = CutMode.MANUAL, cutInternet = true),
            emptySet(),
        ).plan(environment())
        assertTrue(plan.active)
        assertTrue(plan.cutAll)
        assertEquals(CutReason.PARENT, plan.reason)
    }

    @Test
    fun `foreground-only still holds the phone after the child lifts his own block`() {
        val plan = VpnPolicy(
            settings(whitelist = listOf("com.example.bank"), foregroundOnly = true),
            emptySet(),
        ).plan(environment())
        assertTrue(plan.active)
        // The app in front and the always-allowed list, and nothing else.
        assertEquals(setOf("com.example.bank", game), plan.excluded)
    }

    // ---- the feature switches reach the tunnel ---------------------------------------

    @Test
    fun `switching blocking off lifts the parent's blocks from the tunnel`() {
        val off = settings(blocked = listOf(game)).copy(disabledFeatures = listOf("blocking"))
        val plan = VpnPolicy(off, emptySet()).plan(environment())
        assertFalse("BLOCKING off must leave nothing to enforce", plan.active)
        assertTrue(plan.blocked.isEmpty())
    }

    @Test
    fun `switching blocking off keeps the child's own stop in force`() {
        // The child stopped an app himself: that is his own decision, not the parent's list,
        // and it survives the area being switched off.
        val off = settings().copy(disabledFeatures = listOf("blocking"))
        val plan = VpnPolicy(off, setOf(game)).plan(environment())
        assertTrue(plan.active)
        assertEquals(setOf(game), plan.blocked)
    }

    @Test
    fun `switching the daily cap off stops the cap from blocking anything`() {
        val capped = settings().copy(
            perAppDataLimitsEnabled = true,
            perAppDataLimitsMb = mapOf(game to 1),
            disabledFeatures = listOf("appCap"),
        )
        val blocks = com.tarek.tekanet.domain.AppLimits.blocked(capped, mapOf(game to 5_000_000L))
        assertTrue("APP_CAP off must compute no blocks", blocks.isEmpty())
    }

    // ---- the plan is the same answer the two halves gave -----------------------------

    @Test
    fun `the plan agrees with the policy's own halves`() {
        val policy = VpnPolicy(
            settings(whitelist = listOf("com.example.bank"), foregroundOnly = true),
            setOf(game),
        )
        val environment = environment()
        val plan = policy.plan(environment)
        val allowed = policy.allowedPackages(environment)
        assertEquals(allowed - plan.blocked, plan.excluded)
        assertEquals(policy.restrictionActive(environment) && allowed.isEmpty(), plan.cutAll)
    }
}
