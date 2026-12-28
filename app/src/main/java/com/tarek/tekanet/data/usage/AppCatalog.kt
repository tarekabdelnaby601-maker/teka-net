package com.tarek.tekanet.data.usage

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.tarek.tekanet.data.model.AppCategory
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App names and categories.
 *
 * Categories come from a curated prefix list rather than a downloaded database, so the
 * app works offline and does not ship a tracking list. Unknown apps land in "other".
 */
@Singleton
class AppCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    // Touched from the UI and from the monitoring service at the same time: a plain
    // mutable map is not safe for that, and a corrupted one would throw inside a lookup.
    private val labels = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val categories = java.util.concurrent.ConcurrentHashMap<String, AppCategory>()

    fun label(packageName: String): String = labels.getOrPut(packageName) {
        runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    fun category(packageName: String): AppCategory = categories.getOrPut(packageName) {
        val pkg = packageName.lowercase()
        when {
            GAMES.any { pkg.contains(it) } -> AppCategory.GAMES
            SOCIAL.any { pkg.contains(it) } -> AppCategory.SOCIAL
            VIDEO.any { pkg.contains(it) } -> AppCategory.VIDEO
            STUDY.any { pkg.contains(it) } -> AppCategory.STUDY
            else -> AppCategory.OTHER
        }
    }

    /** Installed apps the parent may whitelist, most useful first. */
    fun installedApps(): List<InstalledApp> {
        val pm = context.packageManager
        val packages = runCatching {
            pm.getInstalledPackages(0)
        }.getOrDefault(emptyList())

        val launchable = runCatching {
            pm.queryIntentActivities(
                android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER),
                0,
            ).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())

        return packages.mapNotNull { info ->
            val appInfo = info.applicationInfo ?: return@mapNotNull null
            // Not filtered by launcher any more: an app with no icon of its own - a
            // background app, a game installed through another one, a system component with
            // data - could never be blocked, and the parent had no row to set a rule on.
            // The tunnel blocks by package name, so the list only has to be honest.
            val system = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                info.packageName !in launchable
            InstalledApp(
                packageName = info.packageName,
                label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(info.packageName),
                category = category(info.packageName),
                system = system,
            )
        }.sortedWith(compareBy({ it.system }, { it.label }))
    }

    private companion object {
        val GAMES = listOf(
            "game", "supercell", "tencent.ig", "pubg", "minecraft", "roblox", "epicgames",
            "gameloft", "ea.games", "king.candy", "zynga", "unity.",
        )
        val SOCIAL = listOf(
            "facebook", "instagram", "whatsapp", "snapchat", "twitter", "x.android",
            "tiktok", "telegram", "discord", "messenger", "linkedin", "reddit",
        )
        val VIDEO = listOf(
            "youtube", "netflix", "shahid", "spotify", "anghami", "tiktok", "vimeo",
            "twitch", "primevideo", "disney", "osn", "watchit",
        )
        val STUDY = listOf(
            "duolingo", "khan", "coursera", "udemy", "quizlet", "google.classroom",
            "edmodo", "schoology", "notion", "evernote", "todoist",
        )
    }
}

data class InstalledApp(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val system: Boolean,
)
