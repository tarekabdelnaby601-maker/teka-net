package com.tarek.tekanet.ui.child

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import com.tarek.tekanet.domain.enforcedBlocks
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.ChildBlockRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.data.usage.AppCatalog
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.data.usage.AppIconRenderer
import com.tarek.tekanet.data.usage.InstalledApp
import com.tarek.tekanet.data.usage.UsageCollector
import com.tarek.tekanet.domain.AppBlockState
import com.tarek.tekanet.service.vpn.VpnController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import com.tarek.tekanet.core.retryWithBackoff
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every app on this phone, with its face, its data today, and whether it is cut off. */
@HiltViewModel
class ChildAppsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val preferences: AppPreferences,
    private val catalog: AppCatalog,
    private val iconRenderer: AppIconRenderer,
    private val usageCollector: UsageCollector,
    private val childBlockRepository: ChildBlockRepository,
    private val vpnController: VpnController,
    private val monitoringScheduler: com.tarek.tekanet.service.MonitoringScheduler,
    private val vpnState: com.tarek.tekanet.data.repository.VpnState,
    private val permissions: DevicePermissions,
) : ViewModel() {

    data class Tile(
        val packageName: String,
        val label: String,
        val icon: String?,
        val bytes: Long,
        /** The app is in today's list at all, whatever it used: a real 0-byte row is not
         *  the same fact as an app that never appeared. */
        val inToday: Boolean,
        /** Over today's own cap for this app: the phone cut it, and the child cannot lift
         *  that. Tapping block here used to turn a one-day cap into a permanent block. */
        val capBlocked: Boolean,
        val blocked: Boolean,
        val lockedByParent: Boolean,
    )

    enum class Filter { ALL, BLOCKED, OPEN }

    data class UiState(
        val loading: Boolean = true,
        val tiles: List<Tile> = emptyList(),
        val query: String = "",
        val filter: Filter = Filter.ALL,
        val blockedCount: Int = 0,
        /** The package list could not be read: not the same as a phone with no apps. */
        val appsReadFailed: Boolean = false,
        /** Whether today's usage row exists: an absent app then means "not in the list". */
        val todayMeasured: Boolean = false,
        /**
         * Whether the tunnel is really up.
         *
         * A block is only a rule until the filter runs: without it the set is written, the
         * row says blocked, and the app stays online. The screen said nothing about that,
         * which is what "blocking does not work" looks like from the phone.
         */
        val tunnelUp: Boolean = false,
        /** A second read of the app list failed too: the retry button is not a dead end. */
        val appsRetryFailed: Boolean = false,
        /** The phone is on the network the filter works on, as of the last resume. */
        val onWifi: Boolean = true,
        /**
         * Whether the tunnel has anything to enforce right now.
         *
         * The same decision the tunnel makes, from the policy: the count of blocked apps in
         * this list is not it. A spent per-app cap and a blocked package that is not
         * installed both need a tunnel and neither is a row here.
         */
        val enforcing: Boolean = false,
        /** Apps the day's own cap is holding shut right now. */
        val capStopped: Int = 0,
        /** This is the parent's preview of a child's phone: nothing here may ask for a tunnel. */
        val preview: Boolean = false,
        val showSystem: Boolean = false,
        /** Bytes of every listed app today. */
        val totalBytes: Long = 0L,
        /** Blocks the child set himself, the ones "lift all" can lift. */
        val ownBlocks: Int = 0,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var deviceId: String = ""
    private var settings: DeviceSettings = DeviceSettings()
    private var installed: List<InstalledApp> = emptyList()
    private var bytesToday: Map<String, Long> = emptyMap()
    private var blockState = AppBlockState()
    private val icons = mutableMapOf<String, String?>()
    private val requested = mutableSetOf<String>()
    private var appsReadFailed = false
    private var todayMeasured = false
    /** Blocked rows sit first, frozen until the filter changes so a tap never moves a row. */
    private var pinned: Set<String>? = null

    /** The list from the last visit, so the page opens at once while the phone is re-read. */
    private val cacheFile get() = java.io.File(context.filesDir, "child_apps.tsv")

    private fun cachedApps(): List<InstalledApp> = runCatching {
        cacheFile.readLines().mapNotNull { line ->
            val part = line.split('\t', limit = 3)
            if (part.size < 3) null else InstalledApp(part[0], part[2], catalog.category(part[0]), part[1] == "1")
        }
    }.getOrDefault(emptyList())

    /** Here "system" means a system package with no icon to open: the ones hidden by default. */
    private fun readApps(): List<InstalledApp> {
        // This app is never listed: it must keep its connection.
        val apps = catalog.installedApps()
            .filter { it.packageName != context.packageName }
        runCatching {
            cacheFile.writeText(
                apps.joinToString("\n") {
                    "${it.packageName}\t${if (it.system) 1 else 0}\t${it.label.replace('\n', ' ')}"
                },
            )
        }
        return apps
    }

    init {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    preview = runCatching { sessionRepository.previewChildEnabled() }
                        .getOrDefault(false),
                )
            }
        }
        viewModelScope.launch {
            vpnState.isActive.collect { active ->
                _state.update { it.copy(tunnelUp = active) }
            }
        }
        viewModelScope.launch {
            val session = sessionRepository.current()
            deviceId = session.deviceId
            familyId = session.familyId.orEmpty()

            blockState = blockState.copy(
                childBlocked = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet()),
            )
            installed = withContext(Dispatchers.IO) { cachedApps() }
            if (installed.isNotEmpty()) {
                rebuild()
                _state.update { it.copy(loading = false) }
            }
            val read = withContext(Dispatchers.IO) { runCatching { readApps() } }
            installed = read.getOrDefault(installed)
            appsReadFailed = read.isFailure && installed.isEmpty()
            rebuild()
            if (familyId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            viewModelScope.launch {
                settingsRepository.observe(familyId, deviceId)
                    .retryWithBackoff()
                    .catch { }
                    .collect { updated: DeviceSettings ->
                        settings = updated
                        // The main device's blocks arrive after the list: order it again.
                        if (blockState.parentBlocked.toSet() != updated.enforcedBlocks().toSet()) pinned = null
                        blockState = blockState.copy(parentBlocked = updated.enforcedBlocks())
                        rebuild()
                        // A block the parent just set is a rule and nothing more until the
                        // tunnel is asked to rebuild, and the only asker used to be the
                        // monitoring service: with it down the list said blocked and the
                        // app stayed open.
                        runCatching {
                            vpnController.rederiveSoon(
                                com.tarek.tekanet.service.vpn.VpnController.Reason.SETTINGS,
                            )
                        }
                    }
            }
            viewModelScope.launch {
                // Re-keyed every minute, so an open page moves to the new day after midnight.
                flow {
                    while (true) {
                        emit(Unit)
                        kotlinx.coroutines.delay(60_000)
                    }
                }
                    .map { usageCollector.todayKey() }
                    .distinctUntilChanged()
                    .flatMapLatest { key -> usageRepository.observeCachedApps(deviceId, key) }
                    .retryWithBackoff()
                    // The list must never sit on its loading line for ever: if the day
                    // collector ends, the rows are drawn from what the phone already knows.
                    .catch { _state.update { it.copy(loading = false) } }
                    .collect { apps ->
                        bytesToday = apps.associate { it.packageName to (it.wifiBytes) }
                        // The day row, not the app list, decides this: a measured day with
                        // no app rows read as not measured on every row.
                        todayMeasured = runCatching {
                            usageRepository.storedDayIsCurrent(
                                deviceId,
                                usageCollector.todayKey(),
                            )
                        }.getOrDefault(false)
                        rebuild()
                    }
            }
            _state.update { it.copy(loading = false) }
        }
    }

    /**
     * Cuts this app off, or gives it back.
     *
     * The block is the child's own: it is written to this phone, handed to the tunnel, and
     * published so the main device can see it. A block the main device set is not his to
     * lift, so it is ignored here rather than fought over.
     */
    fun setBlocked(packageName: String, blocked: Boolean) {
        // A block the main device set is not the child's to lift, and a cap block is the
        // phone's own. Both are refused here and both are said on the row: the refusal used
        // to be silent, so the button looked live, the tap did nothing, and the app stayed
        // cut with nothing on screen to explain it.
        if (blockState.lockedByParent(packageName)) return
        // Lifting a cap here would rewrite a one-day stop into a permanent block on the
        // same app.
        if (com.tarek.tekanet.domain.AppLimits.blocked(settings, bytesToday).containsKey(packageName)) {
            return
        }
        val childBlocked = if (blocked) {
            blockState.childBlocked + packageName
        } else {
            blockState.childBlocked - packageName
        }
        blockState = blockState.copy(childBlocked = childBlocked)
        rebuild()
        viewModelScope.launch {
            // Read, change, write, all inside the write: this screen and the app's own
            // screen each hold the set they read when they opened, and writing that whole
            // set back let one screen's cut silently undo the other's.
            val next = runCatching { preferences.changeChildBlockedApp(packageName, blocked) }
                .getOrDefault(childBlocked)
            if (blocked) runCatching { monitoringScheduler.startForChild() }
            // rederiveSoon, not rederive: this coroutine is cancelled with the screen, and a
            // block persisted a moment before the person left the list never reached the
            // tunnel. The controller owns its own scope, so the apply outlives the screen.
            runCatching {
                vpnController.rederiveSoon(
                    com.tarek.tekanet.service.vpn.VpnController.Reason.CHILD_BLOCKS,
                )
            }
            // Long enough for the tunnel to publish what it really installed, so the line
            // under the switch describes the tunnel that exists rather than the one asked for.
            kotlinx.coroutines.delay(900)
            // The tunnel publishes its own state once it is really up, so this reads what
            // happened rather than what was asked for.
            val up = runCatching { vpnState.isActive.value }.getOrDefault(false)
            _state.update { it.copy(tunnelUp = up) }
            // The ongoing notice names what this phone is holding: it is re-posted here,
            // not at the next fifteen-minute check, so it never says "blocking" over a list
            // that was just emptied.
            runCatching { com.tarek.tekanet.service.MonitoringService.refreshNotice(context) }
            if (familyId.isNotBlank() && deviceId.isNotBlank()) {
                // Nothing is published from a preview: the parent's own record stays the
                // parent's.
                if (!runCatching { sessionRepository.childDataMustNotBePublished() }
                        .getOrDefault(false)
                ) {
                    runCatching { childBlockRepository.publish(familyId, deviceId, next) }
                }
            }
        }
    }

    /**
     * Starts the filter from this screen.
     *
     * A phone whose tunnel is down is a phone where every block on this list is a rule and
     * nothing more, so the way to start it belongs here, next to the list it protects.
     */
    fun startTunnel() {
        vpnController.rederiveSoon(com.tarek.tekanet.service.vpn.VpnController.Reason.CHILD_BLOCKS)
    }

    /**
     * The home screen's own rule, run when this screen comes back to the front.
     *
     * A filter killed by the system stayed dead until someone opened the home screen: the
     * list showed every app as cut and none of them was. Same rule as the home screen, from
     * [com.tarek.tekanet.domain.FilterRule], so the two cannot drift apart.
     */
    fun startFilterIfNeeded() {
        viewModelScope.launch {
            val onWifi = runCatching { permissions.isOnWifi() }.getOrDefault(false)
            val monthBytes = runCatching {
                usageRepository.monthBytes(deviceId, usageCollector.monthKey())
            }.getOrNull()
            val live = runCatching { settingsRepository.cached(deviceId) }.getOrNull() ?: settings
            // The blocks the tunnel would really hold: the child's own stops and the caps
            // that have already run out. Not every app with a limit set - a limit that has
            // not run out is not a block, and the policy turned each one into one.
            val childBlocks = runCatching { preferences.childBlockedApps() }.getOrDefault(emptySet())
            // The same switch the tunnel reads: a cap that is switched off is not a block.
            val capsOn = com.tarek.tekanet.domain.features.FeatureFlags
                .isOn(live, com.tarek.tekanet.domain.features.FeatureId.APP_CAP)
            val capBlocks = if (capsOn) {
                runCatching { preferences.perAppBlockedApps() }.getOrDefault(emptySet())
            } else {
                emptySet()
            }
            val enforcing = com.tarek.tekanet.service.vpn.EnforcementNow.isEnforcing(
                settings = live,
                rules = com.tarek.tekanet.service.vpn.BlockNet.now(context, childBlocks) + capBlocks,
                monthBytes = monthBytes,
                nowMillis = com.tarek.tekanet.core.TrustedClock.now(),
            )
            // Away from Wi-Fi only the child's mobile-data blocks need the filter.
            val needed = if (onWifi) {
                enforcing
            } else {
                com.tarek.tekanet.service.vpn.BlockNet.away(context, childBlocks).isNotEmpty()
            }
            _state.update {
                it.copy(onWifi = onWifi, enforcing = needed, capStopped = capBlocks.size)
            }
            if (com.tarek.tekanet.domain.FilterRule.shouldStart(
                    vpnActive = _state.value.tunnelUp,
                    hasBlocks = needed,
                    onWifi = onWifi || needed,
                )
            ) {
                startTunnel()
            }
        }
    }

    /** Reads the installed list again after a failed read. */
    fun retryApps() {
        viewModelScope.launch {
            val read = withContext(Dispatchers.IO) { runCatching { readApps() } }
            if (read.isSuccess) {
                installed = read.getOrDefault(emptyList())
                appsReadFailed = false
                _state.update { it.copy(appsRetryFailed = false) }
                rebuild()
            } else {
                // The tap did nothing visible before: the same sentence stayed on screen and
                // the person could not tell whether the retry had run at all.
                _state.update { it.copy(appsRetryFailed = true) }
            }
        }
    }

    fun setQuery(value: String) {
        _state.update { it.copy(query = value) }
        rebuild()
    }

    fun setShowSystem(value: Boolean) {
        _state.update { it.copy(showSystem = value) }
        rebuild()
    }

    /** Lifts every block the child set; the main device's and the daily caps stay. */
    fun unblockAll() {
        val mine = blockState.childBlocked
        blockState = blockState.copy(childBlocked = emptySet())
        rebuild()
        viewModelScope.launch {
            var next = mine
            mine.forEach {
                com.tarek.tekanet.service.vpn.BlockNet.set(
                    context, it, com.tarek.tekanet.service.vpn.BlockNet.WIFI,
                )
                next = runCatching { preferences.changeChildBlockedApp(it, false) }.getOrDefault(next - it)
            }
            runCatching {
                vpnController.rederiveSoon(com.tarek.tekanet.service.vpn.VpnController.Reason.CHILD_BLOCKS)
            }
            runCatching { com.tarek.tekanet.service.MonitoringService.refreshNotice(context) }
            if (familyId.isNotBlank() && deviceId.isNotBlank() &&
                !runCatching { sessionRepository.childDataMustNotBePublished() }.getOrDefault(false)
            ) {
                runCatching { childBlockRepository.publish(familyId, deviceId, next) }
            }
        }
    }

    fun setFilter(value: Filter) {
        pinned = null
        _state.update { it.copy(filter = value) }
        rebuild()
    }

    private fun rebuild() {
        val query = _state.value.query.trim()
        // The phone's own per-app cap, from the same pure rule the service cuts on, so the
        // list cannot disagree with the tunnel about which app is stopped today.
        val capBlocked = com.tarek.tekanet.domain.AppLimits.blocked(settings, bytesToday).keys
        if (pinned == null && installed.isNotEmpty()) {
            pinned = installed.map { it.packageName }.filter { blockState.isBlocked(it) }.toSet()
        }
        val first = pinned.orEmpty()
        val tiles = installed
            // A blocked or used app is shown whatever it is.
            .filter {
                _state.value.showSystem || query.isNotEmpty() || !it.system ||
                    blockState.isBlocked(it.packageName) || (bytesToday[it.packageName] ?: 0L) > 0L
            }
            .filter { app ->
                com.tarek.tekanet.domain.SearchText.matches(query, app.label, app.packageName)
            }
            .filter { app ->
                when (_state.value.filter) {
                    Filter.ALL -> true
                    Filter.BLOCKED -> blockState.isBlocked(app.packageName)
                    Filter.OPEN -> !blockState.isBlocked(app.packageName)
                }
            }
            .sortedWith(
                compareByDescending<InstalledApp> { it.packageName in first }
                    .thenByDescending { bytesToday[it.packageName] ?: 0L }
                    .thenBy { it.label },
            )
            .map { app ->
                Tile(
                    packageName = app.packageName,
                    label = app.label,
                    icon = icons[app.packageName],
                    bytes = bytesToday[app.packageName] ?: 0L,
                    inToday = bytesToday.containsKey(app.packageName),
                    capBlocked = capBlocked.contains(app.packageName),
                    blocked = blockState.isBlocked(app.packageName),
                    lockedByParent = blockState.lockedByParent(app.packageName),
                )
            }
        // Counted over every installed app, not the filtered list: typing in search used
        // to change the header count.
        val blockedCount = installed.count { blockState.isBlocked(it.packageName) }
        _state.update {
            it.copy(
                tiles = tiles,
                blockedCount = blockedCount,
                totalBytes = bytesToday.values.sum(),
                ownBlocks = blockState.childBlocked.size,
                appsReadFailed = appsReadFailed,
                todayMeasured = todayMeasured,
            )
        }
        tiles.take(MAX_ICONS).forEach { requestIcon(it.packageName) }
    }

    private fun requestIcon(packageName: String) {
        // containsKey, not "in": a package whose icon could not be rendered is cached as a
        // null on purpose, and asking again on every rebuild re-ran the renderer for it on
        // every keystroke in the search field.
        if (icons.containsKey(packageName) || !requested.add(packageName)) return
        viewModelScope.launch {
            val png = runCatching { iconRenderer.pngBase64(packageName, preferredSize = 64) }.getOrNull()
            icons[packageName] = png
            requested.remove(packageName)
            if (png != null) {
                _state.update { current ->
                    current.copy(tiles = current.tiles.map { if (it.packageName == packageName) it.copy(icon = png) else it })
                }
            }
        }
    }

    private companion object {
        const val MAX_ICONS = 60
    }
}
