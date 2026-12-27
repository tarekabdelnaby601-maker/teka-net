package com.tarek.tekanet.ui.selfcheck

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.tarek.tekanet.BuildConfig
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.LocalSession
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.remote.UpdateRepository
import com.tarek.tekanet.data.repository.PinRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.data.repository.VpnState
import com.tarek.tekanet.data.usage.AppCatalog
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.AppLimits
import com.tarek.tekanet.domain.enforcedBlocks
import com.tarek.tekanet.domain.features.FeatureFlags
import com.tarek.tekanet.domain.features.FeatureId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first

data class FeatureResult(val ok: Boolean, val detail: String, val skipped: Boolean = false)

/**
 * One check per feature. They only read: nothing here changes a setting or cuts anything,
 * so they compare what the rules ask for with what the app reports it is doing.
 */
class FeatureChecks @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val usageCollector: UsageCollector,
    private val preferences: AppPreferences,
    private val permissions: DevicePermissions,
    private val vpnState: VpnState,
    private val catalog: AppCatalog,
    private val familyRepository: FamilyRepository,
    private val updateRepository: UpdateRepository,
    private val pinRepository: PinRepository,
) {

    val checks: List<Pair<String, suspend () -> FeatureResult>> = listOf(
        context.getString(com.tarek.tekanet.R.string.fc_t120) to { monitoring() },
        context.getString(com.tarek.tekanet.R.string.fc_t121) to { sync() },
        context.getString(com.tarek.tekanet.R.string.fc_t122) to { blocking() },
        context.getString(com.tarek.tekanet.R.string.fc_t123) to { appCap() },
        context.getString(com.tarek.tekanet.R.string.fc_t124) to { quota() },
        context.getString(com.tarek.tekanet.R.string.fc_t125) to { foregroundOnly() },
        context.getString(com.tarek.tekanet.R.string.fc_t126) to { whitelist() },
        context.getString(com.tarek.tekanet.R.string.fc_t127) to { manualCut() },
        context.getString(com.tarek.tekanet.R.string.fc_t128) to { battery() },
        context.getString(com.tarek.tekanet.R.string.fc_t129) to { update() },
        context.getString(com.tarek.tekanet.R.string.fc_t130) to { pin() },
        context.getString(com.tarek.tekanet.R.string.fc_t131) to { children() },
    )

    private fun ok(detail: String) = FeatureResult(true, detail)
    private fun fail(detail: String) = FeatureResult(false, detail)
    private fun skip(detail: String) = FeatureResult(true, detail, skipped = true)

    /** Runs a check that only means something on a child phone. */
    private suspend fun onChild(
        block: suspend (LocalSession, DeviceSettings) -> FeatureResult,
    ): FeatureResult {
        val session = sessionRepository.current()
        // isReallyChild, not isChild: a parent previewing the child's side ran the child's
        // checks against his own phone.
        if (!sessionRepository.isReallyChild()) {
            return skip(context.getString(com.tarek.tekanet.R.string.fc_t132))
        }
        val settings = settingsRepository.cachedOrNull(session.deviceId)
            ?: return fail(context.getString(com.tarek.tekanet.R.string.fc_t133))
        return block(session, settings)
    }

    private fun onWifi(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun isOn(settings: DeviceSettings, id: FeatureId) = FeatureFlags.isOn(settings, id)

    private suspend fun recent(marker: String, done: String, late: String): FeatureResult {
        // Nothing recorded yet is not a stale check: it is a check that has not run, and it
        // used to go red with the same sentence as one that stopped.
        val at = preferences.marker(marker)?.toLongOrNull()
            ?: return skip(context.getString(com.tarek.tekanet.R.string.fc_t_recent_none))
        val minutes = (com.tarek.tekanet.core.TrustedClock.now() - at) / 60_000L
        return if (minutes <= STALE_MINUTES) {
            ok(context.getString(com.tarek.tekanet.R.string.fc_x1, done.toString(), minutes.toString()))
        } else {
            fail(context.getString(com.tarek.tekanet.R.string.fc_x2, late.toString(), minutes.toString()))
        }
    }

    private suspend fun monitoring() = onChild { _, settings ->
        if (!settings.monitoringEnabled) {
            skip(context.getString(com.tarek.tekanet.R.string.lr_t90))
        } else {
            recent(
                "lastCheckDone",
                context.getString(com.tarek.tekanet.R.string.fc_x14),
                context.getString(com.tarek.tekanet.R.string.fc_x15),
            )
        }
    }

    private suspend fun sync() = onChild { _, settings ->
        if (!settings.syncEnabled || !settings.monitoringEnabled) {
            skip(context.getString(com.tarek.tekanet.R.string.lr_t94))
        } else {
            recent(
                "lastSyncAt",
                context.getString(com.tarek.tekanet.R.string.fc_x16),
                context.getString(com.tarek.tekanet.R.string.fc_x17),
            )
        }
    }

    private suspend fun blocking() = onChild { session, settings ->
        val installed = catalog.installedApps().map { it.packageName }.toSet()
        // What the parent's own document says, read live. The cached copy is what the
        // tunnel enforces, so the two together separate "the parent never set this" from
        // "the parent set it and this phone has not received it".
        val live = runCatching {
            settingsRepository.read(session.familyId.orEmpty(), session.deviceId)
        }.getOrNull()
        val fromParent = live?.enforcedBlocks().orEmpty()
        val arrived = settings.enforcedBlocks()
        val wanted = (arrived + preferences.childBlockedApps())
            .filter { it in installed }
        val applied = vpnState.applied.value
        val missing = (fromParent - arrived).filter { it in installed }
        when {
            // Four states, four sentences, because they send him to four different places:
            // the parent has to send it, the filter has to be started, the filter has to
            // catch up, or nothing is wrong.
            missing.isNotEmpty() ->
                fail(context.getString(com.tarek.tekanet.R.string.fc_x3, missing.size.toString()))
            wanted.isEmpty() -> skip(context.getString(com.tarek.tekanet.R.string.fc_t134))
            !onWifi() -> skip(context.getString(com.tarek.tekanet.R.string.fc_t135))
            // Three states, three lines, because they send the parent to three different
            // places: the filter is down (start it), the filter is up and the rules are
            // still catching up (wait a moment), or the rules are enforced.
            !vpnState.isActive.value ->
                fail(context.getString(com.tarek.tekanet.R.string.fc_x4, wanted.size.toString()))
            applied.cutAll || applied.blocked.containsAll(wanted) ->
                ok(context.getString(com.tarek.tekanet.R.string.fc_x5, wanted.size.toString()))
            else ->
                fail(context.getString(com.tarek.tekanet.R.string.fc_x6, wanted.size.toString()))
        }
    }

    private suspend fun appCap() = onChild { session, settings ->
        if (!isOn(settings, FeatureId.APP_CAP) || !settings.perAppDataLimitsEnabled ||
            settings.perAppDataLimitsMb.isEmpty()
        ) {
            return@onChild skip(context.getString(com.tarek.tekanet.R.string.fc_t136))
        }
        if (!permissions.hasUsageAccess()) return@onChild fail(context.getString(com.tarek.tekanet.R.string.fc_t137))
        val day = usageCollector.collectToday(session.deviceId, settings.perAppDataLimitsMb.keys)
            ?: return@onChild fail(context.getString(com.tarek.tekanet.R.string.fc_t138))
        val over = AppLimits.blocked(
            settings,
            com.tarek.tekanet.service.vpn.HomeNetwork.homeApps(day.apps.associate { it.packageName to it.wifiBytes }),
        ).keys
        val missing = over - preferences.perAppBlockedApps()
        if (missing.isEmpty()) {
            ok(context.getString(com.tarek.tekanet.R.string.fc_x7, over.size.toString()))
        } else {
            fail(context.getString(com.tarek.tekanet.R.string.fc_x8, missing.size.toString()))
        }
    }

    private suspend fun quota() = onChild { session, settings ->
        if (!isOn(settings, FeatureId.QUOTA) || !settings.wifiQuotaEnabled ||
            (settings.wifiQuotaMb <= 0 && settings.wifiDailyQuotaMb <= 0) || settings.cutMode == CutMode.MANUAL
        ) {
            return@onChild skip(context.getString(com.tarek.tekanet.R.string.fc_t139))
        }
        val used = usageRepository.monthBytes(session.deviceId, usageCollector.monthKey())
            ?: return@onChild fail(context.getString(com.tarek.tekanet.R.string.fc_t140))
        val applied = vpnState.applied.value
        val reached = com.tarek.tekanet.domain.DailyQuota.spent(
            settings,
            used,
            usageRepository.storedDayBytes(session.deviceId, com.tarek.tekanet.core.TrustedClock.dayKey()),
            usageRepository.storedDayBytes(session.deviceId, com.tarek.tekanet.domain.Dates.daysAgoKey(1)),
        )
        when {
            !reached -> ok(context.getString(com.tarek.tekanet.R.string.fc_t141))
            settings.wifiQuotaAction == QuotaAction.ALERT -> ok(context.getString(com.tarek.tekanet.R.string.fc_t142))
            !onWifi() -> skip(context.getString(com.tarek.tekanet.R.string.fc_t135))
            vpnState.isActive.value && (applied.cutAll || applied.excluded.isNotEmpty()) ->
                ok(context.getString(com.tarek.tekanet.R.string.fc_t143))
            else -> fail(context.getString(com.tarek.tekanet.R.string.fc_t144))
        }
    }

    private suspend fun foregroundOnly() = onChild { _, settings ->
        when {
            !settings.foregroundOnly || !isOn(settings, FeatureId.FOREGROUND_ONLY) ->
                skip(context.getString(com.tarek.tekanet.R.string.fc_t145))
            !permissions.hasUsageAccess() -> fail(context.getString(com.tarek.tekanet.R.string.fc_t137))
            usageCollector.foregroundPackage() == null -> fail(context.getString(com.tarek.tekanet.R.string.fc_t146))
            else -> ok(context.getString(com.tarek.tekanet.R.string.fc_t147))
        }
    }

    private suspend fun whitelist() = onChild { _, settings ->
        if (settings.whitelist.isEmpty() || !isOn(settings, FeatureId.WHITELIST)) {
            return@onChild skip(context.getString(com.tarek.tekanet.R.string.fc_t148))
        }
        val installed = catalog.installedApps().map { it.packageName }.toSet()
        val count = settings.whitelist.count { it in installed }
        if (count == 0) {
            fail(context.getString(com.tarek.tekanet.R.string.fc_x9))
        } else {
            ok(context.getString(com.tarek.tekanet.R.string.fc_x10, count.toString()))
        }
    }

    private suspend fun manualCut() = onChild { _, settings ->
        when {
            settings.cutMode != CutMode.MANUAL || !settings.cutInternet -> skip(context.getString(com.tarek.tekanet.R.string.fc_t149))
            !onWifi() -> skip(context.getString(com.tarek.tekanet.R.string.fc_t135))
            vpnState.isActive.value && vpnState.applied.value.cutAll -> ok(context.getString(com.tarek.tekanet.R.string.fc_t150))
            else -> fail(context.getString(com.tarek.tekanet.R.string.fc_t151))
        }
    }

    private suspend fun battery(): FeatureResult = when {
        // The stored role, not the preview: on the parent's phone the preview measured the
        // parent's battery and reported it as the child's result.
        !sessionRepository.isReallyChild() -> skip(context.getString(com.tarek.tekanet.R.string.fc_t132))
        permissions.isIgnoringBatteryOptimizations() -> ok(context.getString(com.tarek.tekanet.R.string.fc_t152))
        else -> fail(context.getString(com.tarek.tekanet.R.string.fc_t153))
    }

    private suspend fun update(): FeatureResult {
        val familyId = sessionRepository.current().familyId.orEmpty()
        if (familyId.isBlank()) return skip(context.getString(com.tarek.tekanet.R.string.fc_t154))
        // The server, not the flow's first emission: that one can come from an empty cache
        // and report "nothing published" for a family that has a build up.
        val info = updateRepository.published(familyId, context.packageName)
            ?: return skip(context.getString(com.tarek.tekanet.R.string.fc_t155))
        return if (info.versionCode > BuildConfig.VERSION_CODE) {
            fail(context.getString(com.tarek.tekanet.R.string.fc_x11, info.versionName.orEmpty()))
        } else {
            ok(context.getString(com.tarek.tekanet.R.string.fc_t156))
        }
    }

    private suspend fun pin(): FeatureResult = when {
        // The stored role: with the preview on, the parent's own code line disappeared.
        !sessionRepository.isReallyParent() -> skip(context.getString(com.tarek.tekanet.R.string.fc_t157))
        pinRepository.hasPin() -> ok(context.getString(com.tarek.tekanet.R.string.fc_t158))
        else -> skip(context.getString(com.tarek.tekanet.R.string.st_t24))
    }

    private suspend fun children(): FeatureResult {
        val session = sessionRepository.current()
        if (!session.isParent) return skip(context.getString(com.tarek.tekanet.R.string.fc_t157))
        val children = familyRepository.fetchDevicesOnce(session.familyId.orEmpty())
            .filter { it.role == DeviceRole.CHILD }
        if (children.isEmpty()) return skip(context.getString(com.tarek.tekanet.R.string.fc_t159))
        val now = com.tarek.tekanet.core.TrustedClock.now()
        val problems = children.mapNotNull { child ->
            val faults = buildList {
                if (now - child.lastSeenAt > STALE_MINUTES * 60_000L) add(context.getString(com.tarek.tekanet.R.string.fc_t160))
                if (!child.usageAccessGranted) add(context.getString(com.tarek.tekanet.R.string.fc_t137))
                if (!child.vpnConsent) add(context.getString(com.tarek.tekanet.R.string.fc_t161))
                if (!child.notificationsGranted) add(context.getString(com.tarek.tekanet.R.string.st_t42))
            }
            if (faults.isEmpty()) {
                null
            } else {
                context.getString(
                    com.tarek.tekanet.R.string.fc_x12,
                    child.displayName,
                    faults.joinToString(context.getString(com.tarek.tekanet.R.string.common_list_separator)),
                )
            }
        }
        return if (problems.isEmpty()) {
            ok(context.getString(com.tarek.tekanet.R.string.fc_x13, children.size.toString()))
        } else {
            fail(problems.joinToString(" | "))
        }
    }

    private companion object {
        const val STALE_MINUTES = 45L
    }
}
