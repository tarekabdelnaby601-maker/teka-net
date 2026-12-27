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
import com.tarek.tekanet.data.remote.AuthRepository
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
    private val auth: AuthRepository,
    private val sessionRepository: SessionRepository,
    private val unlockState: ParentUnlockState,
    firebase: FirebaseProvider,
) : ViewModel() {

    data class UiState(
        val familyName: String = "",
        val deviceLabel: String = Build.MODEL.orEmpty(),
        val email: String = "",
        val link: String = "",
        val linkSent: Boolean = false,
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

    fun onEmailChange(value: String) = _state.update { it.copy(email = value, error = null) }

    fun onLinkChange(value: String) = _state.update { it.copy(link = value, error = null) }

    fun sendRestoreLink() {
        val email = _state.value.email.trim()
        if (!email.contains('@') || _state.value.loading) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                auth.sendLinkMail(email)
                _state.update { it.copy(loading = false, linkSent = true) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                _state.update { it.copy(loading = false, error = error.toUiText()) }
            }
        }
    }

    fun restore() {
        val current = _state.value
        val email = current.email.trim()
        val link = current.link.trim()
        if (current.loading || current.blocked || !email.contains('@') || link.isEmpty()) return
        val deviceLabel = current.deviceLabel.trim().ifBlank { Build.MODEL.orEmpty() }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                // A second try after a failed lookup: the link is spent, the sign-in stands.
                if (!email.equals(auth.currentEmail, ignoreCase = true)) {
                    if (!auth.isEmailLink(link)) {
                        _state.update { it.copy(loading = false, error = UiText.Res(R.string.restore_bad_link)) }
                        return@launch
                    }
                    auth.signInWithLink(email, link)
                }
                val family = familyRepository.adoptOwnedFamily()
                if (family == null) {
                    _state.update { it.copy(loading = false, error = UiText.Res(R.string.restore_no_family)) }
                    return@launch
                }
                familyRepository.registerParentDevice(family.id, family.name, deviceLabel)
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

    fun submit() {
        val current = _state.value
        if (current.loading || current.blocked) return

        val familyName = current.familyName.trim()
        val deviceLabel = current.deviceLabel.trim()

        when {
            familyName.length < 2 -> return fail(R.string.create_error_family_name)
            deviceLabel.isBlank() -> return fail(R.string.create_error_device_name)
        }

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                // An account that already owns a family adopts it. Creating a second one
                // leaves the first behind for ever, because a family cannot be deleted.
                val owned = familyRepository.adoptOwnedFamily()
                val family = owned ?: familyRepository.createFamily(familyName, deviceLabel)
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
