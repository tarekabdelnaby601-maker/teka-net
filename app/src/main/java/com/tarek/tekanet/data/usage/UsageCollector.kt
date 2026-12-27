package com.tarek.tekanet.data.usage

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.UsageDay
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * This phone's own Wi-Fi usage, read once and read the same way everywhere.
 *
 * Wi-Fi only, on purpose: this family counts Wi-Fi, so mobile data is never read, never
 * stored and never shown.
 *
 * One accounting rule, because two of them is how a screen and a limit end up disagreeing:
 *
 *  1. One source. Both the phone's total and the per-app rows come from the system's own
 *     network counters, over the same window, in the same call. The screen, the stored
 *     day, the per-app limit and the device quota all read the number this class produced,
 *     never a second estimate of it.
 *  2. A byte is counted once. The tunnel this app runs drops packets instead of
 *     forwarding them, so traffic it holds back never crosses the Wi-Fi interface and is
 *     counted nowhere; traffic that does cross it is counted for the app that moved it.
 *     This app's own uid is left out of the per-app rows: when the tunnel is up, the
 *     system can book tunnelled bytes against the tunnel's owner, and that is bookkeeping,
 *     not the family's consumption.
 *  3. The first bucket of a window is partial. The system answers in whole time buckets,
 *     and the first one can begin before the window does, holding traffic from before it.
 *     Android gives no way to split a bucket, so that bucket is dropped rather than
 *     counted as if all of it happened inside the window. The number can therefore read a
 *     little lower than the phone's own screen, and never higher: a data limit that fires
 *     late is safe, one that fires early cuts a child off for bytes they did not use.
 *  4. Unreadable is not zero. A failed read returns null, and every caller has to decide
 *     what to do about not knowing, instead of showing 0 and looking like a quiet day.
 */
