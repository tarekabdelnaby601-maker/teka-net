package com.tarek.tekanet.ui.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.AuthRepository
import com.tarek.tekanet.data.repository.AppLockState
import com.tarek.tekanet.data.repository.PinRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The app's own lock, asked before anything else is drawn.
 *
 * A wrong password is refused, and a correct one opens the app for the rest of the session
 * and nothing longer: the flag lives in memory, so a relaunch asks again.
 *
 * The way back is the linked email, and only the linked email. With no address on the
 * account there is no way back at all, which is why the card that turns this on says so
 * before it is switched on rather than after.
 */
@HiltViewModel
class AppLockViewModel @Inject constructor(
    private val pinRepository: PinRepository,
    private val auth: AuthRepository,
    private val lockState: AppLockState,
) : ViewModel() {

    data class UiState(
        val password: String = "",
        val checking: Boolean = false,
        val unlocked: Boolean = false,
        val error: UiText? = null,
        /** The address that can open this lock again, when there is one. */
        val email: String? = null,
        /** The recovery form: the account's own password, not the app's. */
        val recovering: Boolean = false,
        val accountPassword: String = "",
        val recoverySent: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        _state.update { it.copy(email = auth.currentEmail) }
    }

    fun onPasswordChange(value: String) = _state.update {
        it.copy(password = value, error = null)
    }

    fun submit() {
        val current = _state.value
        if (current.password.isBlank() || current.checking) return
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            val correct = runCatching { pinRepository.verifyAppLock(current.password) }
                .getOrDefault(false)
            if (correct) {
                lockState.unlock()
                _state.update { it.copy(checking = false, unlocked = true, password = "") }
            } else {
                _state.update {
                    it.copy(
                        checking = false,
                        password = "",
                        error = UiText.Res(R.string.app_lock_wrong),
                    )
                }
            }
        }
    }

    fun startRecovery() = _state.update { it.copy(recovering = true, error = null) }

    fun onAccountPasswordChange(value: String) =
        _state.update { it.copy(accountPassword = value, error = null) }

    /**
     * The way back through the linked address.
     *
     * The account's own password is what proves who is holding the phone; the app's
     * password is then dropped and the session opens. Nothing here touches the parent's
     * code, which is a different lock on different screens.
     */
    fun recover() {
        val current = _state.value
        val email = current.email
        if (email.isNullOrBlank() || current.accountPassword.length < MIN_PASSWORD) return
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            runCatching { auth.signInWithEmail(email, current.accountPassword) }
                .onSuccess {
                    runCatching { pinRepository.clearAppLock() }
                    lockState.unlock()
                    _state.update {
                        it.copy(checking = false, unlocked = true, accountPassword = "")
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(checking = false, error = error.toUiText()) }
                }
        }
    }

    companion object {
        const val MIN_PASSWORD = 6
    }
}
