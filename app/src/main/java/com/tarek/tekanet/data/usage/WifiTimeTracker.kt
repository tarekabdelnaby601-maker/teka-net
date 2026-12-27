package com.tarek.tekanet.data.usage

import com.tarek.tekanet.data.local.AppPreferences
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * How long this phone has been on Wi-Fi, counted without a timer.
 *
 * The average speed panel divides bytes by time connected, and that time has to come from
 * somewhere. It comes from the network callback the monitoring service already receives:
 * one timestamp when Wi-Fi arrives, one addition when it leaves. Nothing wakes up on its
 * own, and nothing polls.
 *
 * A stretch that crosses midnight is split across the two days, because a day's number has
 * to be that day's number. If the process is killed, the open stretch is lost (at most the
 * fifteen minutes since the last check); the counter never counts time it cannot vouch for.
 */
@Singleton
class WifiTimeTracker @Inject constructor(
    private val preferences: AppPreferences,
) {
    private val mutex = Mutex()

    private companion object {
        const val SINCE = "wifiSince"
        /** Longest silence still counted as one stretch: two missed 15-minute syncs. */
        const val MAX_GAP_MILLIS = 30L * 60L * 1000L
    }

    /** When the current Wi-Fi stretch began, or 0 when the phone is not on Wi-Fi. */
    @Volatile
    private var connectedSince: Long = 0L

    /**
     * Records the connection state from a caller that is not the service.
     *
     * Only the monitoring service's network callback fed this tracker, and that service
     * never runs on the controller's phone, so the owner's own device pushed zero connected
     * seconds every day and the speed panel dropped it from the period for ever.
     */
    suspend fun noteConnection(
        onWifi: Boolean,
        now: Long = com.tarek.tekanet.core.TrustedClock.now(),
    ) {
        if (onWifi) onConnected(now) else onDisconnected(now)
    }

    suspend fun onConnected(now: Long = com.tarek.tekanet.core.TrustedClock.now()) = mutex.withLock {
        if (connectedSince == 0L) {
            // The process is often killed between two syncs, and a stretch held only in
            // memory started again from zero each time. A recent stamp is picked up.
            val saved = preferences.marker(SINCE)?.toLongOrNull() ?: 0L
            connectedSince = if (saved in 1..now && now - saved <= MAX_GAP_MILLIS) saved else now
        }
        // Saves what has run so far and stamps this instant.
        flushLocked(now)
        preferences.setMarker(SINCE, connectedSince.toString())
    }

    suspend fun onDisconnected(now: Long = com.tarek.tekanet.core.TrustedClock.now()) = mutex.withLock {
        flushLocked(now)
        connectedSince = 0L
        preferences.setMarker(SINCE, "0")
    }

    /** Adds the stretch so far to its days and keeps counting from now. */
    suspend fun flush(now: Long = com.tarek.tekanet.core.TrustedClock.now()) = mutex.withLock {
        flushLocked(now)
    }

    /**
     * Today's connected seconds, including the stretch that is still running.
     *
     * The stored figure never contains the open stretch, so adding it here cannot double
     * count: a flush moves the stretch into the stored figure and re-opens it at the same
     * instant.
     */
    suspend fun secondsToday(now: Long = com.tarek.tekanet.core.TrustedClock.now()): Long {
        val stored = preferences.wifiSeconds(dateKey(now))
        val open = connectedSince
        if (open == 0L || open >= now) return stored
        val from = maxOf(open, startOfDay(now))
        val running = ((now - from) / 1000L).coerceAtLeast(0L)
        return stored + running
    }

    private suspend fun flushLocked(now: Long) {
        var from = connectedSince
        if (from == 0L || from >= now) {
            if (from != 0L) connectedSince = now
            return
        }
        while (from < now) {
            val end = minOf(now, startOfNextDay(from))
            val seconds = (end - from) / 1000L
            preferences.addWifiSeconds(dateKey(from), seconds)
            from = end
        }
        connectedSince = now
        preferences.setMarker(SINCE, now.toString())
    }

    private fun dateKey(millis: Long): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = millis }
        return String.format(
            java.util.Locale.US,
            "%04d-%02d-%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    private fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun startOfNextDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = startOfDay(millis)
        add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis
}
