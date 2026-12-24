package com.tarek.tekanet.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tarek.tekanet.ui.child.ChildAppDetailScreen
import com.tarek.tekanet.ui.child.ChildAppsScreen
import com.tarek.tekanet.ui.child.ChildHomeScreen
import com.tarek.tekanet.ui.child.ChildPermissionsPage
import com.tarek.tekanet.ui.join.JoinFamilyScreen
import com.tarek.tekanet.ui.onboarding.CreateFamilyScreen
import com.tarek.tekanet.ui.onboarding.GateDestination
import com.tarek.tekanet.ui.onboarding.GateScreen
import com.tarek.tekanet.ui.onboarding.OnboardingScreen
import com.tarek.tekanet.ui.pairing.PairingScreen
import com.tarek.tekanet.ui.parent.AppDetailScreen
import com.tarek.tekanet.ui.parent.DeviceAppsScreen
import com.tarek.tekanet.ui.parent.DeviceHubScreen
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
import com.tarek.tekanet.ui.onboarding.AccountScreen
import com.tarek.tekanet.ui.selfcheck.SelfTestScreen
import com.tarek.tekanet.ui.features.PerFeatureScreen
import com.tarek.tekanet.ui.settings.SettingsScreen

object Routes {
    const val GATE = "gate"
    const val ONBOARDING = "onboarding"
    const val CREATE_FAMILY = "create_family"
    const val PAIRING = "pairing"
    const val JOIN = "join"
    const val PARENT_LOCK = "parent_lock"
    const val PARENT_HOME = "parent_home"
    const val CHILD_HOME = "child_home"
    const val CHILD_PERMISSIONS = "child/permissions"
    const val CHILD_APPS = "child/apps"
    const val CHILD_APP_DETAIL = "child/apps/{packageName}"

    fun childApp(packageName: String) = "child/apps/${android.net.Uri.encode(packageName)}"
    const val REPORT = "report"
    const val SPEED_PANEL = "speed_panel"
    const val SUMMARY = "summary"
    const val ACCOUNT = "account"
    const val SELF_TEST = "self_test"
    const val SETTINGS = "settings"
    const val FEATURES_SELF = "features_self"

    /**
     * The account step, with or without the way past it.
     *
     * A parent phone with no address is sent here at launch and cannot leave, which left a
     * phone with no network stuck on this screen with its own dashboard unreachable. The
     * gate opens it with [account] and defer=true, which shows "later"; every other caller
     * uses [ACCOUNT] and gets no way past.
     */
    const val ACCOUNT_PATTERN = "account?defer={defer}"

