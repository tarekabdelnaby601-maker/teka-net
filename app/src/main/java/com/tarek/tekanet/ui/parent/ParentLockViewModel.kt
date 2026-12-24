package com.tarek.tekanet.ui.parent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.AppConstants
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.local.AppPreferences
import com.tarek.tekanet.data.repository.PinRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ParentLockViewModel @Inject constructor(
    private val pinRepository: PinRepository,
    private val sessionRepository: SessionRepository,
    private val unlockState: ParentUnlockState,
    private val preferences: AppPreferences,
) : ViewModel() {

    data class UiState(
        val pin: String = "",
        val familyName: String = "",
        val checking: Boolean = false,
        val unlocked: Boolean = false,
        val error: UiText? = null,
        val lockedOutSeconds: Int = 0,
        /**
         * There is no code on this phone: a recovered parent, or one who cleared a
         * forgotten code. The screen asks for one before the dashboard opens, instead of
         * unlocking on its own and leaving the parent's phone open to whoever holds it.
         */
        val needsCode: Boolean = false,
        val pinConfirm: String = "",
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var failedAttempts = 0

    /** When the running lockout ends, wall clock, so it survives the process too. */
    private var lockedUntilMillis = 0L

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            _state.update { it.copy(familyName = session.familyName.orEmpty()) }
            // Both numbers live in the store as well as here. Keeping them only in this
            // object made the lock a five-guesses-per-process-death decoration: closing
            // the app was the way to reset the count.
            failedAttempts = preferences.marker(KEY_ATTEMPTS)?.toIntOrNull() ?: 0
            lockedUntilMillis = preferences.marker(KEY_LOCKED_UNTIL)?.toLongOrNull() ?: 0L
            // On the trusted clock: a date moved forward ended the lockout at once, which
            // is unlimited guesses at a four-digit code.
            val left = ((lockedUntilMillis - com.tarek.tekanet.core.TrustedClock.now()) / 1000L).toInt()
            // Only the deadline is cleared here. clearLockout also zeroed the lockout
            // count, so force-closing the app between lockouts restored 30 seconds every
            // time: five guesses per half minute, for ever.
            if (left > 0) {
                runLockout(left)
            } else if (lockedUntilMillis != 0L) {
                lockedUntilMillis = 0L
                failedAttempts = 0
                preferences.setMarker(KEY_LOCKED_UNTIL, "0")
                preferences.setMarker(KEY_ATTEMPTS, "0")
                _state.update { it.copy(lockedOutSeconds = 0) }
            }
            if (!pinRepository.hasPin()) {
                // No code on record: ask for one. This used to unlock on its own so the
                // parent was not stranded, which left a recovered phone inside the
                // dashboard with nothing protecting it.
                _state.update { it.copy(needsCode = true) }
            }
        }
    }

    /**
     * The way out of a forgotten code, after the phone has confirmed who is holding it.
     *
     * It used to be one tap that dropped the code and opened the dashboard, which made the
     * lock a decoration: anyone holding the parent's unlocked phone was inside. The caller
     * runs the system's own credential prompt first (device PIN, pattern, fingerprint),
     * and only a real success reaches here. On a phone with no screen lock there is no
     * such prompt, and then there is no recovery - the screen says so instead.
     */
    fun clearPinAfterDeviceCheck() {
        viewModelScope.launch {
            runCatching { pinRepository.clearPin() }
            unlockState.unlock()
            _state.update { it.copy(unlocked = true, pin = "", error = null) }
        }
    }

    fun onPinChange(value: String) {
        if (_state.value.lockedOutSeconds > 0) return
        _state.update {
            it.copy(
                pin = value.filter(Char::isDigit).take(AppConstants.PIN_MAX_LENGTH),
                error = null,
            )
        }
    }

    fun onPinConfirmChange(value: String) {
        _state.update {
            it.copy(
                pinConfirm = value.filter(Char::isDigit).take(AppConstants.PIN_MAX_LENGTH),
                error = null,
            )
        }
    }

    /** The first code on this phone: saved, then the dashboard opens. */
    fun saveCode() {
        val current = _state.value
        if (!current.needsCode || current.checking) return
        if (current.pin.length !in AppConstants.PIN_MIN_LENGTH..AppConstants.PIN_MAX_LENGTH) {
            _state.update { it.copy(error = UiText.Res(R.string.create_error_pin_length)) }
            return
        }
        if (current.pin != current.pinConfirm) {
            _state.update { it.copy(error = UiText.Res(R.string.create_error_pin_mismatch)) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            val saved = runCatching { pinRepository.setPin(current.pin) }
            if (saved.isFailure) {
                // A code that could not be stored is not a code that was wrong: this is
                // the first one, so there was nothing to compare it against.
                _state.update {
                    it.copy(checking = false, error = UiText.Res(R.string.lock_error_save))
                }
                return@launch
            }
            unlockState.unlock()
            _state.update {
                it.copy(checking = false, needsCode = false, unlocked = true, pin = "", pinConfirm = "")
            }
        }
    }

    fun submit() {
        val current = _state.value
        if (current.pin.isBlank() || current.checking || current.lockedOutSeconds > 0) return

        viewModelScope.launch {
            _state.update { it.copy(checking = true, error = null) }
            val correct = pinRepository.verify(current.pin)
            if (correct) {
                unlockState.unlock()
                clearLockout()
                _state.update { it.copy(checking = false, unlocked = true, pin = "") }
            } else {
                failedAttempts += 1
                preferences.setMarker(KEY_ATTEMPTS, failedAttempts.toString())
                if (failedAttempts >= MAX_ATTEMPTS) {
                    // Waiting longer each time, so a four-digit code cannot be walked
                    // through by relaunching the app every half minute.
                    startLockout()
                } else {
                    _state.update {
                        it.copy(checking = false, pin = "", error = UiText.Res(R.string.lock_error_wrong))
                    }
                }
            }
        }
    }

    private suspend fun startLockout() {
        failedAttempts = 0
        preferences.setMarker(KEY_ATTEMPTS, "0")
        val seconds = lockoutSeconds()
        lockedUntilMillis = com.tarek.tekanet.core.TrustedClock.now() + seconds * 1000L
        preferences.setMarker(KEY_LOCKED_UNTIL, lockedUntilMillis.toString())
        runLockout(seconds)
    }

    private suspend fun clearLockout() {
        failedAttempts = 0
        lockedUntilMillis = 0L
        preferences.setMarker(KEY_ATTEMPTS, "0")
        preferences.setMarker(KEY_LOCKED_UNTIL, "0")
        preferences.setMarker(KEY_LOCKOUTS, "0")
        _state.update { it.copy(lockedOutSeconds = 0, error = null) }
    }

    /**
     * 30 seconds the first time, doubling each further lockout up to eight minutes.
     *
     * The count is persisted too, so closing the app does not start the ladder over.
     */
    private suspend fun lockoutSeconds(): Int {
        val count = (preferences.marker(KEY_LOCKOUTS)?.toIntOrNull() ?: 0) + 1
        preferences.setMarker(KEY_LOCKOUTS, count.toString())
        return (LOCKOUT_SECONDS shl (count - 1).coerceAtMost(4))
    }

    private fun runLockout(seconds: Int) {
        viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                _state.update {
                    it.copy(
                        checking = false,
                        pin = "",
                        lockedOutSeconds = remaining,
                        error = UiText.Res(R.string.lock_locked_out, listOf(remaining)),
                    )
                }
                delay(1_000)
                remaining -= 1
            }
            _state.update { it.copy(lockedOutSeconds = 0, error = null) }
            preferences.setMarker(KEY_LOCKED_UNTIL, "0")
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
        const val LOCKOUT_SECONDS = 30
        const val KEY_ATTEMPTS = "pinFailedAttempts"
        const val KEY_LOCKED_UNTIL = "pinLockedUntil"
        const val KEY_LOCKOUTS = "pinLockoutCount"
    }
}
