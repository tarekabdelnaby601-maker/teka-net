package com.tarek.tekanet.service.vpn

import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.data.repository.CutReason

/** Everything the policy needs to know about the phone right now. */
data class VpnEnvironment(
    val onWifi: Boolean,
    val foregroundPackage: String?,
    val quotaExhausted: Boolean,
    val nowMillis: Long,
    /**
     * The screen is off, so there is no app in front at all.
     *
     * A value of its own, not a null foreground: null means the sample failed and the
     * policy fails open, while this means there is nothing to allow and the tunnel falls
     * back to the always-allowed list.
     */
    val nothingInFront: Boolean = false,
)

/**
 * What the tunnel has to be, as one answer.
 *
 * The controller used to assemble this from four separate calls to the policy, and every
 * reader that took only part of it - the dedupe, the label, the screen-off retry - could
 * describe a different tunnel from the one that was built. [active] is the only thing that
 * decides whether a tunnel exists at all: false means there is nothing to enforce and the
 * service has to be down, which is what a block that was lifted has to end in.
 */
data class VpnPlan(
    val blocked: Set<String>,
    val excluded: Set<String>,
    val cutAll: Boolean,
    val reason: CutReason,
    /**
     * A rule that restricts the phone right now: a spent quota, or foreground-only.
     *
     * Carried so [active] can tell "these apps are allowed" from "this phone is
     * restricted": the allowed set alone is not a rule.
     */
    val restricted: Boolean = false,
) {
    /**
     * Whether a tunnel is needed at all.
     *
     * Read as "a cut, a restriction, or something actually blocked" instead of "anything in
     * [excluded] or [blocked]". The two decide the same on every input - [excluded] is only
     * ever non-empty when [restricted] is true or something is blocked, because
     * [VpnPolicy.allowedPackages] returns nothing at all otherwise - so this is a clearer
     * statement of the same rule, not a change in behaviour.
     */
    val active: Boolean get() = cutAll || restricted || blocked.isNotEmpty()
}

/**
 * Pure decision logic for saving mode: may this package use the network right now?
 *
 * Kept free of Android types so it can be reasoned about (and later unit-tested) without
 * a device. The VPN service only ever asks this class.
 *
 * Nothing here is about time: the rules are the always-allowed list, the apps the parent
 * cut, foreground-only, and the Wi-Fi quota. There is no clock in this class at all.
 */
