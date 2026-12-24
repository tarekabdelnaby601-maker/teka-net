package com.tarek.tekanet.data.usage

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The three permissions this app needs, and whether the phone currently grants them.
 *
 * None of them are granted at install time: usage access and the battery exemption are
 * asked for on the child screen, and notifications are asked for once.
 */
@Singleton
class DevicePermissions @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun usageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun batteryOptimizationIntent(): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Where to send a phone whose battery screen is not the standard one.
     *
     * There is no API for this: each manufacturer ships its own activity, and the one
     * that exists on one phone throws ActivityNotFoundException on the next. So the list
     * is tried in order, each attempt guarded, and a miss falls through to the next -
     * ending at the app's own settings page and the system settings page, which exist
     * everywhere. Nothing here is assumed to work; it is tried.
     */
    private fun autostartCandidates(): List<Intent> {
        val components = listOf(
            // Xiaomi / Redmi / POCO
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
            // Huawei
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.optimize.process.ProtectActivity",
            ),
            // Honor, which forked Huawei's manager
            ComponentName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
            // Oppo / Realme
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            ),
            ComponentName(
                "com.oppo.safe",
                "com.oppo.safe.permission.startup.StartupAppListActivity",
            ),
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.startupapp.StartupAppListActivity",
            ),
            // Vivo / iQOO
            ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            ),
            ComponentName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            ),
            // Samsung
            ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity",
            ),
            ComponentName(
                "com.samsung.android.sm",
                "com.samsung.android.sm.ui.battery.BatteryActivity",
            ),
            // OnePlus
            ComponentName(
                "com.oneplus.security",
                "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
            ),
            // Asus
            ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.MainActivity"),
            // Meizu
            ComponentName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"),
            ComponentName("com.meizu.safe", "com.meizu.safe.powerui.PowerAppPermissionActivity"),
            // Letv
            ComponentName(
                "com.letv.android.letvsafe",
                "com.letv.android.letvsafe.AutobootManageActivity",
            ),
        )
        val oem = components.map { component ->
            Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // Then the pages every Android has: this app's own, and the system's.
        return oem + listOf(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /**
     * Opens whichever battery screen this phone actually has.
     *
     * The standard dialog first, then the manufacturer's autostart screen, then this app's
     * own settings page, then the system settings. Every caller goes through here, so the
     * page a person is sent to in order to fix permissions cannot be the one that does
     * nothing.
     */
    fun openBatterySettings(host: Context) {
        if (runCatching { host.startActivity(batteryOptimizationIntent()) }.isSuccess) return
        openFirstAvailable(host, autostartCandidates())
    }

    /** The same chain, for the "keep it running after a reboot" explanation. */
    fun openAutostartSettings(host: Context) {
        openFirstAvailable(host, autostartCandidates())
    }

    private fun openFirstAvailable(host: Context, intents: List<Intent>) {
        for (intent in intents) {
            if (runCatching { host.startActivity(intent) }.isSuccess) return
        }
    }

    /**
     * The system's own VPN screen, where "always-on VPN" is one switch.
     *
     * Not a permission: that switch is what brings the cut back by itself after a reboot,
     * without this app running at all, so the child page has to be able to reach it.
     */
    /**
     * Whether Android has been told to keep this app's VPN on, or null when it cannot be
     * read on this phone.
     *
     * There is no public API for this: the setting moved from Settings.Secure to
     * DeviceConfig on Android 10, so on many phones the honest answer is "cannot tell",
     * and the page says that instead of guessing. A value equal to this package is on; any
     * other value is off.
     */
    fun alwaysOnVpn(): Boolean? = runCatching {
        val value = Settings.Secure.getString(context.contentResolver, "always_on_vpn_app")
        // Readable and absent is off. Only a read that throws is unknown: the old null
        // branch made a phone with the setting simply unset read as "cannot tell".
        value != null && value == context.packageName
    }.getOrNull()

    fun vpnSettingsIntent(): Intent =
        Intent(Settings.ACTION_VPN_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun notificationsIntent(): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * True while the phone's active connection is Wi-Fi.
     *
     * Everything this app does is tied to Wi-Fi, so this single answer decides whether a
     * cut is in force at all: off Wi-Fi the tunnel is down and nothing is being enforced.
     */
    fun isOnWifi(): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val network = manager.activeNetwork ?: return@runCatching false
        manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrDefault(false)

    fun notificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()
}
