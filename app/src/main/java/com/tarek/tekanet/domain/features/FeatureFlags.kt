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
     * The switches that actually exist on the per-feature screen.
     *
     * ALERTS and FORCED_UPDATE are not read by any code yet, so they have no row and are not
     * counted anywhere: a "9 من 10" with a switch that cannot be found is worse than a 9.
     */
    /**
     * Whether the quota is really in force: its own switch and the stored setting.
     *
     * The execution paths all honour the switch, and the screens read `wifiQuotaEnabled`
     * alone, so a family that switched the quota off still saw «فاضل X» and a ring that
     * turned red at 90 with nothing behind it.
     */
    fun quotaOn(settings: DeviceSettings): Boolean =
        settings.wifiQuotaEnabled && (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0) && isOn(settings, FeatureId.QUOTA)

    val switchable: List<FeatureId> =
        FeatureId.entries - setOf(FeatureId.ALERTS, FeatureId.FORCED_UPDATE)

}