class VpnPolicy(
    private val settings: DeviceSettings,
    /** Apps blocked from the device itself, on top of whatever the parent set. */
    private val extraBlocked: Set<String> = emptySet(),
) {

    /**
     * The whole decision, in one place.
     *
     * Same inputs as the two functions below, same answers, but returned together so the
     * tunnel, the dedupe and the tests cannot read different halves of it. In particular
     * [VpnPlan.active] is false only when nothing is cut, restricted or blocked: that is
     * the state a lifted block has to reach, and the one the stop path is built on.
     */
    fun plan(environment: VpnEnvironment): VpnPlan {
        // The feature switch covers the parent's list; child stops and data limits stay.
        val parentBlocks = if (com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.BLOCKING)) {
            settings.blockedApps.toSet()
        } else {
            emptySet()
        }
        val blocked = parentBlocks + extraBlocked
        val manualCut = settings.cutMode == CutMode.MANUAL && settings.cutInternet
        val allowed = allowedPackages(environment)
        val restricted = restrictionActive(environment)
        // A device-wide cut only when the policy leaves nothing allowed: a spent quota with
        // always-allowed apps on the list leaves those apps online.
        val cutAll = manualCut || (restricted && allowed.isEmpty())
        val excluded = if (cutAll || allowed.isEmpty()) emptySet() else allowed
        val reason = when {
            manualCut -> CutReason.PARENT
            environment.quotaExhausted -> CutReason.QUOTA
            restricted && allowed.isEmpty() -> CutReason.RULES
            else -> CutReason.NONE
        }
        return VpnPlan(
            blocked = blocked,
            excluded = excluded,
            cutAll = cutAll,
            reason = reason,
            restricted = restricted,
        )
    }

    fun allowedPackages(environment: VpnEnvironment): Set<String> {
        // Manual mode: no rule here cuts anything. A device-wide cut is not "these apps
        // bypass", so the controller and the tunnel handle it themselves.
        if (settings.cutMode == CutMode.MANUAL) return emptySet()

        // Each area answers to its own switch. Off means off here, not only on the screen:
        // a switch that changed nothing in the tunnel would be the same lie as a screen
        // claiming a cut the tunnel is not applying.
        val blockingOn = com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.BLOCKING)
        val whitelistOn = com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.WHITELIST)
        val foregroundOn = com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.FOREGROUND_ONLY)
        val quotaOn = com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)
        val blockedAll = if (blockingOn) settings.blockedApps.toSet() + extraBlocked else emptySet()
        // The always-allowed list, minus anything the parent cut or this phone blocked.
        val whitelisted = if (whitelistOn) settings.whitelist.toSet() - blockedAll else emptySet()
        // A spent BLOCK_ALL quota leaves the always-allowed apps and nothing else.
        val quotaBlocking = quotaOn && environment.quotaExhausted &&
            settings.wifiQuotaAction == QuotaAction.BLOCK_ALL

        val allowed = mutableSetOf<String>()
        allowed += whitelisted

        if (settings.foregroundOnly && foregroundOn) {
            // Unknown is not "nothing allowed". On every cold start, and permanently if
            // usage access was revoked, the foreground package is null for the first
            // seconds; the old code returned the whitelist and the controller built a
            // blocking tunnel from it, so the phone had no internet outside the whitelist
            // with a blank label and no alert. The class comment always said this fails
            // open, and now it does.
            // A spent quota is decided before the foreground sample is looked at. Below the
            // null-front return, an unknown foreground handed back an empty set, cutAll
            // came out true, and a child whose month was spent lost the always-allowed apps
            // whenever the screen was off.
            if (quotaBlocking) return whitelisted
            // Nothing in front: the always-allowed list, and nothing else. Without this the
            // app that was in front when the screen went off kept its internet for the whole
            // screen-off period.
            if (environment.nothingInFront) return whitelisted
            val front = environment.foregroundPackage ?: return emptySet()
            allowed += front
            // Subtract the blocked apps again, after the foreground app was added. The
            // order was the bug: a blocked app in front became the whole allowed set, the
            // tunnel found nothing to apply, and the whitelist fallback cut the phone
            // while the reason on screen said nothing was wrong.
            allowed -= blockedAll
            return allowed
        }
        if (quotaBlocking) return whitelisted
        // Nothing is restricted: an empty set means "no VPN needed".
        return emptySet()
    }

    /**
     * True when some rule is on right now, whether or not anything is allowed through it.
     *
     * This is separate from [allowedPackages] on purpose. An empty allowed set used to
     * mean two different things: "nothing is restricted" and "everything is restricted
     * with nothing allowed". Reading the first as the second made a quota cut with no
     * always-allowed apps do nothing at all.
     */
    fun restrictionActive(environment: VpnEnvironment): Boolean {
        if (settings.cutMode == CutMode.MANUAL) return false
        // A spent quota is a device-wide decision and does not depend on the foreground
        // sample at all.
        val quotaOn = com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)
        val foregroundOn = com.tarek.tekanet.domain.features.FeatureFlags
            .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.FOREGROUND_ONLY)
        if (quotaOn && environment.quotaExhausted &&
            settings.wifiQuotaAction != QuotaAction.ALERT
        ) {
            return true
        }
        // Nothing in front is the screen-off state, and foreground-only restricts it to the
        // always-allowed list. Left out, the controller stopped the tunnel for the night and
        // the screen-off state opened everything instead of cutting.
        if (settings.foregroundOnly && foregroundOn && environment.nothingInFront) return true
        // Foreground-only with an unreadable foreground package is not a restriction: it
        // fails open rather than cutting a phone because one lookup came back empty.
        // ...and not while nothing is in front: the controller still carries a recent
        // sample on the screen-off path, so without this the screen-off state counted as
        // "the app in front is allowed" and the whole phone was cut the moment it locked.
        if (settings.foregroundOnly && foregroundOn && environment.foregroundPackage != null &&
            !environment.nothingInFront
        ) {
            return true
        }
        return false
    }

    companion object {

        /**
         * Whether anything may be enforced on this connection at all.
         *
         * Wi-Fi only is the family's own rule, and it is the tunnel's first decision rather
         * than the policy's: this is the one place that answers it, so the controller and
         * the tests cannot disagree about what "off Wi-Fi" means. It was a bare
         * `environment.onWifi` in two places, and a test case that read as if the policy
         * decided it.
         */
        fun mayEnforce(environment: VpnEnvironment): Boolean = environment.onWifi
    }
}
