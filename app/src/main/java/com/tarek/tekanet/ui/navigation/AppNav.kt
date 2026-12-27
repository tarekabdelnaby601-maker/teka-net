package com.tarek.tekanet.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tarek.tekanet.ui.theme.LocalPalette
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tarek.tekanet.ui.child.ChildAppDetailScreen
import com.tarek.tekanet.ui.child.ChildAppsScreen
import com.tarek.tekanet.ui.child.ChildHomeScreen
import com.tarek.tekanet.ui.child.ChildPermissionsPage
import com.tarek.tekanet.ui.child.UsagePanelScreen
import com.tarek.tekanet.ui.join.JoinFamilyScreen
import com.tarek.tekanet.ui.onboarding.CreateFamilyScreen
import com.tarek.tekanet.ui.onboarding.GateDestination
import com.tarek.tekanet.ui.onboarding.GateScreen
import com.tarek.tekanet.ui.pairing.PairingScreen
import com.tarek.tekanet.ui.parent.AppDetailScreen
import com.tarek.tekanet.ui.parent.DeviceAppsScreen
import com.tarek.tekanet.ui.parent.ChildDetailScreen
import com.tarek.tekanet.ui.parent.ControlCodeScreen
import com.tarek.tekanet.ui.parent.UpdateScreen
import com.tarek.tekanet.ui.parent.DeviceSection
import com.tarek.tekanet.ui.parent.DeviceSectionScreen
import com.tarek.tekanet.ui.parent.DeviceStatsScreen
import com.tarek.tekanet.ui.parent.FeatureControlScreen
import com.tarek.tekanet.ui.parent.PackageScreen
import com.tarek.tekanet.ui.parent.ParentHomeScreen
import com.tarek.tekanet.ui.parent.ParentLockScreen
import com.tarek.tekanet.ui.parent.ReportScreen
import com.tarek.tekanet.ui.parent.SpeedPanelScreen
import com.tarek.tekanet.ui.parent.SummaryScreen
import com.tarek.tekanet.ui.selfcheck.SelfTestScreen
import com.tarek.tekanet.ui.features.PerFeatureScreen
import com.tarek.tekanet.ui.settings.SettingsScreen

object Routes {
    const val GATE = "gate"
    const val CREATE_FAMILY = "create_family"
    const val PAIRING = "pairing"
    const val JOIN = "join"
    const val PARENT_LOCK = "parent_lock"
    const val PARENT_HOME = "parent_home"
    const val CHILD_HOME = "child_home"
    const val CHILD_PERMISSIONS = "child/permissions"
    const val CHILD_APPS = "child/apps"
    const val CHILD_USAGE = "child/usage"
    const val CHILD_SETTINGS = "child/settings"
    const val CHILD_APP_DETAIL = "child/apps/{packageName}"

    fun childApp(packageName: String) = "child/apps/${android.net.Uri.encode(packageName)}"
    const val REPORT = "report"
    const val SPEED_PANEL = "speed_panel"
    const val SUMMARY = "summary"
    const val SELF_TEST = "self_test"
    const val CONTROL_CODE = "control_code"
    const val UPDATE = "update"
    const val SETTINGS = "settings"
    const val FEATURES_SELF = "features_self"

    const val PACKAGE = "package"
    const val DEVICE_DETAIL = "device/{deviceId}"
    const val DEVICE_STATS = "device/{deviceId}/stats"
    const val DEVICE_SECTION = "device/{deviceId}/section/{section}"
    const val DEVICE_APPS = "device/{deviceId}/apps"
    const val APP_DETAIL = "device/{deviceId}/app/{packageName}"
    const val FEATURES = "features/{deviceId}"

    fun deviceDetail(deviceId: String) = "device/$deviceId"
    fun deviceStats(deviceId: String) = "device/$deviceId/stats"
    fun deviceSection(deviceId: String, section: DeviceSection) = "device/$deviceId/section/${section.key}"
    fun deviceApps(deviceId: String) = "device/$deviceId/apps"
    fun appDetail(deviceId: String, packageName: String) =
        "device/$deviceId/app/${android.net.Uri.encode(packageName)}"
    fun features(deviceId: String) = "features/$deviceId"
}

