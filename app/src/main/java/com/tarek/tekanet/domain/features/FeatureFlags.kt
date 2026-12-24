package com.tarek.tekanet.domain.features

import com.tarek.tekanet.data.model.DeviceSettings

/**
 * The feature areas a phone can switch off one at a time.
 *
 * The point is control when something misbehaves: a feature that goes wrong can be turned
 * off while the rest of the app keeps working. Every enforcement path reads [isOn] and
 * nothing else, so a switch that is off is off in the tunnel, in the check and on the
 * screens at the same time.
 */
enum class FeatureId(val wire: String) {
    MONITORING("monitoring"),
    BLOCKING("blocking"),
    APP_CAP("appCap"),
    QUOTA("quota"),
    FOREGROUND_ONLY("foregroundOnly"),
    WHITELIST("whitelist"),
    ALERTS("alerts"),
    USAGE_SYNC("usageSync"),
    FORCED_UPDATE("forcedUpdate"),
    WIDGET("widget"),
    ;

    companion object {
        fun fromWire(value: String?): FeatureId? = entries.firstOrNull { it.wire == value }
    }
}

object FeatureFlags {

    /**
     * Whether [id] is on for this phone.
     *
     * Monitoring and usage sync answer from their own existing fields rather than from the
     * list, so there is exactly one place that says whether each of them is on. The other
     * eight answer from the list of switched-off areas, and an absent list means all on.
     */
    fun isOn(settings: DeviceSettings, id: FeatureId): Boolean = when (id) {
        FeatureId.MONITORING -> settings.monitoringEnabled
        FeatureId.USAGE_SYNC -> settings.syncEnabled
        else -> id.wire !in settings.disabledFeatures
    }

    /** The same settings with [id] switched to [on], leaving every other flag as it was. */
    fun withSwitch(settings: DeviceSettings, id: FeatureId, on: Boolean): DeviceSettings = when (id) {
        FeatureId.MONITORING -> settings.copy(monitoringEnabled = on)
        FeatureId.USAGE_SYNC -> settings.copy(syncEnabled = on)
        else -> settings.copy(
            disabledFeatures = if (on) {
                settings.disabledFeatures - id.wire
            } else {
                (settings.disabledFeatures + id.wire).distinct()
            },
        )
    }

    /**
     * True when nothing at all is enforced, so a phone has no reason to keep the service up.
     *
     * Used by the scheduler and by the monitoring check so a phone with every area switched
     * off does not run a foreground service for nothing and does not claim protection.
     */
    fun nothingEnforced(settings: DeviceSettings): Boolean =
        !isOn(settings, FeatureId.MONITORING) &&
            !isOn(settings, FeatureId.BLOCKING) &&
            !isOn(settings, FeatureId.APP_CAP) &&
            !isOn(settings, FeatureId.QUOTA) &&
            !isOn(settings, FeatureId.FOREGROUND_ONLY) &&
            !isOn(settings, FeatureId.WHITELIST) &&
            settings.cutMode != com.tarek.tekanet.data.model.CutMode.MANUAL
}
