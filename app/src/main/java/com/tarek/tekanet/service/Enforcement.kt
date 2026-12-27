package com.tarek.tekanet.service

import com.tarek.tekanet.domain.watchesBackground
import com.tarek.tekanet.domain.enforcedBlocks
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction

/**
 * Whether anything on this phone still has to be enforced.
 *
 * One answer for the two places that ask it: the service deciding whether to stop itself,
 * and the fifteen-minute worker deciding whether starting it is worth it. They disagreed,
 * and each disagreement was a real hole - the worker omitted the local block sets, so a
 * killed service was never restarted and the child's own blocks stopped being enforced
 * until the app was opened.
 */
object Enforcement {

    /** How recent a check has to be before the loop counts as alive. */
    const val CHECK_ALIVE_MILLIS = 45 * 60 * 1000L

    /**
     * Whether monitoring is really running: the setting is on AND a check completed
     * recently. The setting alone told the parent المتابعة granted while nothing enforced.
     */
    fun isCheckAlive(settings: DeviceSettings, lastCheckAtMillis: Long): Boolean =
        settings.monitoringEnabled &&
            lastCheckAtMillis > 0L &&
            com.tarek.tekanet.core.TrustedClock.now() - lastCheckAtMillis < CHECK_ALIVE_MILLIS

    fun isAnythingEnforced(
        settings: DeviceSettings,
        childBlocks: Set<String>,
        limitBlocks: Set<String>,
    ): Boolean {
        if (settings.monitoringEnabled) return true
        if (settings.watchesBackground()) return true
        // A manual cut is an instruction that never expires on its own.
        if (settings.cutMode == CutMode.MANUAL && settings.cutInternet) return true
        // Foreground-only is enforcement that lives in the service: stopping on it put a
        // child the parent believes is watched back online. The switch decides, like it does
        // for blocking below.
        if (settings.foregroundOnly &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.FOREGROUND_ONLY)
        ) {
            return true
        }
        // A quota only counts when it can really cut, and only while its area is on.
        if (settings.wifiQuotaEnabled && (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0) &&
            settings.wifiQuotaAction == QuotaAction.BLOCK_ALL &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)
        ) {
            return true
        }
        // The feature switch decides, not the stored list: with blocking switched off the
        // document still holds the names, and the service was kept alive for a list that
        // could never block anything.
        return settings.enforcedBlocks().isNotEmpty() ||
            childBlocks.isNotEmpty() ||
            limitBlocks.isNotEmpty()
    }
}
