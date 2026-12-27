package com.tarek.tekanet.service.vpn

import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.repository.CutReason
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The policy's matrix, exhaustively.
 *
 * The screen-off defect was a branch that was written, reachable in principle, and tested
 * by nobody: nothingInFront was dropped on the way to the policy for three rounds. Every
 * combination the policy can see is a case here, including the ones whose answer is "no
 * restriction", so a branch that silently stops being reached shows up as a failing case
 * rather than as a phone that keeps its internet all night.
 */
class VpnPolicyTest {

    private val now = 1_000_000L

    private fun environment(
        onWifi: Boolean = true,
        foregroundPackage: String? = "com.game",
        quotaExhausted: Boolean = false,
        nothingInFront: Boolean = false,
    ) = VpnEnvironment(
        onWifi = onWifi,
        foregroundPackage = foregroundPackage,
        quotaExhausted = quotaExhausted,
        nowMillis = now,
        nothingInFront = nothingInFront,
    )

    private fun settings(
        blocked: List<String> = emptyList(),
        whitelist: List<String> = emptyList(),
        foregroundOnly: Boolean = false,
        quotaAction: QuotaAction = QuotaAction.ALERT,
        cutMode: CutMode = CutMode.AUTO,
    ) = DeviceSettings(
        blockedApps = blocked,
        whitelist = whitelist,
        foregroundOnly = foregroundOnly,
        wifiQuotaEnabled = quotaAction == QuotaAction.BLOCK_ALL,
        wifiQuotaMb = if (quotaAction == QuotaAction.BLOCK_ALL) 1000 else 0,
        wifiQuotaAction = quotaAction,
        cutMode = cutMode,
    )

    // ---- nothing on: every rule off ------------------------------------------------

    @Test
    fun `no rules allows nothing and restricts nothing`() {
        val policy = VpnPolicy(settings())
        assertEquals(emptySet<String>(), policy.allowedPackages(environment()))
        assertFalse(policy.restrictionActive(environment()))
    }

    @Test
    fun `manual mode is not the policy's business`() {
        val policy = VpnPolicy(
            settings(blocked = listOf("com.blocked"), cutMode = CutMode.MANUAL),
        )
        assertEquals(emptySet<String>(), policy.allowedPackages(environment()))
        assertFalse(policy.restrictionActive(environment()))
    }

    // ---- blocks --------------------------------------------------------------------

    @Test
    fun `a blocked app is never in the allowed set`() {
        val policy = VpnPolicy(settings(blocked = listOf("com.game")))
        val allowed = policy.allowedPackages(environment(foregroundPackage = "com.game"))
        assertFalse("com.game" in allowed)
    }

    @Test
    fun `a phone-level block is subtracted like a parent one`() {
        // Foreground-only with nothing in front, so the always-allowed list is the whole
        // answer: without that, an empty allowed set is empty for reasons of its own and
        // the case proved nothing about the subtraction.
        val env = environment(foregroundPackage = null, nothingInFront = true)
        val settings = settings(whitelist = listOf("com.keep"), foregroundOnly = true)
        assertEquals(setOf("com.keep"), VpnPolicy(settings).allowedPackages(env))
        val blocked = VpnPolicy(settings, extraBlocked = setOf("com.keep"))
        assertEquals(emptySet<String>(), blocked.allowedPackages(env))
        // And the empty set really cuts: an empty allowed list only matters under a
        // restriction.
        assertTrue(blocked.restrictionActive(env))
    }

    // ---- foreground only -----------------------------------------------------------

    @Test
    fun `foreground only allows the app in front`() {
        val policy = VpnPolicy(settings(foregroundOnly = true))
        assertEquals(
            setOf("com.game"),
            policy.allowedPackages(environment(foregroundPackage = "com.game")),
        )
        assertTrue(policy.restrictionActive(environment(foregroundPackage = "com.game")))
    }

    @Test
    fun `foreground only with an unknown sample enforces nothing at all`() {
        val policy = VpnPolicy(settings(foregroundOnly = true, whitelist = listOf("com.keep")))
        val allowed = policy.allowedPackages(environment(foregroundPackage = null))
        // Failing open here means an EMPTY allowed set and no restriction, not "the
        // whitelist": a whitelist with foreground-only on would allow those apps and cut
        // everything else, which is fail-closed, and that is the cold-start defect the
        // policy's own comment describes. Empty plus not-restricted means no tunnel is
        // built and the phone works until a real sample arrives.
        assertEquals(emptySet<String>(), allowed)
        assertFalse(policy.restrictionActive(environment(foregroundPackage = null)))
    }

    @Test
    fun `nothing in front allows only the always-allowed list`() {
        val policy = VpnPolicy(settings(foregroundOnly = true, whitelist = listOf("com.keep")))
        val screenOff = environment(foregroundPackage = "com.game", nothingInFront = true)
        assertEquals(setOf("com.keep"), policy.allowedPackages(screenOff))
    }

    @Test
    fun `nothing in front is a restriction even with no whitelist`() {
        // The case that cut the whole phone on lock, then opened it on the next round: the
        // policy must call this restricted, and the allowed set must be empty rather than
        // "everything".
        val policy = VpnPolicy(settings(foregroundOnly = true))
        val screenOff = environment(foregroundPackage = "com.game", nothingInFront = true)
        assertEquals(emptySet<String>(), policy.allowedPackages(screenOff))
        assertTrue(policy.restrictionActive(screenOff))
    }

    @Test
    fun `nothing in front wins over a live foreground sample`() {
        // The controller still carries a sample from the last five-second tick when the
        // screen goes off, so both fields are set at once. The screen-off reading is the
        // one that matters.
        val policy = VpnPolicy(settings(foregroundOnly = true))
        assertTrue(
            policy.restrictionActive(
                environment(foregroundPackage = "com.game", nothingInFront = true),
            ),
        )
    }

