package com.tarek.tekanet.ui.child

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.repository.SessionRepository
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
 * Whether this phone is a child phone that is not yet able to do its job.
 *
 * A child phone with the usage grant, the filter consent or notifications switched off is a
 * phone that enforces nothing and reports nothing, and the parent cannot grant any of the
 * three from their own phone. The report that came back from his family was exactly that:
 * three child phones, every grant off, and nothing on the child's side that said so once the
 * person had left the permissions page.
 *
 * So this decides one thing: does the child see the rest of the app, or the grants screen?
 */
@HiltViewModel
class ChildGateViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val permissions: DevicePermissions,
    private val vpnController: VpnController,
) : ViewModel() {

    data class UiState(
        /** A phone that has joined a family as a child, not the phone that owns it. */
        val isChild: Boolean = false,
        /** Nothing required is missing. */
        val ready: Boolean = true,
    ) {
        val blocked: Boolean get() = isChild && !ready
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refresh()
    }

    /**
     * Reads the phone again.
     *
     * Called on every return to the app, because every one of these three can be taken away
     * from the system settings while the app is in the background, and a gate that decided
     * once at install time would let a phone that lost its grants walk straight through.
     */
    fun refresh() {
        viewModelScope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull()
            val isChild = session != null && session.isChild && !session.familyId.isNullOrBlank()
            if (!isChild) {
                _state.update { it.copy(isChild = false, ready = true) }
                return@launch
            }
            // Three grants, not four. The battery exemption is not in this test on purpose:
            // it is the one thing on the list a phone can refuse to give, and on the phones
            // this app runs on the settings page behind it sometimes never opens. Held as a
            // requirement it locked a child phone on this screen for good, with the app
            // behind it unreachable. It stays on the permissions page as advice, and the
            // child home says so when it is missing.
            // Two grants, the two that decide whether a block can work at all: the usage
            // grant the accounting reads, and the filter consent the tunnel cannot exist
            // without. Notifications and the battery exemption stay on the permissions page
            // as advice, because neither changes whether a block is enforced, and a phone can
            // refuse both - held as requirements they locked the child out of the app.
            val ready = withContext(Dispatchers.IO) {
                runCatching { permissions.hasUsageAccess() }.getOrDefault(false) &&
                    runCatching { vpnController.isPrepared() }.getOrDefault(false)
            }
            _state.update { it.copy(isChild = true, ready = ready) }
        }
    }
}
