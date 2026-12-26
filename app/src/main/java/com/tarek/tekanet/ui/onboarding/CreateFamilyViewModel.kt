package com.tarek.tekanet.ui.onboarding

import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.AppConstants
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.ParentUnlockState
import com.tarek.tekanet.data.repository.PinRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CreateFamilyViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val pinRepository: PinRepository,
    private val sessionRepository: SessionRepository,
    private val unlockState: ParentUnlockState,
    firebase: FirebaseProvider,
) : ViewModel() {

    data class UiState(
        val familyName: String = "",
        val deviceLabel: String = Build.MODEL.orEmpty(),
        val pin: String = "",
        val pinConfirm: String = "",
        val loading: Boolean = false,
        val error: UiText? = null,
        val blocked: Boolean = false,
        val createdFamilyName: String? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val backendConfigured: Boolean = firebase.isConfigured

    init {
        // A phone that is already a child of a family can never start a family of its own.
        viewModelScope.launch {
            val session = sessionRepository.current()
            // A child can never start a family. A parent of a family whose uid is gone must
            // be able to: blocked on any role, the recovery path was a dead screen.
            if (session.isChild) _state.update { it.copy(blocked = true) }
        }
    }

    fun onFamilyNameChange(value: String) {
        // 20, not 40: the rules cap the stored name at 40 bytes, and an Arabic letter is
        // two of them, so a name of 40 Arabic letters was refused after the form accepted it.
        // By bytes, which is what the rules count: twenty emoji are eighty bytes.
        var name = value
        while (name.toByteArray(Charsets.UTF_8).size > MAX_FAMILY_NAME_BYTES && name.isNotEmpty()) {
            name = name.dropLast(1)
        }
        _state.update { it.copy(familyName = name, error = null) }
    }

    fun onDeviceLabelChange(value: String) {
        _state.update { it.copy(deviceLabel = value.take(30), error = null) }
    }

    fun onPinChange(value: String) {
        _state.update {
            it.copy(pin = value.filter(Char::isDigit).take(AppConstants.PIN_MAX_LENGTH), error = null)
        }
    }

    fun onPinConfirmChange(value: String) {
        _state.update {
            it.copy(pinConfirm = value.filter(Char::isDigit).take(AppConstants.PIN_MAX_LENGTH), error = null)
        }
    }

    fun submit() {
        val current = _state.value
        if (current.loading || current.blocked) return

        val familyName = current.familyName.trim()
        val deviceLabel = current.deviceLabel.trim()

        when {
            familyName.length < 2 -> return fail(R.string.create_error_family_name)
            deviceLabel.isBlank() -> return fail(R.string.create_error_device_name)
            // The code is optional: the parent asked for a dashboard without a password
            // and a switch in settings to turn one on. Blank is an answer, and a blank pair
            // is not a mismatch.
            current.pin.isNotEmpty() &&
                current.pin.length !in AppConstants.PIN_MIN_LENGTH..AppConstants.PIN_MAX_LENGTH ->
                return fail(R.string.create_error_pin_length)
            current.pin.isNotEmpty() && current.pin != current.pinConfirm ->
                return fail(R.string.create_error_pin_mismatch)
        }

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                // An account that already owns a family adopts it. Creating a second one
                // leaves the first behind for ever, because a family cannot be deleted.
                val owned = familyRepository.adoptOwnedFamily()
                val family = owned ?: familyRepository.createFamily(familyName, deviceLabel)
                if (current.pin.isNotEmpty()) pinRepository.setPin(current.pin)
                sessionRepository.completeParentSetup(
                    familyId = family.id,
                    familyName = family.name,
                    deviceLabel = deviceLabel,
                )
                unlockState.unlock()
                _state.update { it.copy(loading = false, createdFamilyName = family.name) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                _state.update { it.copy(loading = false, error = error.toUiText()) }
            }
        }
    }

    private fun fail(@StringRes messageId: Int) {
        _state.update { it.copy(error = UiText.Res(messageId)) }
    }

    private companion object {
        /** The rules cap the stored name at 40 UTF-8 bytes. */
        const val MAX_FAMILY_NAME_BYTES = 40
    }
}
