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
        "المتابعة في الخلفية" to { monitoring() },
        "مزامنة الاستهلاك" to { sync() },
        "حجب التطبيقات" to { blocking() },
        "حد البيانات لكل تطبيق" to { appCap() },
        "حصة الواي فاي" to { quota() },
        "التطبيق المفتوح بس" to { foregroundOnly() },
        "التطبيقات المسموحة" to { whitelist() },
        "قطع النت اليدوي" to { manualCut() },
        "استثناء البطارية" to { battery() },
        "تحديث التطبيق" to { update() },
        "رقم ولي الأمر" to { pin() },
        "أجهزة الأولاد" to { children() },
    )

    private fun ok(detail: String) = FeatureResult(true, detail)
    private fun fail(detail: String) = FeatureResult(false, detail)
    private fun skip(detail: String) = FeatureResult(true, detail, skipped = true)

    /** Runs a check that only means something on a child phone. */
    private suspend fun onChild(
        block: suspend (LocalSession, DeviceSettings) -> FeatureResult,
    ): FeatureResult {
        val session = sessionRepository.current()
        if (!session.isChild) return skip("بيتفحص على جهاز الطفل")
        val settings = settingsRepository.cachedOrNull(session.deviceId)
            ?: return fail("إعدادات الجهاز لسه ماوصلتش")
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
        val at = preferences.marker(marker)?.toLongOrNull() ?: return fail(late)
        val minutes = (com.tarek.tekanet.core.TrustedClock.now() - at) / 60_000L
        return if (minutes <= STALE_MINUTES) {
            ok("$done من $minutes دقيقة")
        } else {
            fail("$late، آخر مرة من $minutes دقيقة")
        }
    }

    private suspend fun monitoring() = onChild { _, settings ->
        if (!settings.monitoringEnabled) {
            skip("المتابعة مقفولة")
        } else {
            recent("lastCheckDone", "آخر فحص", "المتابعة مش بتفحص")
        }
    }

    private suspend fun sync() = onChild { _, settings ->
        if (!settings.syncEnabled || !settings.monitoringEnabled) {
            skip("المزامنة مقفولة")
        } else {
            recent("lastSyncAt", "آخر رفع", "البيانات مش بتترفع")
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
                fail("ولي الأمر حاجب ${missing.size} تطبيق، والحجب لسه موصلش للجهاز. اتأكد إن الجهاز على النت.")
            wanted.isEmpty() -> skip("مفيش تطبيق محجوب")
            !onWifi() -> skip("الجهاز مش على واي فاي")
            // Three states, three lines, because they send the parent to three different
            // places: the filter is down (start it), the filter is up and the rules are
            // still catching up (wait a moment), or the rules are enforced.
            !vpnState.isActive.value ->
                fail("الفلتر واقف: ${wanted.size} تطبيق محجوب مش بيتنفذ. شغّل الفلتر.")
            applied.cutAll || applied.blocked.containsAll(wanted) ->
                ok("الفلتر شغال و${wanted.size} تطبيق محجوب")
            else ->
                fail("الفلتر شغال، بس ${wanted.size} تطبيق محجوب لسه مش متطبق")
        }
    }

    private suspend fun appCap() = onChild { session, settings ->
        if (!isOn(settings, FeatureId.APP_CAP) || !settings.perAppDataLimitsEnabled ||
            settings.perAppDataLimitsMb.isEmpty()
        ) {
            return@onChild skip("مفيش حدود شغالة")
        }
        if (!permissions.hasUsageAccess()) return@onChild fail("إذن الاستخدام مقفول")
        val day = usageCollector.collectToday(session.deviceId, settings.perAppDataLimitsMb.keys)
            ?: return@onChild fail("مقدرتش أقرا استهلاك النهارده")
        val over = AppLimits.blocked(settings, day.apps.associate { it.packageName to it.wifiBytes }).keys
        val missing = over - preferences.perAppBlockedApps()
        if (missing.isEmpty()) {
            ok("${over.size} تطبيق عدى حده ومتوقف")
        } else {
            fail("${missing.size} تطبيق عدى حده ولسه شغال")
        }
    }

    private suspend fun quota() = onChild { session, settings ->
        if (!isOn(settings, FeatureId.QUOTA) || !settings.wifiQuotaEnabled ||
            settings.wifiQuotaMb <= 0 || settings.cutMode == CutMode.MANUAL
        ) {
            return@onChild skip("الحصة مش شغالة")
        }
        val used = usageRepository.monthBytes(session.deviceId, usageCollector.monthKey())
            ?: return@onChild fail("مفيش قياس للشهر ده")
        val applied = vpnState.applied.value
        val reached = used >= settings.wifiQuotaMb.toLong() * 1_000_000L
        when {
            !reached -> ok("الحصة لسه ماخلصتش")
            settings.wifiQuotaAction == QuotaAction.ALERT -> ok("الحصة خلصت، والمطلوب تنبيه بس")
            !onWifi() -> skip("الجهاز مش على واي فاي")
            vpnState.isActive.value && (applied.cutAll || applied.excluded.isNotEmpty()) ->
                ok("الحصة خلصت والنت متقطع")
            else -> fail("الحصة خلصت والنت لسه شغال")
        }
    }

    private suspend fun foregroundOnly() = onChild { _, settings ->
        when {
            !settings.foregroundOnly || !isOn(settings, FeatureId.FOREGROUND_ONLY) ->
                skip("الميزة مقفولة")
            !permissions.hasUsageAccess() -> fail("إذن الاستخدام مقفول")
            usageCollector.foregroundPackage() == null -> fail("مش قادر يعرف التطبيق المفتوح")
            else -> ok("بيعرف التطبيق المفتوح")
        }
    }

    private suspend fun whitelist() = onChild { _, settings ->
        if (settings.whitelist.isEmpty() || !isOn(settings, FeatureId.WHITELIST)) {
            return@onChild skip("مفيش قايمة مسموح")
        }
        val installed = catalog.installedApps().map { it.packageName }.toSet()
        val count = settings.whitelist.count { it in installed }
        if (count == 0) fail("ولا تطبيق مسموح متسطب") else ok("$count تطبيق مسموح")
    }

    private suspend fun manualCut() = onChild { _, settings ->
        when {
            settings.cutMode != CutMode.MANUAL || !settings.cutInternet -> skip("القطع مش مطلوب")
            !onWifi() -> skip("الجهاز مش على واي فاي")
            vpnState.isActive.value && vpnState.applied.value.cutAll -> ok("النت متقطع")
            else -> fail("المطلوب قطع النت وهو لسه شغال")
        }
    }

    private suspend fun battery(): FeatureResult = when {
        !sessionRepository.current().isChild -> skip("بيتفحص على جهاز الطفل")
        permissions.isIgnoringBatteryOptimizations() -> ok("التطبيق مستثنى من توفير البطارية")
        else -> fail("توفير البطارية ممكن يوقف التطبيق، اقفله من الأذونات")
    }

    private suspend fun update(): FeatureResult {
        val familyId = sessionRepository.current().familyId.orEmpty()
        if (familyId.isBlank()) return skip("الجهاز مش مربوط")
        val info = updateRepository.observeLatest(familyId).first().info
            ?: return skip("مفيش نسخة منشورة")
        return if (info.versionCode > BuildConfig.VERSION_CODE) {
            fail("فيه نسخة أحدث ${info.versionName}")
        } else {
            ok("معاك آخر نسخة")
        }
    }

    private suspend fun pin(): FeatureResult = when {
        !sessionRepository.current().isParent -> skip("للجهاز الرئيسي بس")
        pinRepository.hasPin() -> ok("متسجل")
        else -> skip("مش متسجل")
    }

    private suspend fun children(): FeatureResult {
        val session = sessionRepository.current()
        if (!session.isParent) return skip("للجهاز الرئيسي بس")
        val children = familyRepository.fetchDevicesOnce(session.familyId.orEmpty())
            .filter { it.role == DeviceRole.CHILD }
        if (children.isEmpty()) return skip("مفيش أجهزة أولاد")
        val now = com.tarek.tekanet.core.TrustedClock.now()
        val problems = children.mapNotNull { child ->
            val faults = buildList {
                if (now - child.lastSeenAt > STALE_MINUTES * 60_000L) add("مش بيتصل")
                if (!child.usageAccessGranted) add("إذن الاستخدام مقفول")
                if (!child.vpnConsent) add("إذن الـ VPN مقفول")
                if (!child.notificationsGranted) add("التنبيهات مقفولة")
            }
            if (faults.isEmpty()) null else "${child.displayName}: ${faults.joinToString("، ")}"
        }
        return if (problems.isEmpty()) {
            ok("${children.size} جهاز من غير مشاكل")
        } else {
            fail(problems.joinToString(" | "))
        }
    }

    private companion object {
        const val STALE_MINUTES = 45L
    }
}
