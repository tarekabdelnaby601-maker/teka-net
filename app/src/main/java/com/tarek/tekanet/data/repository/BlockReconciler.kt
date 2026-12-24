package com.tarek.tekanet.data.repository

import com.tarek.tekanet.data.model.AlertKind
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceRole
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Drops the app rules a phone no longer has an app for.
 *
 * Every per-app rule in this app is a package name: a block or a data limit.
 * When the app is uninstalled the name stays in the settings document, and the parent's
 * screens go on showing a rule for something that is not there. The tunnel filters those
 * names now, but a rule that cannot apply should not be stored at all, so this removes it
 * and reports one alert saying which rules went and why.
 *
 * Only the parent phone runs this: the rules let only the parent write a device's
 * settings, and only the parent reads every device's list.
 */
@Singleton
class BlockReconciler @Inject constructor(
    private val inventoryRepository: AppInventoryRepository,
    private val alertRepository: AlertRepository,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
) {

    /**
     * Returns true when something was written.
     *
     * A device whose list has never arrived is skipped: without the list there is no way
     * to tell a removed app from an app the phone has simply not reported yet, and
     * guessing would delete a rule the parent still wants.
     */
    private fun today(): String = java.time.LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey()).toString()

    suspend fun reconcile(familyId: String, devices: List<DeviceDoc>): Boolean {
        if (familyId.isBlank()) return false
        var changed = false
        devices.filter { it.role == DeviceRole.CHILD }.forEach { device ->
            val inventory = runCatching {
                inventoryRepository.inventoryOnce(familyId, device.deviceId)
            }.getOrNull() ?: return@forEach
            val installed = inventory.apps.map { it.packageName }.toSet()
            // The labels the child's own inventory carried. A rule for an app that is gone
            // has no entry here, so the package name stays the fallback rather than a
            // blank.
            val labels = inventory.apps.associate { it.packageName to it.label }
            if (installed.isEmpty()) return@forEach

            val settings = device.settings
            val gone = (
                settings.blockedApps.filterNot { it in installed } +
                    settings.perAppDataLimitsMb.keys.filterNot { it in installed }
                ).distinct().sorted()
            if (gone.isEmpty()) return@forEach

            // Reported, never deleted. The installed list is the child's own report: a
            // rule dropped because the app vanished for a day is a rule the child can
            // remove by uninstalling, waiting for the next push, and reinstalling. The
            // parent gets one notice and decides, and the tunnel already ignores a rule
            // that matches nothing on the phone.
            runCatching {
                if (!preferences.claimMarker("rulesNotSeen:${device.deviceId}:${today()}")) {
                    return@forEach
                }
                alertRepository.report(
                    familyId = familyId,
                    deviceId = device.deviceId,
                    deviceName = device.displayName,
                    kind = AlertKind.BLOCK_DROPPED,
                    // Bounded here: the rules cap a detail at 600 bytes, and ten removed
                    // apps overflowed it, so the whole alert was refused and the parent
                    // never learned which rules had gone.
                    detail = gone.joinToString("، ") { labels[it] ?: it }.take(500),
                )
            }.onSuccess { changed = true }
        }
        return changed
    }
}
