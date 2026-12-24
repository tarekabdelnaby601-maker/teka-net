package com.tarek.tekanet.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.service.MonitoringScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The settings panel: the account, the role, the app's own lock and the way into the rest.
 *
 * Everything here is this phone's own state. The family's documents belong to the
 * dashboard; nothing on this screen writes them.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val sessionRepository: SessionRepository,
    private val scheduler: MonitoringScheduler,
    private val pinRepository: com.tarek.tekanet.data.repository.PinRepository,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
) : ViewModel() {

    data class UiState(
        val familyName: String = "",
        val isParent: Boolean = false,
        /** The address on this account, or null while it is still anonymous. */
        val email: String? = null,
        val busy: Boolean = false,
        val error: UiText? = null,
        /** What just happened, in one line, under the card it happened in. */
        val notice: UiText? = null,
        val verificationSent: Boolean = false,
        /** The app's own lock on open. Off until he sets a password. */
        val appLockOn: Boolean = false,
        /** A pairing reset was confirmed and done: the screen restarts. */
        val resetDone: Boolean = false,
    ) {
        val linked: Boolean get() = !email.isNullOrBlank()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull()
            _state.update {
                it.copy(
                    familyName = session?.familyName.orEmpty(),
                    isParent = session?.isParent == true,
                    email = auth.currentEmail,
                    appLockOn = runCatching { pinRepository.hasAppLock() }.getOrDefault(false),
                )
            }
        }
    }

    /**
     * Forgets this phone's role and pairing and returns it to the first-run state.
     *
     * Only local state: the family, its devices and its documents are untouched, and a
     * phone that is set up again joins the same family with a new code. It is here because
     * a phone that came back with the wrong role had no way out except reinstalling.
     */
    fun resetRole() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            runCatching { scheduler.stop() }
            runCatching { sessionRepository.clearLocalState() }
            _state.update { it.copy(busy = false, resetDone = true) }
        }
    }

    /** Turns the app's own lock on, with a password he sets here. */
    fun setAppLock(password: String) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            val saved = runCatching { pinRepository.setAppLock(password) }
            _state.update {
                it.copy(
                    busy = false,
                    appLockOn = saved.isSuccess,
                    error = if (saved.isSuccess) null else UiText.Res(R.string.settings_lock_save_failed),
                )
            }
        }
    }

    /** Turns it off, and drops the password with it. */
    fun clearAppLock() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            runCatching { pinRepository.clearAppLock() }
            _state.update { it.copy(busy = false, appLockOn = false) }
        }
    }

    companion object {
        /** The app lock's own floor: six characters or digits. */
        const val MIN_PASSWORD = 6
    }
}