@Singleton
class UsageCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: AppCatalog,
    private val permissions: DevicePermissions,
) {

    /** The day key from the trusted clock, not the phone's own date. */
    fun todayKey(): String = com.tarek.tekanet.core.TrustedClock.dayKey()

    fun dateKey(millis: Long): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    /** "2026-12", the key the quota stages are counted against. */
    fun monthKey(): String = com.tarek.tekanet.core.TrustedClock.monthKey()

    /**
     * Today, as one day document: the phone's total, and every app that moved anything.
     *
     * [mustInclude] holds the packages a rule is set on. They are kept in the list even
     * with no traffic, because a per-app limit has to be judged against a row the parent
     * can also see; dropping a capped app from the list is how the limit fired on a number
     * no screen showed.
     *
     * Null means the counters could not be read at all: not "nothing was used".
     */
    /**
     * How far the trusted clock is from the device clock, in millis.
     *
     * NetworkStatsManager stamps its buckets with the device wall clock, so a window
     * computed from the trusted clock stops overlapping the data the moment the date
     * changes: the date set back two days and queryDetails answered nothing, which was
     * written as a MEASURED zero, and the quota and every cap stopped firing. The window
     * is translated back into device millis before it is queried; the row is still dated
     * by the trusted clock.
     */
    /** Whether the active network is Wi-Fi, for callers with no service of their own. */
    fun onWifiNow(): Boolean = runCatching {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
            ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        manager.getNetworkCapabilities(network)
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    fun rememberHome(homeSsid: String) =
        com.tarek.tekanet.service.vpn.HomeNetwork.remember(context, homeSsid)

    /** On Wi-Fi, and on the home network. */
    fun onHomeWifiNow(homeSsid: String): Boolean =
        onWifiNow() && com.tarek.tekanet.service.vpn.HomeNetwork.applies(context, homeSsid)

    private fun deviceOffsetMillis(): Long = runCatching {
        com.tarek.tekanet.core.TrustedClock.now() - System.currentTimeMillis()
    }.getOrDefault(0L)

    suspend fun collectToday(
        deviceId: String,
        mustInclude: Set<String> = emptySet(),
        connectedSeconds: Long = 0L,
    ): UsageDay? = withContext(Dispatchers.IO) {
        if (!permissions.hasUsageAccess()) return@withContext null
        val stats = context.getSystemService(NetworkStatsManager::class.java)
            ?: return@withContext null
        // The trusted clock, not the device clock. Every reader of this row uses TrustedClock:
        // on a phone whose date was moved forward the bytes were written under a future key
        // and the month no longer contained them, and moved back it overwrote a finalized day.
        val now = com.tarek.tekanet.core.TrustedClock.now()
        val from = startOfToday(now)
        val offset = deviceOffsetMillis()

        // The open bucket ends after "now": judged against the next midnight, not "now",
        // or up to two hours of today's traffic is missing from the quota and the caps.
        val nextMidnight = Calendar.getInstance().apply {
            timeInMillis = from
            add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
        val byUid = bytesByUid(stats, from - offset, now - offset, nextMidnight - offset)
            ?: return@withContext null
        // The total comes from the same bucketed query the app rows come from. It used to
        // be querySummary, which on most builds answers one aggregate stamped with the
        // requested start and end: the head-bucket rule then never fired for the total while
        // it always fired for the rows, so the day total carried the pre-midnight part of
        // the bucket yesterday had already counted, and the device total was permanently
        // larger than any sum of its own rows.
        // One number for both fields. The headline used to include this app's own traffic
        // while the accuracy card subtracted it, and the note under the card told the parent
        // they were the same number.
        // ownUid() is nullable, so it is resolved before it indexes the map: the direct
        // form is a type error against Map<Int, Long> whether or not the compiler reaches
        // it before another error.
        val total = byUid.values.sum() - (ownUid()?.let { byUid[it] } ?: 0L)
        val foreground = foregroundMillisByPackage(from - offset, now - offset)

        // Home network only, for the total and for every app row, so that every screen,
        // report and limit reads the same home numbers.
        val rows = appRows(byUid, foreground, mustInclude)
        // Samples the network first, so the total below sees the newest away figure.
        val homeRows = com.tarek.tekanet.service.vpn.HomeNetwork.markApps(
            context,
            rows.associate { it.packageName to it.wifiBytes },
        )
        val homeTotal = com.tarek.tekanet.service.vpn.HomeNetwork.homeDay(
            context,
            com.tarek.tekanet.core.TrustedClock.dayKey(now),
            total,
        )

        UsageDay(
            // The same key every reader uses. dateKey(now) and the floored dayKey diverge
            // when the floor binds, and the row was then filed under a date nothing read.
            date = com.tarek.tekanet.core.TrustedClock.dayKey(now),
            deviceId = deviceId,
            wifiBytes = homeTotal,
            mobileBytes = 0L,
            apps = rows.map { it.copy(wifiBytes = homeRows[it.packageName] ?: it.wifiBytes) }
                .sortedByDescending { it.totalBytes },
            updatedAt = now,
            // The phone's total without this app's own uid. The app rows below exclude
            // that uid too (the app measuring itself would be a reading of itself), so the
            // accuracy card compares like with like: a speed test under our own uid no
            // longer reads as "the per-app numbers are wrong".
            deviceBytes = homeTotal,
            connectedSeconds = connectedSeconds,
        )
    }

    /**
     * One finished day, from the phone's own counters: the total, and no per-app split.
     *
     * Used to fill days the app was not running for, and to finalize yesterday. A month is
     * the sum of stored days, so a day with no row is a day that silently vanishes from the
     * month, the quota and the package screen together. The per-app split is skipped on
     * purpose: it costs one query per uid per day, and a day nobody was watching does not
     * need it.
     *
     * [keepTrailingBucket] is the seam rule. A past day's window ends at midnight, and the
     * system's bucket that straddles midnight holds bytes from both sides. Android cannot
     * split a bucket, so the bucket belongs to the day it ENDS in: the earlier day drops it
     * ([keepTrailingBucket] = false, which is what finalizing and filling pass) and the
     * later day keeps it as its head bucket. The seam is then never counted twice and never
     * lost, which is what keeps a month equal to the sum of its days. Keeping it in both
     * days - the default - double-counts one bucket per day and makes the month read high.
     */
    /** A finished day, and whether the bucket straddling its end has closed yet. */
    data class PastDay(val day: UsageDay?, val windowClosed: Boolean)

    suspend fun collectPastDay(
        deviceId: String,
        from: Long,
        to: Long,
        // No default: every real caller passes false, and the default true silently
        // counted the straddling bucket in two days.
        keepTrailingBucket: Boolean,
    ): PastDay =
        withContext(Dispatchers.IO) {
            if (!permissions.hasUsageAccess()) return@withContext PastDay(null, false)
            val stats = context.getSystemService(NetworkStatsManager::class.java)
                ?: return@withContext PastDay(null, false)
            // The same translation collectToday does: the counters are stamped by the
            // device clock, the window comes from the trusted one.
            val offset = deviceOffsetMillis()
            val buckets = rawBuckets {
                stats.queryDetails(ConnectivityManager.TYPE_WIFI, null, from - offset, to - offset)
            }
                ?: return@withContext PastDay(null, false)
            // Still filling: a bucket that starts inside this day and ends after it is
            // receiving bytes right now. Its number is not final until it closes, which is
            // why the day may not be marked settled on the first read after midnight.
            // The same device-clock window the query used. Comparing the returned buckets
            // against the trusted bounds made every bucket fail the test once the clocks
            // differed by a day or more: kept came back empty, the day was never finalized,
            // and the fill skipped the month.
            // Whether the buckets have closed, compared to now: the old test was a static
            // property of the grid, true for the bucket containing midnight whenever it was
            // asked, so on a phone whose buckets do not start at local midnight a day was
            // never finalized and yesterday was re-queried on every sync.
            // Against now, not against the window's end: `to` is midnight, so a bucket
            // that straddles midnight always ends after it and the day was never marked
            // settled - every sync re-read the whole day and kept the live row that still
            // held the straddling bucket.
            val nowDevice = com.tarek.tekanet.core.TrustedClock.now() - offset
            val closed = buckets.none { it.end > nowDevice }
            val kept = windowBuckets(buckets, from - offset, to - offset, keepTrailingBucket)
            // No buckets at all is a day the system cannot account for, not a day with no
            // traffic: written as zero it broke the never-zero rule in the writer itself.
            if (kept.isEmpty()) return@withContext PastDay(null, closed)
            val total = kept.sumOf { it.bytes }
            // The own uid is subtracted here too: today's row does it, and a field that
            // changes meaning at midnight is not a measurement the parent can read.
            val own = ownUid()
            val ownBytes = kept.filter { it.uid == own }.sumOf { it.bytes }
            val pastHome = com.tarek.tekanet.service.vpn.HomeNetwork.homeDay(
                context,
                com.tarek.tekanet.core.TrustedClock.rawDayKeyOf(from),
                total - ownBytes,
            )
            PastDay(
                UsageDay(
                    // Dated from the window this read was for, not from the floored
                    // dayKey: on a phone that already stored today the floor IS today, so
                    // reading yesterday came back dated today and the repair replaced
                    // today's row with yesterday's total.
                    date = com.tarek.tekanet.core.TrustedClock.rawDayKeyOf(from),
                    deviceId = deviceId,
                    // The own uid is out of both fields, the way today's row does it: a
                    // finished day that subtracted it from one and not the other made
                    // yesterday's headline jump up at midnight.
                    wifiBytes = pastHome,
                    mobileBytes = 0L,
                    apps = emptyList(),
                    updatedAt = com.tarek.tekanet.core.TrustedClock.now(),
                    deviceBytes = pastHome,
                    connectedSeconds = 0L,
                ),
                closed,
            )
        }

    /**
     * The package in the foreground right now, used by the "foreground app only" mode.
     *
     * The window is long on purpose. A sixty-second window answers "which app started in the
     * last minute", so a child sitting in one app produced no event, the answer came back
     * unknown, the policy failed open and the tunnel was torn down: with the mode on, the
     * child had the whole internet until they switched apps.
     *
     * The last foreground wins unless the same package also went to the background after
     * it, which is what "the app was closed and something else has the screen" looks like.
     */
    /**
     * The app in front, cheaply when the answer is recent.
     *
     * The six-hour walk ran on every five-second tick. A two-minute window answers the same
     * question while the phone is being used, which is the only time the answer can change;
     * the long window stays as the fallback for an idle phone, so this can never fail open.
     */
    fun foregroundPackageRecent(): String? {
        val short = foregroundPackage(RECENT_FOREGROUND_MILLIS)
        if (!short.isNullOrBlank()) {
            lastForegroundSample = short
            lastForegroundSampleAt = System.currentTimeMillis()
            return short
        }
        // A child sitting in one game produces no event at all, so the short window is
        // empty on every tick: the six-hour walk then ran every five seconds, which is the
        // cost this pair exists to remove. The last sample is reused for a while first.
        val cached = lastForegroundSample
        if (cached != null && System.currentTimeMillis() - lastForegroundSampleAt < SAMPLE_REUSE_MILLIS) {
            return cached
        }
        // The long walk's answer is cached too. Only the short-window branch filled the
        // cache, so for a child sitting in one game - no events, so the short window is
        // always empty - every five-second tick still ran the six-hour query, which is the
        // cost this pair exists to remove.
        val long = foregroundPackage()
        if (!long.isNullOrBlank()) {
            lastForegroundSample = long
            lastForegroundSampleAt = System.currentTimeMillis()
        }
        return long
    }

    /** The last app this phone saw in front, and when. */
    @Volatile
    private var lastForegroundSample: String? = null

    @Volatile
    private var lastForegroundSampleAt: Long = 0L

    fun foregroundPackage(withinMillis: Long = 6 * 60 * 60 * 1000L): String? {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(now - withinMillis, now) }.getOrNull() ?: return null
        val event = android.app.usage.UsageEvents.Event()
        var foreground: String? = null
        var foregroundAt = 0L
        var background: String? = null
        var backgroundAt = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    if (event.timeStamp >= foregroundAt) {
                        foreground = event.packageName
                        foregroundAt = event.timeStamp
                    }
                }
                android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    if (event.timeStamp >= backgroundAt) {
                        background = event.packageName
                        backgroundAt = event.timeStamp
                    }
                }
            }
        }
        // The app that last came forward is in front unless it has since gone back.
        if (foreground != null && background == foreground && backgroundAt > foregroundAt) return null
        return foreground
    }

    // ---- reading the system's buckets

    /** One system bucket, copied: the manager reuses its own instance. */
    private data class Bucket(val uid: Int, val start: Long, val end: Long, val bytes: Long)

    /**
     * The buckets of one query that lie inside the window.
     *
     * A bucket that begins before the window and ends inside it is the head bucket: it is
     * kept, because the previous day dropped it at its own seam. A bucket that begins at or
     * after the end of the window belongs to the next day. A closed window also drops a
     * bucket that ends after it, unless the caller asks to keep it; an open window, one that
     * ends now, keeps the last bucket because those bytes have already happened.
     */
    private fun insideWindow(
        query: () -> NetworkStats?,
        from: Long,
        to: Long,
        keepTrailing: Boolean = false,
    ): List<Bucket>? = rawBuckets(query)?.let { windowBuckets(it, from, to, keepTrailing) }

    /** Every bucket the query returned, before any window rule. */
    private fun rawBuckets(query: () -> NetworkStats?): List<Bucket>? {
        val stats = runCatching(query).getOrNull() ?: return null
        val out = ArrayList<Bucket>(32)
        try {
            val reusable = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(reusable)
                out += Bucket(
                    uid = reusable.uid,
                    start = reusable.startTimeStamp,
                    end = reusable.endTimeStamp,
                    bytes = reusable.rxBytes + reusable.txBytes,
                )
            }
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { stats.close() }
        }
        return out
    }

    /**
     * The buckets that belong to the window.
     *
     * A bucket that begins before the window and ends inside it is the head bucket and is
     * kept: the previous day dropped it at its own seam. A bucket that begins at or after
     * the end of the window belongs to the next day. A bucket that ends after the window is
     * dropped whether the window is still open or not - tomorrow's head bucket takes it in
     * full, so nothing is lost and nothing is counted twice.
     */
    private fun windowBuckets(
        buckets: List<Bucket>,
        from: Long,
        to: Long,
        keepTrailing: Boolean,
    ): List<Bucket> {
        // No live-window exception: keeping the last bucket of a window that ends now put
        // the pre-midnight part of the straddling bucket in today's row, and tomorrow's
        // head bucket then counted the same bytes again.
        // The rule itself lives in BucketSeam so the seam can be tested without a phone.
        val kept = com.tarek.tekanet.domain.BucketSeam
            .keep(
                spans = buckets.map {
                    com.tarek.tekanet.domain.BucketSeam.Span(it.start, it.end)
                },
                from = from,
                to = to,
                keepTrailing = keepTrailing,
            )
            .toSet()
        return buckets.filter {
            com.tarek.tekanet.domain.BucketSeam.Span(it.start, it.end) in kept
        }
    }

    /**
     * This package's own Wi-Fi bytes over a window, for the guided test's delta reading.
     *
     * Null when the system cannot be read at all: a failed read is not a zero, and the run
     * records that difference rather than reporting an app that used nothing.
     */
    fun bytesForPackage(packageName: String, fromMillis: Long, toMillis: Long): Long? {
        // A block body with try/catch, not runCatching: a return inside an inline lambda of
        // an expression-bodied function does not compile, which is a mistake this tree has
        // already made once.
        return try {
            val stats = context.getSystemService(NetworkStatsManager::class.java)
            if (stats == null) {
                null
            } else {
                val uid = context.packageManager.getApplicationInfo(packageName, 0).uid
                bytesByUid(stats, fromMillis, toMillis, toMillis + 86_400_000L)?.get(uid)
            }
        } catch (error: Throwable) {
            null
        }
    }

    private fun bytesByUid(
        stats: NetworkStatsManager,
        from: Long,
        to: Long,
        windowEnd: Long,
    ): Map<Int, Long>? =
        insideWindow(
            query = { stats.queryDetails(ConnectivityManager.TYPE_WIFI, null, from, to) },
            from = from,
            to = windowEnd,
        )?.groupBy { it.uid }
            ?.mapValues { (_, buckets) -> buckets.sumOf { it.bytes } }

    /**
     * The per-app rows: every package the system reported traffic for, plus the packages a
     * rule is set on, bounded so one document stays small.
     *
     * A uid shared by several packages has its bytes split between them, and the split is
     * exactly even (the remainder, at most a few bytes, goes to the first packages). The
     * system reports the counters per uid, not per package, so there is no measured way to
     * tell which of two packages on one uid spent them. Naming one of them - the one with
     * the most foreground time, which an earlier comment here claimed - would hand it bytes
     * another app spent and make a cap on it fire on someone else's traffic.
     */
    private fun appRows(
        byUid: Map<Int, Long>,
        foreground: Map<String, Long>,
        mustInclude: Set<String>,
    ): List<AppUsage> {
        val ownUid = ownUid()
        val rows = mutableMapOf<String, Long>()
        byUid.forEach { (uid, bytes) ->
            if (uid == ownUid) return@forEach
            if (bytes <= 0L) return@forEach
            val packages = runCatching { context.packageManager.getPackagesForUid(uid) }
                .getOrNull()?.toList().orEmpty()
            if (packages.isEmpty()) return@forEach
            // A uid with one package keeps its bytes whole. A uid shared by several
            // packages is split equally below, because the system reports traffic per uid
            // and nothing finer: the bytes cannot be attributed to one of them, and giving
            // them all to the first would judge that app's cap on traffic another app spent.
            if (packages.size == 1) {
                val only = packages.first()
                rows[only] = (rows[only] ?: 0L) + bytes
            } else {
                // A uid shared by several packages is not one app's traffic. Given whole to
                // one of them, a cap on that app was judged on bytes another app spent, and
                // its row showed a number the parent could not reconcile with anything.
                val share = bytes / packages.size
                var remainder = bytes - share * packages.size
                packages.forEach { pkg ->
                    val extra = if (remainder > 0L) {
                        remainder -= 1L
                        1L
                    } else {
                        0L
                    }
                    rows[pkg] = (rows[pkg] ?: 0L) + share + extra
                }
            }
        }

        // The apps a rule is set on first, then the biggest consumers up to the bound: a
        // capped app must never be the row that got trimmed, or the limit would be judged
        // against a number the parent's screen does not have.
        // The rule-carrying apps are kept whole; the consumer rows have their own bound,
        // added on top. Gating both on one total meant 40 blocked apps filled the list and
        // every other app's bytes vanished, so every cap read zero.
        val keep = LinkedHashSet<String>(mustInclude.take(MAX_APPS))
        var consumers = 0
        // The consumers take what is left of the document's budget, so the rule-carrying
        // rows are never the ones trimmed by the final cap.
        val consumerBudget = (MAX_DAY_APPS - keep.size).coerceAtLeast(0)
        for (entry in rows.entries.sortedByDescending { it.value }) {
            if (consumers >= minOf(MAX_CONSUMERS, consumerBudget)) break
            if (keep.add(entry.key)) consumers++
        }

        return keep.map { packageName ->
            AppUsage(
                packageName = packageName,
                label = catalog.label(packageName),
                category = catalog.category(packageName),
                wifiBytes = rows[packageName] ?: 0L,
                // Mobile data is not this app's business: the family counts Wi-Fi.
                mobileBytes = 0L,
                foregroundMillis = foreground[packageName] ?: 0L,
            )
        }.filter { it.wifiBytes > 0L || it.foregroundMillis > 0L || it.packageName in mustInclude }
            .sortedByDescending { it.totalBytes }
            // The day document carries at most this many apps. The rule-carrying set and
            // the consumer set are bounded separately, so together they could reach 240;
            // past the document cap the whole day's write was refused and swallowed, and
            // the child read as not measured for the rest of the month.
            .take(MAX_DAY_APPS)
    }

    private fun foregroundMillisByPackage(start: Long, end: Long): Map<String, Long> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val stats = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) }
            .getOrDefault(emptyList())
        return stats
            .filter { it.totalTimeInForeground > 0L }
            .groupBy { it.packageName }
            .mapValues { entry -> entry.value.sumOf { it.totalTimeInForeground } }
    }

    private fun ownUid(): Int? = runCatching { context.applicationInfo.uid }.getOrNull()

    private fun startOfToday(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private companion object {
        /** The bound the rules enforce on one day's app list. */
        /** How far back the cheap foreground look reaches before the long walk. */
        const val RECENT_FOREGROUND_MILLIS = 2 * 60 * 1000L
        /** How long the last non-null sample answers for before the long walk runs again. */
        const val SAMPLE_REUSE_MILLIS = 60_000L
        const val MAX_APPS = 200

        /** The cap the day document is allowed to carry, matching the rules. */
        const val MAX_DAY_APPS = 200

        /** How many apps without a rule are kept, on top of the rule-carrying ones. */
        const val MAX_CONSUMERS = 40

        // No slack constant here: the open-window exception it described was removed when a
        // bucket that ends past the window stopped counting, and nothing read it.
    }
}
