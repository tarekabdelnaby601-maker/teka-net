package com.tarek.tekanet.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.retryWithBackoff
import com.tarek.tekanet.data.local.db.AppUsageEntity
import com.tarek.tekanet.data.local.db.UsageDao
import com.tarek.tekanet.data.local.db.UsageDayEntity
import com.tarek.tekanet.data.local.db.isCurrentToday
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.remote.FirestorePaths
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Daily usage: written by the phone that owns it, read by the parent.
 *
 * One document per device per day keeps reads tiny: a dashboard opens with one get per
 * device, and a device detail screen holds a single listener on today's document.
 */
@Singleton
class UsageRepository @Inject constructor(
    private val firebase: FirebaseProvider,
    private val auth: AuthRepository,
    private val usageDao: UsageDao,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) {

    fun observeCachedDay(deviceId: String, date: String): Flow<UsageDayEntity?> =
        usageDao.observeDay(deviceId, date)

    fun observeCachedDays(deviceId: String, limit: Int = 31): Flow<List<UsageDayEntity>> =
        usageDao.observeDays(deviceId, limit)

    fun observeCachedApps(deviceId: String, date: String): Flow<List<AppUsageEntity>> =
        usageDao.observeApps(deviceId, date)

    /** One app's own history, newest first: today, the week, the month, the last use. */
    fun observeAppHistory(
        deviceId: String,
        packageName: String,
        limit: Int = 31,
    ): Flow<List<AppUsageEntity>> = usageDao.observeAppHistory(deviceId, packageName, limit)


    /**
     * Every app's Wi-Fi total across these stored days, biggest first.
     *
     * The days are passed in rather than a range: app rows are kept longer than the day
     * rows, so a range query could add up days this phone no longer has a total for.
     */
    fun observeAppsOn(deviceId: String, dates: List<String>) =
        usageDao.observeAppsOn(deviceId, dates)

    /** The stored day rows over a run of days, oldest first. */
    suspend fun dayRowsBetween(deviceId: String, from: String, to: String) =
        usageDao.dayRowsBetween(deviceId, from, to)

    /** One total per day, from the per-app rows: the only source a year has. */
    suspend fun appTotalsByDate(deviceId: String, from: String, to: String) =
        usageDao.appTotalsByDate(deviceId, from, to)

    /** Per-app totals over a run of days, biggest first. */
    suspend fun appTotalsByPackage(deviceId: String, from: String, to: String) =
        usageDao.appTotalsByPackage(deviceId, from, to)

    /** The stored days, newest first: the bars under the ring read these. */
    fun observeDays(deviceId: String, limit: Int = 31) = usageDao.observeDays(deviceId, limit)

    /** The stored days from a date on: the fill walks these to find the gaps. */
    suspend fun storedDatesSince(deviceId: String, from: String): List<String> =
        usageDao.storedDatesSince(deviceId, from)

    fun observeDay(familyId: String, deviceId: String, date: String): Flow<UsageDay?> {
        if (!firebase.isConfigured || familyId.isBlank()) return flowOf(null)
        val ref = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .collection(FirestorePaths.USAGE).document(date)

        return callbackFlow {
            val registration = ref.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val day = snapshot?.toUsageDay(deviceId)
                if (day != null) launch { cache(day) }
                trySend(day)
            }
            awaitClose { registration.remove() }
        }.retryWithBackoff()
    }

    suspend fun push(familyId: String, day: UsageDay) {
        if (!firebase.isConfigured) return
        auth.ensureSignedIn()
        firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(day.deviceId)
            .collection(FirestorePaths.USAGE).document(day.date)
            .set(day.toMap())
            .await()
        cache(day)
    }

    /**
     * Raises one stored day's number in the family's copy, leaving its app rows alone.
     *
     * Used when a finished day is repaired on the phone: a full set would replace that
     * day's per-app rows with the empty list a finished day carries.
     */
    suspend fun pushWifiBytes(familyId: String, deviceId: String, date: String, bytes: Long) {
        if (!firebase.isConfigured) return
        auth.ensureSignedIn()
        firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .collection(FirestorePaths.USAGE).document(date)
            // set(merge) rather than update(): update() silently does nothing when the
            // family has no document for that day, so a repaired day never reached it.
            .set(mapOf("wifiBytes" to bytes), com.google.firebase.firestore.SetOptions.merge())
            .await()
    }

    /**
     * Whether the family already has this day's document.
     *
     * A plain read that caches nothing: fetchDay writes the family's copy into Room as a
     * side effect, so using it as an existence probe overwrote the fresh local row with the
     * family's older number for every day the fill had just measured.
     */
    suspend fun familyDayExists(familyId: String, deviceId: String, date: String): Boolean {
        if (!firebase.isConfigured || familyId.isBlank() || deviceId.isBlank()) return false
        auth.ensureSignedIn()
        val snapshot = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .collection(FirestorePaths.USAGE).document(date)
            .get()
            .await()
        return snapshot.exists()
    }

    suspend fun fetchDay(familyId: String, deviceId: String, date: String): UsageDay? {
        if (!firebase.isConfigured) return null
        val snapshot = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .collection(FirestorePaths.USAGE).document(date)
            .get()
            .await()
        val day = snapshot.toUsageDay(deviceId) ?: return null
        cache(day)
        return day
    }

    /** Last [days] days for one device, in one query. */
    /**
     * [untilDate] is the period's last day. A past month used to be bounded by today, which
     * made correctness depend on the order Firestore returned documents in.
     */
    /** For reports: the server's days, or the cached ones flagged as stale. */
    suspend fun fetchForReport(
        familyId: String,
        deviceId: String,
        days: Int,
        fromDate: String,
        untilDate: String = com.tarek.tekanet.core.TrustedClock.dayKey(),
    ): Pair<List<UsageDay>, Boolean> {
        val server = com.google.firebase.firestore.Source.SERVER
        val cache = com.google.firebase.firestore.Source.CACHE
        return try {
            fetchRecent(familyId, deviceId, days, fromDate, untilDate, server) to false
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            fetchRecent(familyId, deviceId, days, fromDate, untilDate, cache) to true
        }
    }

    suspend fun fetchRecent(
        familyId: String,
        deviceId: String,
        days: Int,
        fromDate: String,
        untilDate: String = com.tarek.tekanet.core.TrustedClock.dayKey(),
        source: com.google.firebase.firestore.Source = com.google.firebase.firestore.Source.DEFAULT,
    ): List<UsageDay> {
        if (!firebase.isConfigured) return emptyList()
        val snapshot = firebase.firestore()
            .collection(FirestorePaths.FAMILIES).document(familyId)
            .collection(FirestorePaths.DEVICES).document(deviceId)
            .collection(FirestorePaths.USAGE)
            .whereGreaterThanOrEqualTo("date", fromDate)
            // Bounded above as well: a future-dated row was counted in this week, in the
            // 7- and 30-day totals and in the speed average, and because limit() counts
            // documents it pushed real days out of the answer.
            .whereLessThanOrEqualTo("date", untilDate)
            .limit(days.toLong())
            .get(source)
            .await()
        // Sorted here rather than with orderBy: a range filter plus an order on the same
        // field is fine on the server, but sorting in memory removes every doubt about
        // index requirements, and 30 documents is nothing.
        val result = snapshot.documents.mapNotNull { it.toUsageDay(deviceId) }.sortedBy { it.date }
        // A cache read must not write older rows back over the local ones.
        if (source != com.google.firebase.firestore.Source.CACHE) result.forEach { cache(it) }
        return result
    }

    /**
     * This month's Wi-Fi bytes, as the sum of the days already stored on this phone.
     *
     * The same rows the parent's package screen adds up, so a quota that fires here fires
     * on the number the screen shows. A month-long query would answer in day-sized
     * buckets, and one dropped partial bucket would cost a whole day.
     */
    /** The bytes already stored for one day, or null when there is no row for it. */
    suspend fun storedDayBytes(deviceId: String, date: String): Long? =
        runCatching { usageDao.day(deviceId, date)?.wifiBytes?.let { homeOnly(it, date) } }.getOrNull()

    /** What the quota counts: traffic on other Wi-Fi networks than the home one is left out. */
    private fun homeOnly(bytes: Long, period: String): Long =
        (bytes - com.tarek.tekanet.service.vpn.HomeNetwork.legacyAwayBytes(context, period)).coerceAtLeast(0L)

    /**
     * Whether the stored row for [date] can still speak for today.
     *
     * A row that exists is not a row that is current: past three hours it is history, and
     * the child's app screens showed old numbers as today's while the child's home and
     * every parent screen showed a dash for the same day.
     */
    suspend fun storedDayIsCurrent(deviceId: String, date: String): Boolean =
        runCatching {
            usageDao.day(deviceId, date)
                ?.isCurrentToday() == true
        }.getOrDefault(false)

    /**
     * The same read, but a failure is thrown instead of answered with null.
     *
     * finalizeDay treats null as "no row yet", and a transient Room failure there lowered a
     * finished day: absence and failure have to read differently.
     */
    suspend fun storedDayBytesOrThrow(deviceId: String, date: String): Long? =
        usageDao.day(deviceId, date)?.wifiBytes

    /** The newest day this phone stored for a device, or null when it never stored one. */
    suspend fun latestDate(deviceId: String): String? =
        runCatching { usageDao.latestDate(deviceId) }.getOrNull()

    /** The same read, but a failure is thrown: absence and failure have to read differently. */
    suspend fun latestDateOrThrow(deviceId: String): String? = usageDao.latestDate(deviceId)

    /**
     * The month's stored bytes, or null when the read failed.
     *
     * A failed read used to come back as 0, which the phone published as a fresh month: the
     * package card showed the child at zero used and a cut in force was lifted.
     */
    suspend fun monthBytes(deviceId: String, monthKey: String): Long? = runCatching {
        val from = monthKey + "-01"
        // Bounded above as well: with the clock moved back a month, an open-ended sum
        // returned two months at once and cut the child off on the 1st.
        val nextMonth = runCatching {
            java.time.LocalDate.parse(from).plusMonths(1).toString()
        }.getOrNull() ?: "9999-12-31"
        // A month with no day row at all is unknown, not zero. There are no Room migrations,
        // so a schema bump empties usage_days, and a reinstall does the same: the sum then
        // read 0, the quota cut lifted on a month that was not over, and the screens said
        // the child had used nothing. The fill and the next sync put the days back.
        // The count is inclusive on both ends, so the upper bound is the last day of this
        // month, not the first of the next: a row dated the 1st counted as covering this one.
        val lastDay = runCatching {
            java.time.LocalDate.parse(from).plusMonths(1).minusDays(1).toString()
        }.getOrNull() ?: nextMonth
        if (usageDao.daysBetween(deviceId, from, lastDay) == 0) return@runCatching null
        homeOnly(usageDao.wifiBytesBetween(deviceId, from, nextMonth), monthKey)
    }.getOrNull()

    /** How many days of [monthKey] this phone has a row for. */
    suspend fun daysCovered(deviceId: String, monthKey: String): Int = runCatching {
        usageDao.daysBetween(deviceId, "$monthKey-01", "$monthKey-31")
    }.getOrDefault(0)

    /** The same count, but a failure is thrown: publishing 0 would blank the month. */
    suspend fun daysCoveredOrThrow(deviceId: String, monthKey: String): Int =
        usageDao.daysBetween(deviceId, "$monthKey-01", "$monthKey-31")

    /**
     * Write a finished day exactly as read, even when it is lower than the row it replaces.
     *
     * Only finalizing a day whose window has closed calls this. At that point the live row
     * can still hold the bucket that straddles midnight, so it is too high, and the max
     * guard in [cache] would keep that wrong number for ever: the day is marked settled and
     * never read again.
     */
    suspend fun replaceClosedDay(day: UsageDay) = write(day, keepFloor = false)

    suspend fun cache(day: UsageDay) = write(day, keepFloor = true)

    private suspend fun write(day: UsageDay, keepFloor: Boolean) {
        // Keep the older of this row's month and this month: finalizing the last day of a
        // month at 00:20 pruned to the NEW month and deleted the whole previous one
        // locally, which also killed the max-never-replace guard for that day.
        runCatching {
            // Keep the stored window the child home reads (31 days), not "from the first of
            // the month": pruning to the month left three to six rows at the start of every
            // month, so a "week" was drawn from a handful of days with a full week's quota.
            val floor = com.tarek.tekanet.domain.RangeMath.STORED_DAYS - 1
            val keepFrom = com.tarek.tekanet.domain.Dates.daysAgoKey(floor)
            usageDao.pruneDays(day.deviceId, keepFrom)
            // The per-app table follows the same floor, with a year's ceiling so the
            // history screens still have something to draw.
            val appFloor = com.tarek.tekanet.domain.Dates.daysAgoKey(366)
            usageDao.pruneAppsOlderThan(day.deviceId, appFloor)
        }
        // The newest stored day is the floor: a phone whose date was moved back must not
        // overwrite a day it already wrote. Only this phone's own rows may raise it: a
        // child's future-dated document used to pin the parent's dayKey and blank the
        // dashboard.
        val mine = runCatching { preferences.deviceId() }.getOrNull()
        if (mine.isNullOrBlank() || day.deviceId == mine) {
            com.tarek.tekanet.core.TrustedClock.noteStoredDay(day.date)
        }
        // A document pulled from the family can be older than the row this phone measured:
        // cache() replaced it, monthBytes fell, and a quota cut that should be in force was
        // lifted. An existing day may only grow.
        val storedBytes = if (keepFloor) {
            runCatching { usageDao.day(day.deviceId, day.date)?.wifiBytes }.getOrNull()
        } else {
            null
        }
        val floor = com.tarek.tekanet.domain.DayFloor.keep(storedBytes, day.wifiBytes, keepFloor)
        val keep = if (floor != day.wifiBytes) {
            day.copy(wifiBytes = floor, deviceBytes = maxOf(day.deviceBytes, floor))
        } else {
            day
        }
        usageDao.upsertDays(
            listOf(
                UsageDayEntity(
                    deviceId = keep.deviceId,
                    date = keep.date,
                    wifiBytes = keep.wifiBytes,
                    // Wi-Fi only: a document written by an older build may carry mobile
                    // bytes, and they stop here rather than reaching a screen.
                    mobileBytes = 0L,
                    updatedAt = keep.updatedAt,
                    deviceBytes = keep.deviceBytes,
                ),
            ),
        )
        usageDao.upsertApps(keep.apps.map { it.toEntity(keep) })
        // Only when the day carries a list. A finished day is collected without the per-app
        // split, and `NOT IN ()` is true for every row: pruning on an empty list deleted the
        // whole day's app rows on the phone.
        if (day.apps.isNotEmpty()) {
            usageDao.pruneApps(day.deviceId, day.date, day.apps.map { it.packageName })
        }
    }

    private fun DocumentSnapshot.toUsageDay(deviceId: String): UsageDay? {
        if (!exists()) return null
        @Suppress("UNCHECKED_CAST")
        val map = data as? Map<String, Any?> ?: return null
        return UsageDay.fromMap(date = id, deviceId = deviceId, map = map)
    }

    private fun AppUsage.toEntity(day: UsageDay): AppUsageEntity = AppUsageEntity(
        deviceId = day.deviceId,
        date = day.date,
        packageName = packageName,
        label = label,
        category = category.wire,
        wifiBytes = wifiBytes,
        mobileBytes = 0L,
        foregroundMillis = foregroundMillis,
    )
}
