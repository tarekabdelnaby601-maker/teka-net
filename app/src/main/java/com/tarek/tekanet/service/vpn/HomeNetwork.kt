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

    /**
     * True when no home network is set, when this is it, or when the name cannot be read:
     * otherwise switching location off would be a way out of every rule.
     */
    fun applies(context: Context, homeSsid: String): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, homeSsid).apply()
        if (homeSsid.isBlank()) return true
        val current = currentSsid(context) ?: return true
        return current == homeSsid.trim()
    }

    /**
     * Keeps the traffic of other Wi-Fi networks apart, so the quota counts the home one only.
     * Android no longer splits its counters by network name, so the live counter is read
     * here and whatever moved since a sample taken away from home is set aside for the day.
     */
    @Synchronized
    fun sample(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val home = wanted(context).trim()
        val now = android.net.TrafficStats.getTotalRxBytes() + android.net.TrafficStats.getTotalTxBytes() -
            android.net.TrafficStats.getMobileRxBytes() - android.net.TrafficStats.getMobileTxBytes()
        val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
        val onWifi = connectivity?.activeNetwork
            ?.let { connectivity.getNetworkCapabilities(it) }
            ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        val ssid = if (onWifi) currentSsid(context) else null
        val away = home.isNotBlank() && ssid != null && ssid != home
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

    @Volatile
    private var appAway: Map<String, Long> = emptyMap()

    /** Each app's bytes without what it used on other Wi-Fi today. */
    fun homeApps(bytes: Map<String, Long>): Map<String, Long> =
        bytes.mapValues { (name, value) -> (value - (appAway[name] ?: 0L)).coerceAtLeast(0L) }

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
        val totals = mutableMapOf<String, Long>()
        bytes.forEach { (name, value) ->
            val mark = if (sameDay) prefs.getLong("appmark_$name", -1L) else -1L
            var total = if (sameDay) prefs.getLong("appaway_$name", 0L) else 0L
            if (mark >= 0L && (away || recent)) total += (value - mark).coerceAtLeast(0L)
            if (away) editor.putLong("appmark_$name", value) else editor.remove("appmark_$name")
            editor.putLong("appaway_$name", total)
            totals[name] = total
        }
        editor.apply()
        appAway = totals
        return homeApps(bytes)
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
