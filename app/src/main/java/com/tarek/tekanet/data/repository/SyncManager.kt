package com.tarek.tekanet.data.repository

import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.data.usage.WifiTimeTracker
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.withLock

/**
 * Collect today's usage, keep it on the phone, and push it when the device allows it.
 *
 * One document per day per device: a full day of 15-minute syncs costs a few dozen
 * writes, not thousands of reads and writes.
 */
@Singleton
class SyncManager @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val usageCollector: UsageCollector,
    private val deviceSync: DeviceSync,
    private val appInventoryPublisher: AppInventoryPublisher,
    private val preferences: AppPreferences,
    private val permissions: DevicePermissions,
    private val wifiTracker: WifiTimeTracker,
    private val firebase: FirebaseProvider,
    private val vpnState: VpnState,
) {

    /**
     * Today's numbers, read once and stored.
     *
     * [rulesOn] are the packages a rule is set on: they stay in the day's app list even
     * with no traffic, so a per-app limit is always judged against a row the parent's
     * screen can show too.
     */
    /**
     * One collection at a time.
     *
     * The worker, the fifteen-minute check and a SYNC_NOW command could all be in here at
     * once, each running the fill and pushing the same documents.
     */
    private val collectMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * [fill] is false for the per-app cap check: that runs inside the service's fifteen
     * second step, and the 35-day fill could time it out. The fill belongs to the sync.
     */
    suspend fun collectToday(rulesOn: Set<String> = emptySet(), fill: Boolean = true): UsageDay? =
        collectMutex.withLock { collectTodayLocked(rulesOn, fill) }

    private suspend fun collectTodayLocked(rulesOn: Set<String>, fill: Boolean = true): UsageDay? {
        // A destructive Room migration empties usage_days while the floor stays in
        // preferences at the last day ever stored, so every filled day was dated that one
        // key and the month was never repaired. No row at all means no floor.
        runCatching {
            // The throwing read: a transient Room failure used to read as an empty table and
            // drop the floor, which a moved-back date could then re-raise for good.
            if (usageRepository.latestDateOrThrow(sessionRepository.current().deviceId) == null) {
                com.tarek.tekanet.core.TrustedClock.clearFloor()
            }
        }
        val session = sessionRepository.current()
        val familyId = session.familyId ?: return null
        if (familyId.isBlank()) return null
        val settings = runCatching { settingsRepository.cached(session.deviceId) }.getOrNull()
        // Before any counting: this phone may never run the service that records the name.
        settings?.let { usageCollector.rememberHome(it.homeSsid) }
        // The child's own blocks are part of the default too. Left out, the 15-minute
        // worker path re-collected today without them, cache() pruned those rows, and the
        // push replaced the family document's whole apps array - so an app the child had
        // blocked and that moved no bytes that day vanished from the day.
        val childBlocked = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
        val mustInclude = rulesOn.ifEmpty {
            settings?.let { it.perAppDataLimitsMb.keys + it.blockedApps + childBlocked }.orEmpty()
        }
        // The fill runs before the finalize. The other order wrote yesterday's row first,
        // so the fill always read "latest = yesterday", set its start to today, and never
        // filled anything: every multi-day gap stayed unmeasured, which is the case it was
        // written for.
        val filled = if (fill) fillMissingDays(session.deviceId) else emptyList()
        if (fill) finalizeFinishedDays(session.deviceId)
        val day = usageCollector.collectToday(session.deviceId, mustInclude) ?: return null
        usageRepository.cache(day)
        // The moment this day was measured, so the check that follows a sync in the same
        // cycle reuses it instead of walking the counters a second time.
        runCatching {
            preferences.setMarker(
                "collectedAt",
                com.tarek.tekanet.core.TrustedClock.now().toString(),
            )
        }
        // A day filled here exists on the phone; the family's copy has to exist too, or the
        // dashboard (which sums the phone's own days) and the summary (which reads the
        // family's documents) would disagree about the same month.
        if (settings?.syncEnabled != false) {
            filled.forEach { filledDay ->
                // Only the number for a day the family already has: a filled day carries no
                // app rows, and a full set() replaced the ones that were there.
                val probe = runCatching {
                    usageRepository.familyDayExists(familyId, session.deviceId, filledDay.date)
                }
                // A failed read is not "the family has no document": the full push would
                // replace the day's app rows with the empty list a filled day carries.
                if (probe.isFailure) return@forEach
                val exists = probe.getOrDefault(false)
                runCatching {
                    kotlinx.coroutines.withTimeout(PUSH_TIMEOUT_MILLIS) {
                    if (exists) {
                        usageRepository.pushWifiBytes(
                            familyId,
                            session.deviceId,
                            filledDay.date,
                            filledDay.wifiBytes,
                        )
                    } else {
                        usageRepository.push(familyId, filledDay)
                    }
                    }
                }
            }
        }
        return day
    }

    /**
     * Makes yesterday's row final, and repairs the last day the phone really ran.
     *
     * Today's row is written within seconds of midnight, so `latest >= today` was always
     * true and yesterday was never re-read: the last stretch of every day (fifteen minutes,
     * or hours if the phone dozed or the app was killed) never reached the stored row, and
     * the month, the quota, the package card and the widget all came out short. Worse, a
     * phone opened at 00:03 on the first and force-stopped for two days kept that 0 for the
     * whole month, because a row existed.
     *
     * Two queries at most, and both are skipped when the day is already final.
     */
    private suspend fun finalizeFinishedDays(deviceId: String) {
        if (deviceId.isBlank()) return
        val zone = java.time.ZoneId.systemDefault()
        // The trusted day, not the phone's date: a moved clock must not decide which day
        // is finished.
        val today = runCatching {
            java.time.LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey())
        }.getOrNull() ?: return
        val yesterday = today.minusDays(1)
        finalizeDay(deviceId, yesterday, zone)
        // The newest stored day, when it is older than yesterday: the phone stopped running
        // and its last row was written before the day ended.
        val latest = usageRepository.latestDate(deviceId)
        val latestDate = latest?.let { key -> runCatching { java.time.LocalDate.parse(key) }.getOrNull() }
        if (latestDate != null && latestDate < yesterday && latestDate >= today.withDayOfMonth(1)) {
            finalizeDay(deviceId, latestDate, zone)
        }
    }

    private suspend fun finalizeDay(
        deviceId: String,
        date: java.time.LocalDate,
        zone: java.time.ZoneId,
    ) {
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        // One whole-day aggregation per finished day, not one per fifteen-minute check.
        val settled = "finalized:${date}"
        if (preferences.marker(settled) == "1") return
        // keepTrailingBucket = false: the bucket that straddles midnight is counted in the
        // day it ends in, not in this one. Left true it was counted here and again in the
        // next day's head bucket, so a month read higher than the sum of its days and the
        // child was cut before the quota was really gone.
        val read = usageCollector.collectPastDay(deviceId, from, to, keepTrailingBucket = false)
        val fresh = read.day
        if (fresh == null) {
            // No buckets at all: the phone was off or the system aged them out. The day is
            // still finished, and without the marker it was read again every fifteen
            // minutes for ever.
            if (read.windowClosed) preferences.setMarker(settled, "1")
            return
        }
        // A failed read is not an absent row: null here means "no row yet" and the day is
        // then written as-is, so a transient Room failure could lower a finished day.
        val storedRead = runCatching { usageRepository.storedDayBytesOrThrow(deviceId, date.toString()) }
        if (storedRead.isFailure) return
        val stored = storedRead.getOrNull()
        // A closed window is the final word: the live row may still hold the straddling
        // bucket, so it is replaced rather than max-ed. While the window is open, max keeps
        // a day from shrinking between reads.
        when (com.tarek.tekanet.domain.DaySettle.decide(read.windowClosed, stored, fresh.wifiBytes)) {
            com.tarek.tekanet.domain.DaySettle.Action.REPLACE -> {
                if (stored == null || stored != fresh.wifiBytes) usageRepository.replaceClosedDay(fresh)
                // The family's copy gets the final number too. The day is only marked once
                // it has, so a failed push is tried again at the next check.
                if (pushClosedDay(deviceId, date.toString(), fresh.wifiBytes)) {
                    preferences.setMarker(settled, "1")
                }
                return
            }
            // The window is open here, so the day is not settled yet: the bucket that
            // straddles midnight is still filling and this runs again after it closes.
            com.tarek.tekanet.domain.DaySettle.Action.KEEP -> return
            com.tarek.tekanet.domain.DaySettle.Action.REPAIR -> Unit
        }
        // max, never replace: an earlier read of the same day can hold bytes the system has
        // since rolled up differently, and a day may only grow.
        val repaired = fresh.copy(wifiBytes = maxOf(fresh.wifiBytes, stored ?: 0L))
        usageRepository.cache(repaired)
        // The marker used to be set here, on the first collection after midnight, while the
        // bucket straddling midnight was still filling. Yesterday was then frozen at what it
        // held at 00:0x, and today dropped that whole bucket because it starts before
        // today: the rest of the seam was counted in neither day, every day.
        // The repair used to stop at the phone. The family's copy kept the short number, so
        // the parent's day detail, the report and the shared image all read low while the
        // phone's own total was right. Only the number is pushed: a full set would replace
        // that day's app rows with the empty list a finished day carries.
        // No marker here: the only path that reaches it has an open window, and the closed
        // one returned above. It was set here and could never run.
        val session = runCatching { sessionRepository.current() }.getOrNull()
        val familyId = session?.familyId.orEmpty()
        if (familyId.isNotBlank() && session?.deviceId == deviceId) {
            val settings = runCatching { settingsRepository.cached(deviceId) }.getOrNull()
            if (settings?.syncEnabled != false) {
                runCatching {
                    // Only into a document that exists: a merge create here lacks date,
                    // deviceId, deviceBytes, mobileBytes, connectedSeconds and apps, so the
                    // rule refused it and a day measured locally was never repaired.
                    if (usageRepository.familyDayExists(familyId, deviceId, date.toString())) {
                        usageRepository.pushWifiBytes(familyId, deviceId, date.toString(), repaired.wifiBytes)
                    }
                }
            }
        }
    }

    /** True when nothing is left to send: pushed, or there is nothing to push to. */
    private suspend fun pushClosedDay(deviceId: String, date: String, bytes: Long): Boolean {
        val session = runCatching { sessionRepository.current() }.getOrNull() ?: return false
        val familyId = session.familyId.orEmpty()
        if (familyId.isBlank() || session.deviceId != deviceId) return true
        val settings = runCatching { settingsRepository.cached(deviceId) }.getOrNull()
        if (settings?.syncEnabled == false) return true
        return runCatching {
            // Offline, a write waits for the server: the timeout keeps the collect lock free.
            kotlinx.coroutines.withTimeoutOrNull(PUSH_TIMEOUT_MILLIS) {
                if (usageRepository.familyDayExists(familyId, deviceId, date)) {
                    usageRepository.pushWifiBytes(familyId, deviceId, date, bytes)
                }
                true
            } ?: false
        }.getOrDefault(false)
    }

    /**
     * Fills the days this phone was not running for.
     *
     * A month is the sum of stored days, so a day with no row disappears from the month,
     * the quota, the package screen and the widget at once. A force-stop, a day on Wi-Fi
     * with no internet (the sync worker needs a connection), or a reinstall all left holes,
     * and a child who force-stopped on the first of the month escaped the quota for the
     * rest of it.
     *
     * Bounded: from the first missing day, which may be the tail of last month, and at most
     * [MAX_FILL_DAYS] days in one run. [FILL_MAX_AGE_DAYS] is the real ceiling on how far
     * back a day can still be read - past it the system's counters are gone - so
     * [MAX_FILL_DAYS] only caps the walk, not the age. A phone that is up to date does no
     * per-day work at all here.
     */
    private suspend fun fillMissingDays(deviceId: String): List<UsageDay> {
        val filledDays = mutableListOf<UsageDay>()
        if (deviceId.isBlank()) return filledDays
        val today = usageCollector.todayKey()
        val todayDate = runCatching { java.time.LocalDate.parse(today) }.getOrNull() ?: return filledDays
        // The days that are actually missing, read from the rows this phone has - not
        // "everything after the latest row". A gap in the middle of the month (the app was
        // stopped, the phone was off, no Wi-Fi) was never filled: the walk started after
        // the newest row, found nothing to do, and the month stayed short.
        //
        // The walk starts at the earliest gap, which on the 2nd of a month is often the
        // tail of the month before: a phone that stopped reporting on the 28th left the
        // 29th to the 31st unmeasured for ever, because the window always began on the 1st.
        val lookback = todayDate.minusDays(MAX_FILL_DAYS.toLong()).toString()
        val stored = runCatching {
            usageRepository.storedDatesSince(deviceId, lookback).toSet()
        }.getOrNull() ?: return filledDays
        // Today is excluded, and the walk starts at the earliest gap - which on the 2nd of a
        // month is often the tail of the month before. Both rules live in the pure object so
        // they can be tested at the midnight seam.
        val missing = com.tarek.tekanet.domain.DaySettle
            .missingDays(todayDate, stored, MAX_FILL_DAYS)
        if (missing.isEmpty()) return filledDays

        val zone = java.time.ZoneId.systemDefault()
        // The system keeps its buckets for about a week. Past that a read returns nothing,
        // and an explicit zero row for a day nobody can measure is worse than no row.
        val oldest = todayDate.minusDays(FILL_MAX_AGE_DAYS)
        var filled = 0
        for (candidate in missing) {
            if (filled >= MAX_FILL_DAYS) break
            if (candidate.isBefore(oldest)) continue
            var date: java.time.LocalDate = candidate
            val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            // Three outcomes, not two: a day with no buckets at all (the phone was off, or
            // the system has aged the data out) is skipped, and a failed read stops the
            // fill. Treated as one, a single empty day aborted the whole fill and every
            // later day with real bytes stayed missing from the month for the rest of it.
            val read = usageCollector.collectPastDay(deviceId, from, to, keepTrailingBucket = false)
            val day = read.day
            if (day == null) {
                if (!read.windowClosed) return filledDays
                filled++
                continue
            }
            usageRepository.cache(day)
            filledDays += day
            filled++
        }
        return filledDays
    }

    /** When this phone last completed a check, or 0. */
    private suspend fun lastCheckAt(): Long =
        runCatching { preferences.marker("lastCheckDone")?.toLongOrNull() }.getOrNull() ?: 0L

    private companion object {
        /**
         * How many days one run may walk over. The age of a day is capped by
         * [FILL_MAX_AGE_DAYS], which is what the system's counters still hold; this only
         * stops a phone with months of holes from doing a long walk in one go.
         */
        const val MAX_FILL_DAYS = 35

        /**
         * A whole month back. A day the system no longer holds reads as no buckets and is
         * skipped, never written as zero.
         */
        const val FILL_MAX_AGE_DAYS = 31L

        const val PUSH_TIMEOUT_MILLIS = 15_000L
    }

    /**
     * [collectedDay] is a day the caller has already collected, so a caller that measured
     * today for its own reason does not make this collect it a second time.
     */
    suspend fun syncNow(force: Boolean = false, collectedDay: UsageDay? = null) =
        collectMutex.withLock { syncNowLocked(force, collectedDay) }

    private suspend fun publishStatus(settings: DeviceSettings) {
        runCatching {
            deviceSync.syncNow(
                DeviceStatus(
                    // Real: monitoring is only active if the parent left it on, the phone
                    // still has the access it needs, AND the loop has checked recently.
                    // Without the last one the parent's permissions page said المتابعة
                    // granted while nothing enforced, and lastCheckAt contradicted it.
                    monitoringActive = settings.monitoringEnabled &&
                        permissions.hasUsageAccess() &&
                        com.tarek.tekanet.service.Enforcement.isCheckAlive(settings, lastCheckAt()) &&
                        // The loop being alive is not the same as anything being enforced:
                        // the light was green on a phone whose filter was down. A phone
                        // with nothing to enforce has no tunnel by design, so it is judged
                        // on the loop alone.
                        (
                            vpnState.isActive.value ||
                                !com.tarek.tekanet.service.Enforcement.isAnythingEnforced(
                                    settings,
                                    runCatching { preferences.childBlockedApps() }
                                        .getOrDefault(emptySet()),
                                    runCatching { preferences.perAppBlockedApps() }
                                        .getOrDefault(emptySet()),
                                )
                            ),
                    vpnActive = vpnState.isActive.value,
                    usageAccessGranted = permissions.hasUsageAccess(),
                ),
            )
        }
    }

    private suspend fun syncNowLocked(force: Boolean, collectedDay: UsageDay? = null) {
        if (!firebase.isConfigured) return
        val session = sessionRepository.current()
        val familyId = session.familyId ?: return
        if (familyId.isBlank()) return

        val settings = runCatching { settingsRepository.cached(session.deviceId) }
            .getOrDefault(DeviceSettings())
        // A "cut everything" quota stays enforced with monitoring off, so it still needs readings.
        val quotaCuts = settings.wifiQuotaEnabled && (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0) &&
            settings.wifiQuotaAction == com.tarek.tekanet.data.model.QuotaAction.BLOCK_ALL &&
            com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(settings, com.tarek.tekanet.domain.features.FeatureId.QUOTA)
        if (!settings.monitoringEnabled && !force && !quotaCuts) {
            // Nothing to measure, but a manual cut or a block may be in force: the parent
            // still has to see this phone's state and when it was last here.
            // Bounded: the caller holds the collect lock, and a write with no network
            // would hold it until the network came back.
            kotlinx.coroutines.withTimeoutOrNull(PUSH_TIMEOUT_MILLIS) { publishStatus(settings) }
            return
        }

        // The whole-device total costs one query per installed UID, so it is measured
        // here, on the 15-minute sync, and not on the 30-second tick.
        // The locked variant: syncNow already holds collectMutex, and kotlinx Mutex is not
        // reentrant, so calling the public collectToday() here suspended for ever holding
        // the lock and every later sync, cap check and heartbeat blocked behind it.
        val day = collectedDay ?: collectTodayLocked(emptySet())
        var pushed = false
        if (day != null && (settings.syncEnabled || force)) {
            // The day carries how long the phone was on Wi-Fi, so the parent's average
            // speed panel can divide these bytes by real connected time.
            // Fed from here too: on the controller's phone this is the only caller.
            runCatching { wifiTracker.noteConnection(usageCollector.onHomeWifiNow(settings.homeSsid)) }
            val connected = runCatching { wifiTracker.secondsToday() }.getOrDefault(0L)
            // The widget cannot reach Firestore; it reads this number from the phone.
            runCatching {
                // Only a real number: a null month was written as the literal string
                // "null", and the widget read it as a broken value.
                // Written together, or not at all: the key used to advance on the 1st while
                // the number was skipped, and the widget showed last month's usage as this
                // month's.
                val monthKey = usageCollector.monthKey()
                usageRepository.monthBytes(session.deviceId, monthKey)?.let { month ->
                    // Two plain markers, the number first and the key last. AppPreferences
                    // joins its whole store with '|', so a value containing '|' is cut in
                    // half on the way out - a single "monthPair" marker read back as the
                    // key alone. Written in this order, an interrupted write leaves the old
                    // key beside the new number, and the widget drops a pair whose key is
                    // not this month, so it says unknown instead of showing a wrong figure.
                    preferences.setMarker("monthBytes", month.toString())
                    preferences.setMarker("monthKey", monthKey)
                }
            }
            val now = com.tarek.tekanet.core.TrustedClock.now()
            val last = runCatching { preferences.marker("lastPush") }.getOrNull()?.split(',').orEmpty()
            val unchanged = !force && last.size == 5 && last[0] == day.date &&
                day.wifiBytes - (last[1].toLongOrNull() ?: 0L) in 0L until 1_000_000L &&
                connected - (last[2].toLongOrNull() ?: 0L) < 900L &&
                day.apps.size == last[3].toIntOrNull() &&
                now - (last[4].toLongOrNull() ?: 0L) < 45L * 60L * 1000L
            pushed = unchanged || runCatching {
                kotlinx.coroutines.withTimeout(PUSH_TIMEOUT_MILLIS) {
                    usageRepository.push(familyId, day.copy(connectedSeconds = connected))
                }
                preferences.setMarker(
                    "lastPush",
                    "${day.date},${day.wifiBytes},$connected,${day.apps.size},$now",
                )
            }.isSuccess
        }
        // The parent's app list and app icons come from here: the phone that owns the
        // apps is the only one that can read them.
        runCatching {
            kotlinx.coroutines.withTimeoutOrNull(PUSH_TIMEOUT_MILLIS) { appInventoryPublisher.publishIfDue(day) }
        }
        runCatching {
            // The child home shows when this phone last talked to the family. Recorded
            // only after the push landed: written regardless, a failed sync read as a
            // successful one and the parent had nothing.
            // The trusted clock, not the device one: the child home renders this through a
            // relative formatter measured against TrustedClock, so a phone whose date is
            // ahead always read "آخر مزامنة دلوقتي".
            if (pushed) {
                preferences.setMarker(
                    "lastSyncAt",
                    com.tarek.tekanet.core.TrustedClock.now().toString(),
                )
            }
        }
        publishStatus(settings)
    }
}
