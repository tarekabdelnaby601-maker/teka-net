package com.tarek.tekanet.core

import android.os.SystemClock
import java.util.Calendar
import java.util.Locale

/**
 * The clock the app measures with.
 *
 * The day and month keys were taken from the phone's own clock, which the child controls:
 * moving the date forward emptied the month and lifted the quota and the per-app caps, and
 * moving it back overwrote an existing day. A key the phone can move is not a measurement,
 * and enforcement never rides on one.
 *
 * So the newest server time this phone has ever seen is kept, with the monotonic time that
 * elapsed since it arrived, and their sum is the trusted now. The device clock is used only
 * until a server time has been seen at all, and then only as a bound.
 */
object TrustedClock {

    private const val UNTRUSTED_SKEW_MILLIS = 60_000L

    @Volatile
    private var serverMillis: Long = 0L

    @Volatile
    private var elapsedAtServer: Long = 0L

    @Volatile
    private var deviceClockUntrusted: Boolean = false

    /** Newest stored day key, so a clock moved back can never rewrite a day. */
    @Volatile
    private var newestStoredDay: String = ""

    /**
     * Where the newest server time survives a restart.
     *
     * SharedPreferences, not the DataStore the rest of the app uses, and deliberately:
     * this has to be readable synchronously before the first day key is computed. A
     * suspend read would leave the first keys of every process on the phone's own clock,
     * which is the one clock this class exists not to trust.
     */
    private const val STORE = "trusted-clock"
    private const val KEY_SERVER_MILLIS = "serverMillis"
    private const val KEY_NEWEST_DAY = "newestDay"
    private const val KEY_ELAPSED = "elapsedAtServer"
    private const val KEY_BOOT = "bootCount"

    @Volatile
    private var bootCount: Int = -1

    @Volatile
    private var store: android.content.SharedPreferences? = null