/**
 * Whether a screen belongs to the parent's side, and so re-locks when the phone leaves.
 *
 * On a parent phone that is every screen except the lock itself: the old answer was a
 * hand-written list, and a screen added later was open until someone remembered to add
 * it. The self test was one. On a child phone nothing here is behind a code.
 */
private fun locksWithCode(route: String?, parentSession: Boolean): Boolean {
    if (!parentSession) return false
    if (route == null) return false
    return route != Routes.PARENT_LOCK && route != Routes.GATE
}

@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    pendingRoute: String? = null,
    // Called once the route has been pushed, so the same screen is not opened again every
    // time the gate re-emits and the parent is let back in.
    onRouteConsumed: () -> Unit = {},
    parentUnlocked: Boolean = true,
    /** True when this phone holds the parent's role: every screen of it is behind the code. */
    parentSession: Boolean = false,
    /** False when no code is set: the dashboard is open and leaving the app must not lock it. */
    codeSet: Boolean = true,
) {
    // The dashboard re-locks itself the moment the parent's phone leaves the app, wherever
    // in it the phone was left. Without this the flag dropped in onPause and nothing read
    // it: the gate had already been popped, so the code was only asked again after the
    // process died.
    // A weekly-report notification tapped while the app is open and unlocked: the gate had
    // already been popped, so the route was stored and never navigated, then fired later on
    // the next lock.
    LaunchedEffect(pendingRoute, parentUnlocked, parentSession) {
        val route = navController.currentDestination?.route
        // Any parent screen, not only the dashboard: tapping the report notification while on
        // the package or a device page did nothing, and the report appeared after the next
        // unlock instead.
        if (pendingRoute != null &&
            parentUnlocked &&
            locksWithCode(route, parentSession) &&
            route != pendingRoute
        ) {
            navController.navigate(pendingRoute)
            onRouteConsumed()
        }
    }

    LaunchedEffect(parentUnlocked, parentSession, codeSet) {
        val route = navController.currentDestination?.route
        if (!parentUnlocked && codeSet && locksWithCode(route, parentSession)) {
            navController.navigate(Routes.PARENT_LOCK) {
                // Everything, not just the dashboard: back from the lock must leave the
                // app, not land on a screen the parent had not unlocked again.
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    // The child's grants are asked for by the child home itself, not by an overlay here.
    // The overlay locked a phone that had been removed from its family out of the one card
    // that says so: an orphaned phone still has a session, so it still counted as a child
    // with missing grants, and the re-pair screen behind the overlay was unreachable.
    NavHost(
        navController = navController,
        startDestination = Routes.GATE,
        // Depth, not a flat crossfade: the new screen slides in over the old one, which
        // drifts the other way and fades.
        enterTransition = {
            slideInHorizontally(animationSpec = tween(280)) { it / 6 } + fadeIn(tween(240))
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = tween(220)) { -it / 10 } + fadeOut(tween(180))
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = tween(280)) { -it / 6 } + fadeIn(tween(240))
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = tween(220)) { it / 10 } + fadeOut(tween(180))
        },
    ) {

        composable(Routes.GATE) {
            GateScreen(onResolved = { destination ->
                val route = when (destination) {
                    // First run lands on the code entry, not on a menu: a child's phone
                    // has one job on its first open, and it is typing the code.
                    GateDestination.Onboarding -> Routes.JOIN
                    GateDestination.ParentLock -> Routes.PARENT_LOCK
                    GateDestination.ParentHome -> Routes.PARENT_HOME
                    GateDestination.ChildHome -> Routes.CHILD_HOME
                    GateDestination.Loading -> null
                }
                if (route != null) {
                    navController.navigate(route) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                    // A notification can ask for a specific screen (the weekly report),
                    // but only once the parent is really inside. Pushed after the lock, a
                    // weekly report opened the children's data with no code asked.
                    if (pendingRoute != null && destination == GateDestination.ParentHome) {
                        navController.navigate(pendingRoute)
                        onRouteConsumed()
                    }
                }
            })
        }

        composable(Routes.CREATE_FAMILY) {
            CreateFamilyScreen(
                onBack = { navController.popBackStack() },
                onCreated = {
                    // Straight to the dashboard, no account step in between: he does not
                    // want the email page at the start of anything. Adding the address is a
                    // card in settings, and the dashboard's own "add device" is what pairs
                    // the first phone.
                    navController.navigate(Routes.PARENT_HOME) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.CONTROL_CODE) {
            ControlCodeScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.UPDATE) {
            UpdateScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SELF_TEST) {
            SelfTestScreen(
                onBack = { navController.popBackStack() },
                // The parent's panels are offered only to the parent's phone. The self test
                // is reachable from the child's settings too, and a row that opens the
                // parent's panel there is a way into the role reset on the wrong phone.
                onOpenSettings = if (parentSession) {
                    { navController.navigate(Routes.SETTINGS) }
                } else {
                    null
                },
                // The email card lives in settings now, so a row about the account opens
                // the panel it is set in rather than a screen of its own.
                onOpenAccount = if (parentSession) {
                    { navController.navigate(Routes.SETTINGS) }
                } else {
                    null
                },
                onOpenFeatures = if (parentSession) {
                    { navController.navigate(Routes.FEATURES_SELF) }
                } else {
                    null
                },
            )
        }

        composable(Routes.FEATURES_SELF) {
            PerFeatureScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenDiagnostics = { navController.navigate(Routes.SELF_TEST) },
                // The per-feature switches screen lands here in the next batch; until it
                // exists the row is not offered, rather than opening nothing.
                onOpenFeatures = { navController.navigate(Routes.FEATURES_SELF) },
            )
        }

        composable(Routes.PAIRING) {
            PairingScreen(
                onDone = {
                    navController.navigate(Routes.PARENT_HOME) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
                // A session that is not a parent cannot make a code. The screen offers this
                // instead of leaving the error as the only thing on it.
                onStartFamily = {
                    navController.navigate(Routes.CREATE_FAMILY) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.JOIN) {
            JoinFamilyScreen(
                onBack = null,
                onCreateFamily = { navController.navigate(Routes.CREATE_FAMILY) },
                onJoined = {
                    navController.navigate(Routes.CHILD_HOME) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.PARENT_LOCK) {
            ParentLockScreen(
                onUnlocked = {
                    navController.navigate(Routes.PARENT_HOME) {
                        popUpTo(Routes.PARENT_LOCK) { inclusive = true }
                    }
                    // The pending route is pushed here too. On a phone with a code the gate
                    // resolves to the lock, so a tapped weekly report was never pushed and
                    // never consumed: the parent typed the code and landed on the dashboard.
                    pendingRoute?.let { route ->
                        navController.navigate(route)
                        onRouteConsumed()
                    }
                },
            )
        }

        composable(Routes.PARENT_HOME) {
            ParentHomeScreen(
                onSwitchSide = {
                    navController.navigate(Routes.GATE) { popUpTo(navController.graph.id) { inclusive = true } }
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onAddDevice = { navController.navigate(Routes.PAIRING) },
                onLock = {
                    navController.navigate(Routes.PARENT_LOCK) {
                        popUpTo(Routes.PARENT_HOME) { inclusive = true }
                    }
                },
                onOpenDevice = { deviceId -> navController.navigate(Routes.deviceDetail(deviceId)) },
                onOpenFeatures = { deviceId -> navController.navigate(Routes.features(deviceId)) },
                onOpenReport = { navController.navigate(Routes.REPORT) },
                onOpenSpeedPanel = { navController.navigate(Routes.SPEED_PANEL) },
                onOpenSummary = { navController.navigate(Routes.SUMMARY) },
                onOpenPackage = { navController.navigate(Routes.PACKAGE) },
                onOpenSelfTest = { navController.navigate(Routes.SELF_TEST) },
                onOpenControlCode = { navController.navigate(Routes.CONTROL_CODE) },
                onOpenUpdate = { navController.navigate(Routes.UPDATE) },
                // The only way to repair a mistyped address: change-email exists on the
                // account screen, and the dashboard had no route to it.
                // The email card lives in settings now, so a row about the account opens
                // the panel it is set in rather than a screen of its own.
                            )
        }

        composable(
            route = Routes.DEVICE_DETAIL,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) { entry ->
            val deviceId = entry.arguments?.getString("deviceId").orEmpty()
            ChildDetailScreen(
                onBack = { navController.popBackStack() },
                onOpenStats = { navController.navigate(Routes.deviceStats(deviceId)) },
                onOpenSection = { section -> navController.navigate(Routes.deviceSection(deviceId, section)) },
                onOpenApps = { navController.navigate(Routes.deviceApps(deviceId)) },
            )
        }

        composable(
            route = Routes.DEVICE_STATS,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) {
            DeviceStatsScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.DEVICE_SECTION,
            arguments = listOf(
                navArgument("deviceId") { type = NavType.StringType },
                navArgument("section") { type = NavType.StringType },
            ),
        ) {
            DeviceSectionScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.DEVICE_APPS,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) { entry ->
            val deviceId = entry.arguments?.getString("deviceId").orEmpty()
            DeviceAppsScreen(
                onBack = { navController.popBackStack() },
                onOpenApp = { packageName -> navController.navigate(Routes.appDetail(deviceId, packageName)) },
            )
        }

        composable(
            route = Routes.APP_DETAIL,
            arguments = listOf(
                navArgument("deviceId") { type = NavType.StringType },
                navArgument("packageName") { type = NavType.StringType },
            ),
        ) {
            AppDetailScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.FEATURES,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) {
            FeatureControlScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.REPORT) {
            com.tarek.tekanet.ui.parent.ReportsHub(start = 0, onBack = { navController.popBackStack() })
        }

        composable(Routes.SPEED_PANEL) {
            com.tarek.tekanet.ui.parent.ReportsHub(start = 2, onBack = { navController.popBackStack() })
        }

        composable(Routes.SUMMARY) {
            com.tarek.tekanet.ui.parent.ReportsHub(start = 1, onBack = { navController.popBackStack() })
        }

        composable(Routes.PACKAGE) {
            PackageScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.CHILD_HOME) {
            ChildHomeScreen(
                onSwitchSide = {
                    navController.navigate(Routes.GATE) { popUpTo(navController.graph.id) { inclusive = true } }
                },
                onJoinFamily = {
                    navController.navigate(Routes.JOIN) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
                onOpenApps = { navController.navigate(Routes.CHILD_APPS) },
                onOpenPermissions = { navController.navigate(Routes.CHILD_PERMISSIONS) },
                onOpenSettings = { navController.navigate(Routes.CHILD_SETTINGS) },
                onOpenUsage = { navController.navigate(Routes.CHILD_USAGE) },
            )
        }

        composable(Routes.CHILD_SETTINGS) {
            com.tarek.tekanet.ui.child.ChildSettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenPermissions = { navController.navigate(Routes.CHILD_PERMISSIONS) },
                onOpenSelfTest = { navController.navigate(Routes.SELF_TEST) },
                onOpenApps = {
                    navController.navigate(Routes.CHILD_APPS) { popUpTo(Routes.CHILD_HOME) }
                },
                onHome = { navController.popBackStack(Routes.CHILD_HOME, inclusive = false) },
                versionName = com.tarek.tekanet.BuildConfig.VERSION_NAME,
            )
        }

        composable(Routes.CHILD_PERMISSIONS) {
            ChildPermissionsPage(onBack = { navController.popBackStack() })
        }

        composable(Routes.CHILD_USAGE) {
            UsagePanelScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.CHILD_APPS) {
            ChildAppsScreen(
                onBack = { navController.popBackStack() },
                onOpenApp = { packageName -> navController.navigate(Routes.childApp(packageName)) },
                onOpenSettings = {
                    navController.navigate(Routes.CHILD_SETTINGS) { popUpTo(Routes.CHILD_HOME) }
                },
                onHome = { navController.popBackStack(Routes.CHILD_HOME, inclusive = false) },
            )
        }

        composable(
            route = Routes.CHILD_APP_DETAIL,
            arguments = listOf(navArgument("packageName") { type = NavType.StringType }),
        ) {
            ChildAppDetailScreen(onBack = { navController.popBackStack() })
        }
    }
}
