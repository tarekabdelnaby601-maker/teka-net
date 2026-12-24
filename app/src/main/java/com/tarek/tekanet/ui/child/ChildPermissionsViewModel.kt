package com.tarek.tekanet.ui.child

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.usage.DevicePermissions
import com.tarek.tekanet.service.vpn.VpnController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The permissions page: what the app asked the phone for, and what it actually has.
 *
 * Every value here is read from the phone when the page opens and again when the person
 * comes back to it. Nothing is remembered from install time: a permission can be taken
 * away at any moment from the system settings, and a page that shows yesterday's answer
 * is worse than no page.
 */
@HiltViewModel
class ChildPermissionsViewModel @Inject constructor(
    private val permissions: DevicePermissions,
    private val vpnController: VpnController,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    /** The four things the app needs from the phone, in the order they matter. */
    enum class Key { USAGE, CUT, NOTIFICATIONS, BATTERY }

    data class UiState(
        val loading: Boolean = true,
        val granted: Set<Key> = emptySet(),
        /** Always-on VPN: true, false, or null when this phone will not say. */
        val alwaysOn: Boolean? = null,
    ) {
        /** Missing first, because that is what the person came here to fix. */
        val missing: List<Key> get() = Key.entries.filter { it !in granted }
        val present: List<Key> get() = Key.entries.filter { it in granted }
        val allGranted: Boolean get() = !loading && missing.isEmpty()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refresh()
    }

    /** Reads the phone's real state, off the main thread. */
    fun refresh() {
        viewModelScope.launch {
            var alwaysOn: Boolean? = null
            val granted = withContext(Dispatchers.IO) {
                alwaysOn = runCatching { permissions.alwaysOnVpn() }.getOrNull()
                buildSet {
                    if (runCatching { permissions.hasUsageAccess() }.getOrDefault(false)) add(Key.USAGE)
                    if (runCatching { vpnController.isPrepared() }.getOrDefault(false)) add(Key.CUT)
                    if (runCatching { permissions.notificationsEnabled() }.getOrDefault(false)) {
                        add(Key.NOTIFICATIONS)
                    }
                    if (runCatching { permissions.isIgnoringBatteryOptimizations() }.getOrDefault(false)) {
                        add(Key.BATTERY)
                    }
                }
            }
            _state.update { it.copy(loading = false, granted = granted, alwaysOn = alwaysOn) }
        }
    }

    /**
     * Back from the system's consent dialog.
     *
     * Consent alone does not cut anything: the tunnel has to be brought up with the rules
     * that are already set, otherwise the phone would look allowed and stay open.
     */
    fun onCutConsentReturned() {
        refresh()
        viewModelScope.launch {
            runCatching {
                vpnController.rederiveSoon(com.tarek.tekanet.service.vpn.VpnController.Reason.SETTINGS)
            }
        }
    }
}