    fun account(defer: Boolean) = "account?defer=$defer"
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
 * Routes that only exist behind the parent's code.
 *
 * Used by the re-lock below: the child's screens and the onboarding flow must never be
 * taken to the parent lock, and a child phone never unlocks anything.
 */
private val PARENT_ROUTES = setOf(
    Routes.PARENT_HOME,
    Routes.PARENT_LOCK,
    // The account screen is behind the parent's code too: left out, a parent who paused on
    // it came back unlocked and Back popped to a usable dashboard with no code asked.
    Routes.ACCOUNT,
    Routes.PAIRING,
    Routes.REPORT,
    Routes.SPEED_PANEL,
    Routes.PACKAGE,
    Routes.SUMMARY,
    // The settings panel is behind the code too: it holds the way to wipe this phone's
    // pairing, and a phone left on it must not come back unlocked.
    Routes.SETTINGS,
    Routes.FEATURES_SELF,
)

private fun isParentRoute(route: String?): Boolean {
    if (route == null) return false
    // The account destination is declared with an optional argument, so its route is the
    // pattern, not the constant: matched by constant only, it dropped out of the re-lock
    // set and a parent who paused on it came back to a usable dashboard.
    if (route.startsWith(Routes.ACCOUNT)) return true
    if (route in PARENT_ROUTES) return true
    return route.startsWith("device/") || route.startsWith("features/")
}

@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    pendingRoute: String? = null,
    // Called once the route has been pushed, so the same screen is not opened again every
    // time the gate re-emits and the parent is let back in.
    onRouteConsumed: () -> Unit = {},
    parentUnlocked: Boolean = true,
) {
    // The dashboard re-locks itself the moment the parent's phone leaves the app, wherever
    // in it the phone was left. Without this the flag dropped in onPause and nothing read
    // it: the gate had already been popped, so the code was only asked again after the
    // process died.
    // A weekly-report notification tapped while the app is open and unlocked: the gate had
    // already been popped, so the route was stored and never navigated, then fired later on
    // the next lock.
    LaunchedEffect(pendingRoute, parentUnlocked) {
        val route = navController.currentDestination?.route
        // Any parent screen, not only the dashboard: tapping the report notification while on
        // the package or a device page did nothing, and the report appeared after the next
        // unlock instead.
        if (pendingRoute != null &&
            parentUnlocked &&
            isParentRoute(route) &&
            route != Routes.PARENT_LOCK &&
            route != pendingRoute
        ) {
            navController.navigate(pendingRoute)
            onRouteConsumed()
        }
    }

    LaunchedEffect(parentUnlocked) {
        val route = navController.currentDestination?.route
        if (!parentUnlocked && isParentRoute(route) && route != Routes.PARENT_LOCK) {
            navController.navigate(Routes.PARENT_LOCK) {
                // Everything, not just the dashboard: back from the lock must leave the
                // app, not land on a screen the parent had not unlocked again.
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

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
                    GateDestination.Onboarding -> Routes.ONBOARDING
                    GateDestination.Account -> Routes.account(defer = true)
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

        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onCreateFamily = { navController.navigate(Routes.CREATE_FAMILY) },
                onJoinFamily = { navController.navigate(Routes.JOIN) },
                onSignIn = { navController.navigate(Routes.ACCOUNT) },
            )
        }

        composable(Routes.CREATE_FAMILY) {
            CreateFamilyScreen(
                onBack = { navController.popBackStack() },
                onCreated = {
                    // The account step comes before the pairing screen, not later: the
                    // family was just created under an anonymous uid, and linking an email
                    // to it now is what makes it recoverable at all. Skipping it and
                    // asking on the next launch is how a parent ends up with a family
                    // nobody can sign back into.
                    navController.navigate(Routes.ACCOUNT) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
            )
        }

        composable(
            route = Routes.ACCOUNT_PATTERN,
            arguments = listOf(
                navArgument("defer") {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { entry ->
            AccountScreen(
                onOpenSelfTest = { navController.navigate(Routes.SELF_TEST) },
                // The way past is offered only when the gate sent the parent here. Opened
                // from the dashboard there is a Back, and leaving the account would be a
                // way out of the step that keeps the family recoverable.
                onDefer = if (entry.arguments?.getBoolean("defer") == true) {
                    {
                        navController.navigate(Routes.PARENT_LOCK) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                    }
                } else {
                    null
                },
                onDone = { hasFamily, startFamily ->
                    when {
                        // First, not last: the signed-in account owns no family, and the
                        // family this phone had belonged to the anonymous uid that sign-in
                        // just replaced. Sending it to PARENT_HOME opened a dashboard whose
                        // every read fails with PERMISSION_DENIED and had no way out.
                        startFamily -> navController.navigate(Routes.CREATE_FAMILY) {
                            popUpTo(Routes.GATE) { inclusive = true }
                        }
                        hasFamily -> navController.navigate(Routes.PARENT_HOME) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                        // Signed in with an account that owns no family: this phone starts
                        // one. It used to go to the pairing screen, which needs a parent
                        // session and a family, so it showed only the generic error with no
                        // code and no way back - a dead end on a first run.
                        else -> navController.navigate(Routes.CREATE_FAMILY) {
                            popUpTo(Routes.GATE) { inclusive = true }
                        }
                    }
                },
            )
        }

        composable(Routes.SELF_TEST) {
            SelfTestScreen(
                onBack = { navController.popBackStack() },
                // The general settings card opens the place each value is set. A row whose
                // screen does not exist yet is drawn as plain text, not as a dead tap.
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
                onOpenFeatures = { navController.navigate(Routes.FEATURES_SELF) },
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
                onBack = { navController.popBackStack() },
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
                // The only way to repair a mistyped address: change-email exists on the
                // account screen, and the dashboard had no route to it.
                onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
            )
        }

        composable(
            route = Routes.DEVICE_DETAIL,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType }),
        ) { entry ->
            val deviceId = entry.arguments?.getString("deviceId").orEmpty()
            DeviceHubScreen(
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
            ReportScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SPEED_PANEL) {
            SpeedPanelScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SUMMARY) {
            SummaryScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.PACKAGE) {
            PackageScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.CHILD_HOME) {
            ChildHomeScreen(
                onOpenApps = { navController.navigate(Routes.CHILD_APPS) },
                onOpenPermissions = { navController.navigate(Routes.CHILD_PERMISSIONS) },
                onOpenSelfTest = { navController.navigate(Routes.SELF_TEST) },
            )
        }

        composable(Routes.CHILD_PERMISSIONS) {
            ChildPermissionsPage(onBack = { navController.popBackStack() })
        }

        composable(Routes.CHILD_APPS) {
            ChildAppsScreen(
                onBack = { navController.popBackStack() },
                onOpenApp = { packageName -> navController.navigate(Routes.childApp(packageName)) },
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