    // ---- quota ---------------------------------------------------------------------

    @Test
    fun `a spent blocking quota leaves only the always-allowed list`() {
        val policy = VpnPolicy(
            settings(whitelist = listOf("com.keep"), quotaAction = QuotaAction.BLOCK_ALL),
        )
        val spent = environment(foregroundPackage = "com.game", quotaExhausted = true)
        assertEquals(setOf("com.keep"), policy.allowedPackages(spent))
        assertTrue(policy.restrictionActive(spent))
    }

    @Test
    fun `a spent alert-only quota changes nothing`() {
        val policy = VpnPolicy(settings(quotaAction = QuotaAction.ALERT))
        val spent = environment(quotaExhausted = true)
        assertEquals(emptySet<String>(), policy.allowedPackages(spent))
        assertFalse(policy.restrictionActive(spent))
    }

    @Test
    fun `a spent quota is decided before the foreground sample`() {
        val policy = VpnPolicy(
            settings(foregroundOnly = true, whitelist = listOf("com.keep"), quotaAction = QuotaAction.BLOCK_ALL),
        )
        val spentNoSample = environment(foregroundPackage = null, quotaExhausted = true)
        assertEquals(setOf("com.keep"), policy.allowedPackages(spentNoSample))
    }

    // ---- the combinations ----------------------------------------------------------

    @Test
    fun `the full matrix never allows a blocked app and never cuts an unrestricted phone`() {
        val blockedSets = listOf(emptyList(), listOf("com.game"))
        val whitelists = listOf(emptyList(), listOf("com.keep"))
        val foregroundOnly = listOf(false, true)
        val nothingInFront = listOf(false, true)
        val foregrounds = listOf(null, "com.game", "com.other")
        val quotas = listOf(false, true)

        for (blocked in blockedSets) {
            for (whitelist in whitelists) {
                for (only in foregroundOnly) {
                    for (screenOff in nothingInFront) {
                        for (front in foregrounds) {
                            for (spent in quotas) {
                                val policy = VpnPolicy(
                                    settings(
                                        blocked = blocked,
                                        whitelist = whitelist,
                                        foregroundOnly = only,
                                        quotaAction = QuotaAction.BLOCK_ALL,
                                    ),
                                )
                                val env = environment(
                                    foregroundPackage = front,
                                    quotaExhausted = spent,
                                    nothingInFront = screenOff,
                                )
                                val allowed = policy.allowedPackages(env)
                                assertFalse(
                                    "blocked app allowed: $blocked $whitelist $only $screenOff $front $spent",
                                    blocked.any { it in allowed },
                                )
                                assertFalse(
                                    "whitelisted-but-blocked allowed",
                                    whitelist.any { it in blocked && it in allowed },
                                )
                                if (screenOff && only) {
                                    assertTrue(
                                        "screen off with foreground-only is a restriction",
                                        policy.restrictionActive(env),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- whether a tunnel is needed at all -------------------------------------------

    /**
     * [VpnPlan.active] on its own, one case per way it can be true.
     *
     * The tests above hold the two halves of the decision - what is allowed, and whether a
     * rule is on - and the tunnel reads neither of them: it reads this one flag. A wrong
     * flag here is a tunnel that stays up over nothing, or a block that never gets built,
     * and nothing was checking it.
     */
    @Test
    fun `a whitelist alone needs no tunnel`() {
        val plan = VpnPolicy(settings(whitelist = listOf("com.keep"))).plan(environment())
        assertFalse("an allow-list is not a rule", plan.active)
        assertTrue(plan.blocked.isEmpty())
        assertFalse(plan.cutAll)
        assertFalse(plan.restricted)
    }

    @Test
    fun `a whitelist with a blocked app needs the tunnel`() {
        val plan = VpnPolicy(settings(whitelist = listOf("com.keep"), blocked = listOf("com.game")))
            .plan(environment())
        assertTrue(plan.active)
        assertEquals(setOf("com.game"), plan.blocked)
    }

    @Test
    fun `foreground-only needs the tunnel even with nothing blocked`() {
        val plan = VpnPolicy(settings(whitelist = listOf("com.keep"), foregroundOnly = true))
            .plan(environment())
        assertTrue("foreground-only restricts the phone by itself", plan.active)
        assertTrue(plan.restricted)
        assertFalse(plan.cutAll)
    }

    @Test
    fun `a spent quota needs the tunnel even with nothing blocked`() {
        val plan = VpnPolicy(settings(quotaAction = QuotaAction.BLOCK_ALL))
            .plan(environment(quotaExhausted = true))
        assertTrue(plan.active)
        assertTrue(plan.cutAll)
        assertEquals(CutReason.QUOTA, plan.reason)
    }

    @Test
    fun `a manual cut needs the tunnel`() {
        val plan = VpnPolicy(
            settings(cutMode = CutMode.MANUAL).copy(cutInternet = true),
        ).plan(environment())
        assertTrue(plan.active)
        assertTrue(plan.cutAll)
        assertEquals(CutReason.PARENT, plan.reason)
    }

    @Test
    fun `no rules and no cut need no tunnel`() {
        val plan = VpnPolicy(settings()).plan(environment())
        assertFalse(plan.active)
        assertTrue(plan.excluded.isEmpty())
        assertTrue(plan.blocked.isEmpty())
        assertEquals(CutReason.NONE, plan.reason)
    }

    @Test
    fun `a whitelist alone is not a restriction`() {
        // The child's status line counted a whitelist as protection while the tunnel had
        // nothing to enforce: the policy is the authority on that.
        val policy = VpnPolicy(settings(whitelist = listOf("com.keep")))
        assertFalse(policy.restrictionActive(environment()))
    }
}
