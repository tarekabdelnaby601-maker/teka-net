package com.tarek.tekanet.service.vpn

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build

/** Whether the rules apply on the Wi-Fi this phone is on now. */
object HomeNetwork {
    private const val PREFS = "home_network"
    private const val KEY = "ssid"
    /** Longer than the 15-minute check, so a normal pause is not taken for a closed app. */
    private const val MAX_GAP_MILLIS = 20 * 60 * 1000L

    /** HOME also when no home network is set. UNKNOWN: the name or router cannot be read. */
    enum class Status { HOME, OTHER, STRANGE_ROUTER, UNKNOWN }

    /** The stored value is the name, then optionally a new line and the router marks. */
    fun name(value: String): String = value.substringBefore('\n').trim()

    fun marks(value: String): List<String> =
        value.substringAfter('\n', "").split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun value(name: String, marks: List<String>): String =
        if (marks.isEmpty()) name.trim() else name.trim() + "\n" + marks.distinct().joinToString(",")

    /**
     * The bands of one router differ in the first or last byte of their address, so only
     * the four in the middle are compared.
     */
    private fun sameRouter(first: String, second: String): Boolean {
        val a = first.lowercase().split(':')
        val b = second.lowercase().split(':')
        return a.size == 6 && b.size == 6 && a.subList(1, 5) == b.subList(1, 5)
    }

    fun status(context: Context, homeSsid: String): Status {
        val home = name(homeSsid)
        if (home.isEmpty()) return Status.HOME
        val current = currentSsid(context) ?: return Status.UNKNOWN
        if (current != home) return Status.OTHER
        val saved = marks(homeSsid)
        if (saved.isEmpty()) return Status.HOME
        val router = currentBssid(context) ?: return Status.UNKNOWN
        return if (saved.any { sameRouter(it, router) }) Status.HOME else Status.STRANGE_ROUTER
    }

    /** True only when this is surely the home network: when in doubt, nothing is enforced. */
    fun applies(context: Context, homeSsid: String): Boolean {
        remember(context, homeSsid)
        return status(context, homeSsid) == Status.HOME
    }

    @Suppress("DEPRECATION")
    fun currentBssid(context: Context): String? = runCatching {
        context.applicationContext.getSystemService(WifiManager::class.java)
            ?.connectionInfo?.bssid
            ?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
    }.getOrNull()

    /**
     * Keeps the traffic of other Wi-Fi networks apart, so the quota counts the home one only.
     * Android no longer splits its counters by network name, so the live counter is read
     * here and whatever moved since a sample taken away from home is set aside for the day.
     */
    @Synchronized
    fun sample(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val home = wanted(context)
        val now = android.net.TrafficStats.getTotalRxBytes() + android.net.TrafficStats.getTotalTxBytes() -
            android.net.TrafficStats.getMobileRxBytes() - android.net.TrafficStats.getMobileTxBytes()
        val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
        val onWifi = connectivity?.activeNetwork
            ?.let { connectivity.getNetworkCapabilities(it) }
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        // Not surely home counts as away: the quota only takes what is certainly home.
        val away = onWifi && status(context, home) != Status.HOME
        val last = prefs.getLong("last", -1L)
        // After a long silence (the app was closed) the growth may well be home traffic,
        // so it is only set aside when the phone is still away now.
        val clock = android.os.SystemClock.elapsedRealtime()
        val gap = clock - prefs.getLong("at", -1L)
        val recent = prefs.contains("at") && gap in 0..MAX_GAP_MILLIS
        val editor = prefs.edit().putLong("last", now).putLong("at", clock).putBoolean("away", away)
        // A counter lower than the last one means the phone restarted: nothing to add.
        if (prefs.getBoolean("away", false) && (away || recent) && last >= 0 && now > last) {
            val key = "away_" + com.tarek.tekanet.core.TrustedClock.dayKey()
            editor.putLong(key, prefs.getLong(key, 0L) + (now - last))
        }
        editor.apply()
    }

    /** Bytes used away from home on a day ("2026-12-26") or over a month ("2026-12"). */
    fun awayBytes(context: Context, period: String): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.entries
            .filter { it.key.startsWith("away_$period") }
            .sumOf { it.value as? Long ?: 0L }

    fun remember(context: Context, homeSsid: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, homeSsid).apply()
    }

    /**
     * The first day stored as home-only. Rows written by older builds hold every network,
     * so the day of the update keeps the old rule and the next one starts clean.
     */
    @Synchronized
    private fun firstHomeDay(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("from", null)?.let { return it }
        val day = com.tarek.tekanet.core.TrustedClock.dayKey(
            com.tarek.tekanet.core.TrustedClock.now() + 86_400_000L,
        )
        prefs.edit().putString("from", day).apply()
        return day
    }

    /** A day's total as it is stored: without other networks from [firstHomeDay] on. */
    fun homeDay(context: Context, day: String, total: Long): Long =
        if (day < firstHomeDay(context)) total
        else (total - awayBytes(context, day)).coerceAtLeast(0L)

    /** What still has to be taken out of older rows, which hold every network. */
    fun legacyAwayBytes(context: Context, period: String): Long {
        val from = firstHomeDay(context)
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.entries
            .filter { it.key.startsWith("away_$period") && it.key.removePrefix("away_") < from }
            .sumOf { it.value as? Long ?: 0L }
    }

    /**
     * Android cannot split an app's counter by network name, so the count is marked while
     * away and the growth since the mark is set aside. Approximate around a switch.
     */
    @Synchronized
    fun markApps(context: Context, bytes: Map<String, Long>): Map<String, Long> {
        sample(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        val day = com.tarek.tekanet.core.TrustedClock.dayKey()
        val sameDay = prefs.getString("appday", "") == day
        if (!sameDay) {
            prefs.all.keys.filter { it.startsWith("appaway_") || it.startsWith("appmark_") }
                .forEach { editor.remove(it) }
            editor.putString("appday", day)
        }
        val away = prefs.getBoolean("away", false)
        val clock = android.os.SystemClock.elapsedRealtime()
        val gap = clock - prefs.getLong("appat", -1L)
        val recent = prefs.contains("appat") && gap in 0..MAX_GAP_MILLIS
        editor.putLong("appat", clock)
        // An app first seen after a count taken away from home moved all its bytes there.
        val wasAway = sameDay && prefs.getBoolean("appwasaway", false)
        editor.putBoolean("appwasaway", away)
        val totals = mutableMapOf<String, Long>()
        bytes.forEach { (name, value) ->
            val mark = when {
                !sameDay -> -1L
                wasAway && !prefs.contains("appaway_$name") -> 0L
                else -> prefs.getLong("appmark_$name", -1L)
            }
            var total = if (sameDay) prefs.getLong("appaway_$name", 0L) else 0L
            if (mark >= 0L && (away || recent)) total += (value - mark).coerceAtLeast(0L)
            if (away) editor.putLong("appmark_$name", value) else editor.remove("appmark_$name")
            editor.putLong("appaway_$name", total)
            totals[name] = total
        }
        editor.apply()
        return bytes.mapValues { (name, value) -> (value - (totals[name] ?: 0L)).coerceAtLeast(0L) }
    }

    fun wanted(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()

    @Suppress("DEPRECATION")
    fun currentSsid(context: Context): String? = runCatching {
        context.applicationContext.getSystemService(WifiManager::class.java)
            ?.connectionInfo?.ssid?.removeSurrounding("\"")
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
    }.getOrNull()

    fun hasFine(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackground(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
}