    /**
     * Restores the newest server time this phone has ever seen.
     *
     * Called from Application.onCreate, which runs before any activity, service or worker
     * in the process. Without it a restart forgot the seed and went back to the phone's own
     * clock, so a child could restart the app and move the date to lift the quota.
     */
    fun install(context: android.content.Context) {
        val prefs = runCatching {
            context.getSharedPreferences(STORE, android.content.Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        store = prefs
        val saved = prefs.getLong(KEY_SERVER_MILLIS, 0L)
        bootCount = runCatching {
            android.provider.Settings.Global.getInt(
                context.contentResolver,
                android.provider.Settings.Global.BOOT_COUNT,
                -1,
            )
        }.getOrDefault(-1)
        if (saved > serverMillis) {
            val elapsed = prefs.getLong(KEY_ELAPSED, -1L)
            if (bootCount >= 0 && prefs.getInt(KEY_BOOT, -1) == bootCount &&
                elapsed >= 0L && elapsed <= SystemClock.elapsedRealtime()
            ) {
                // Same boot: the monotonic clock still counts the time the process was gone.
                serverMillis = saved
                elapsedAtServer = elapsed
            } else {
                // A different boot, or an anchor that cannot be trusted. The saved time is
                // still a floor: dropping it handed the clock back to the phone, so a
                // reboot followed by a date moved forward changed the month key and lifted
                // the quota - the exact hole this class exists to close. The monotonic clock
                // restarted with the boot, so a fresh anchor is the only honest one.
                serverMillis = saved
                elapsedAtServer = SystemClock.elapsedRealtime()
            }
        }
        val day = prefs.getString(KEY_NEWEST_DAY, null)
        if (!day.isNullOrBlank() && day > newestStoredDay) {
            // Dropped when it is ahead of the trusted day: the same future-date floor the
            // note above refuses would otherwise survive a restart.
            newestStoredDay = if (serverMillis > 0L && day > rawDayKey(now())) "" else day
        }
    }

    private fun persist() {
        val prefs = store ?: return
        runCatching {
            val editor = prefs.edit().putString(KEY_NEWEST_DAY, newestStoredDay)
            // With no server time yet, keep the saved anchor: it guards against a rolled-back clock.
            if (serverMillis > 0L) {
                editor.putLong(KEY_SERVER_MILLIS, serverMillis)
                    .putLong(KEY_ELAPSED, elapsedAtServer)
                    .putInt(KEY_BOOT, bootCount)
            }
            editor.apply()
        }
    }

    /** Called with any server time the app has seen, in epoch millis. */
    /**
     * Adopts a timestamp that came from a document, which is not necessarily now.
     *
     * A pairing code's createdAt can be minutes old and a device's lastSeenAt can be a whole
     * sync period old, so adopting one as the current time on a phone that has no trusted
     * time yet starts now() behind: a join at 00:05 filed its first row under yesterday.
     * Only a stamp close enough to the device clock to be the current time is adopted; an
     * older one is treated as a floor, and observeServerTime already refuses to move back.
     */
    fun observeServerStamp(millis: Long, toleranceMillis: Long = 90_000L) {
        if (millis <= 0L) return
        val device = System.currentTimeMillis()
        if (serverMillis <= 0L && kotlin.math.abs(device - millis) > toleranceMillis) return
        observeServerTime(millis)
    }

    fun observeServerTime(millis: Long) {
        if (millis <= 0L) return
        val device = System.currentTimeMillis()
        if (serverMillis > 0L && millis < serverMillis) {
            // Older than what we already hold: keep the newest.
        } else {
            serverMillis = millis
            elapsedAtServer = SystemClock.elapsedRealtime()
            // A day recorded before this answer could be a future date the phone was moved
            // to. Once the real time is known it is not a measurement, and the floor goes.
            if (newestStoredDay.isNotBlank() && newestStoredDay > rawDayKey(now())) {
                newestStoredDay = ""
            }
            persist()
        }
        deviceClockUntrusted = kotlin.math.abs(device - now()) > UNTRUSTED_SKEW_MILLIS
    }

    /**
     * The newest day this phone has stored for itself, as a key.
     *
     * The floor may hold a day back, never a day forward. Before the first server answer the
     * phone's own date is all there is, and a child who moved it forward wrote a row under
     * that future key: from then on dayKey() and monthKey() returned it even though now() was
     * right, the real month got no rows, the quota never fired and the parent saw that child
     * at zero all month.
     */
    fun noteStoredDay(key: String) {
        if (key.isBlank() || key <= newestStoredDay) return
        if (serverMillis > 0L && key > rawDayKey(now())) return
        newestStoredDay = key
        persist()
    }

    /**
     * Trusted now, in epoch millis.
     *
     * Once a server time has been seen, the device clock is not consulted at all: the
     * answer is that server time plus the monotonic time since it arrived. Moving the phone's
     * date forward or back therefore changes nothing, which is the whole point of this class.
     * Before any server time has been seen the device clock is the only thing there is, and
     * the keys it produces are provisional.
     */
    fun now(): Long {
        if (serverMillis <= 0L) return System.currentTimeMillis()
        return serverMillis + (SystemClock.elapsedRealtime() - elapsedAtServer)
    }

    /** The key for one instant, with no floor applied. */
    /**
     * The day an instant falls on, without the floor.
     *
     * For a row that is being written for a window the caller already knows: the floored
     * [dayKey] answers "today" for any instant on or before the newest stored day, which is
     * how a read of yesterday was dated today.
     */
    fun rawDayKeyOf(nowMillis: Long): String = rawDayKey(nowMillis)

    /** Drops the floor. A table with no rows has no newest stored day to protect. */
    fun clearFloor() {
        if (newestStoredDay.isBlank()) return
        newestStoredDay = ""
        persist()
    }

    private fun rawDayKey(nowMillis: Long): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    /** "2026-12-23" from the trusted now, never earlier than the newest stored day. */
    fun dayKey(nowMillis: Long = now()): String {
        val key = rawDayKey(nowMillis)
        // A clock moved back must not rewrite a day that is already stored.
        return if (newestStoredDay.isNotBlank() && key < newestStoredDay) newestStoredDay else key
    }

    /** "2026-12" from the same trusted now. */
    fun monthKey(nowMillis: Long = now()): String = dayKey(nowMillis).take(7)
}
