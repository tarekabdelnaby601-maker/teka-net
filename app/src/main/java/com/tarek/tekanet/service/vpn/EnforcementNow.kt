package com.tarek.tekanet.service.vpn

import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.domain.features.FeatureFlags

/**
 * Whether the tunnel would be up right now, from the policy's own inputs.
 *
 * Two screens need this answer - the child's home and the child's app list - and they used
 * to work it out separately: the home screen asked the policy, the app list counted the
 * installed blocked apps by hand. The two disagreed about a spent per-app cap and about a
 * blocked package that is not installed, so one screen said the filter was needed and the
 * other said nothing was.
 *
 * The foreground sample is passed as "nothing in front": this is a question about rules,
 * not about what the person is looking at, and the screen-off state is the one that does not
 * depend on a sample nobody has yet.
 */
object EnforcementNow {

    private const val BYTES_PER_MB = 1_000_000L

    fun isEnforcing(
        settings: DeviceSettings,
        rules: Set<String>,
        /** The month's bytes, or null when the month could not be read. */
        monthBytes: Long?,
        nowMillis: Long,
    ): Boolean {
        val quota = com.tarek.tekanet.domain.DailyQuota.monthLimitMb(settings).toLong() * BYTES_PER_MB
        return VpnPolicy(settings, rules)
            .plan(
                VpnEnvironment(
                    // Whether the phone is on Wi-Fi is the caller's question: off Wi-Fi the
                    // tunnel may not be built at all, and that is not a rule the policy
                    // judges. It is passed as true here and never read by the policy.
                    onWifi = true,
                    foregroundPackage = null,
                    nothingInFront = true,
                    // An unread month is not a spent one.
                    quotaExhausted = monthBytes != null &&
                        FeatureFlags.quotaOn(settings) &&
                        settings.wifiQuotaAction == QuotaAction.BLOCK_ALL &&
                        ((quota > 0L && monthBytes >= quota) ||
                            com.tarek.tekanet.domain.DailyQuota.dailyReached),
                    nowMillis = nowMillis,
                ),
            )
            .active
    }
}
