package com.tarek.tekanet.data.repository

import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.AppInfo
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.usage.AppCatalog
import com.tarek.tekanet.data.usage.AppIconRenderer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What a child phone tells its parent about the apps on it.
 *
 * Two things, both cheap and both once:
 *  - the installed list, rewritten only when it actually changes;
 *  - the icon of the apps that are actually used, a few at a time, each sent once.
 *
 * The parent cannot read any of this from another phone, so without it the app list on
 * the parent side would be package names with no faces.
 */
@Singleton
class AppInventoryPublisher @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val catalog: AppCatalog,
    private val iconRenderer: AppIconRenderer,
    private val repository: AppInventoryRepository,
    private val preferences: AppPreferences,
) {

    /**
     * Called from the 15-minute sync, after usage is collected.
     *
     * [today] is this phone's own usage, so the icons that go out are the ones the parent
     * will actually see in the list, not a random 20 from a phone with 300 apps.
     */
    suspend fun publishIfDue(today: UsageDay?) {
        val session = sessionRepository.current()
        val familyId = session.familyId ?: return
        // The preview is not the role: publishing from a parent phone put its own app list
        // on its own device record.
        if (familyId.isBlank() || !sessionRepository.isReallyChild()) return

        // The installed list is a PackageManager query over every app on the phone, and it
        // ran on every fifteen-minute sync for a list that changes a few times a month. It
        // runs when an app was installed or removed (the receiver marks it), and once a day
        // so a missed broadcast cannot leave the parent's list stale for ever.
        val dirty = preferences.marker(DIRTY) == "1"
        val publishedToday = preferences.marker(DAY) == today?.date.orEmpty()
        if (dirty || !publishedToday) {
            val apps = runCatching { catalog.installedApps() }.getOrDefault(emptyList())
                .filter { it.packageName != BuildConfig.APPLICATION_ID }
            if (apps.isEmpty()) return

            publishInventoryIfChanged(familyId, session.deviceId, apps)
            preferences.setMarker(DIRTY, "0")
            preferences.setMarker(DAY, today?.date.orEmpty())
        }
        // Every sync, not only the day's first: just after midnight nothing has been used
        // yet, so almost no icon was ever sent.
        publishIcons(familyId, session.deviceId, today)
    }

    private suspend fun publishInventoryIfChanged(
        familyId: String,
        deviceId: String,
        installed: List<com.tarek.tekanet.data.usage.InstalledApp>,
    ) {
        // The package set, not its size: install one app and uninstall another and the
        // count never moved, so the parent's list stayed stale for good.
        val signature = installed.map { it.packageName }.sorted().joinToString(",")
            .let { "$it@${BuildConfig.VERSION_NAME}" }
        if (preferences.marker(MARKER_INVENTORY) == signature) return
        val apps = installed
        if (apps.isEmpty()) return
        val info = apps.map {
            AppInfo(
                packageName = it.packageName,
                label = it.label,
                category = it.category,
                system = it.system,
            )
        }
        repository.publishInventory(familyId, deviceId, info)
        preferences.setMarker(MARKER_INVENTORY, signature)
    }

    private suspend fun publishIcons(familyId: String, deviceId: String, today: UsageDay?) {
        val used = today?.apps.orEmpty()
            .filter { it.totalBytes >= MIN_BYTES || it.foregroundMillis >= MIN_FOREGROUND_MILLIS }
            .sortedByDescending { it.totalBytes + it.foregroundMillis }
            .map { it.packageName }
        if (used.isEmpty()) return

        val sent = uploaded(deviceId)
        val pending = used.filterNot { it in sent }.take(MAX_PER_SYNC)
        if (pending.isEmpty()) return

        val newlySent = mutableListOf<String>()
        pending.forEach { packageName ->
            val png = iconRenderer.pngBase64(packageName)
            if (png == null) {
                // No icon worth sending (or too big to shrink). Mark it so the same app is
                // not re-rendered on every sync; the parent draws a letter tile instead.
                newlySent += packageName
                return@forEach
            }
            // True also when the rules refused it: a refusal is final for that package, and
            // treating it as a failure re-sent the same refused write every fifteen minutes.
            val ok = runCatching {
                repository.publishIcon(familyId, deviceId, packageName, png)
            }.getOrDefault(false)
            if (ok) newlySent += packageName
        }
        if (newlySent.isNotEmpty()) markUploaded(deviceId, sent + newlySent)
    }

    private suspend fun uploaded(deviceId: String): Set<String> =
        preferences.marker("$MARKER_ICONS$deviceId")
            ?.split(',')
            ?.filter { it.isNotBlank() }
            ?.toSet()
            .orEmpty()

    private suspend fun markUploaded(deviceId: String, packages: Set<String>) {
        preferences.setMarker("$MARKER_ICONS$deviceId", packages.joinToString(","))
    }

    private companion object {
        const val MARKER_INVENTORY = "inventorySig"
        /** Set by PackageChangeReceiver when an app was installed or removed. */
        const val DIRTY = com.tarek.tekanet.sync.PackageChangeReceiver.MARKER_INVENTORY_DIRTY
        /** The day the installed list was last published, so it is refreshed daily anyway. */
        const val DAY = "inventoryDay"
        const val MARKER_ICONS = "iconsSent:"
        /** Only apps that really moved data or were really open get a face. */
        const val MIN_BYTES = 1_000_000L
        const val MIN_FOREGROUND_MILLIS = 3 * 60 * 1000L
        /** Small batches: the free tier counts every write, and a few syncs finish the job. */
        const val MAX_PER_SYNC = 8
    }
}
