package com.tarek.tekanet.ui.join

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.AppConstants
import com.tarek.tekanet.core.DeepLinkRelay
import com.tarek.tekanet.core.FirebaseProvider
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.remote.FamilyRepository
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
class JoinFamilyViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val sessionRepository: SessionRepository,
    private val childBlockRepository: com.tarek.tekanet.data.repository.ChildBlockRepository,
    private val preferences: com.tarek.tekanet.data.local.AppPreferences,
    deepLinkRelay: DeepLinkRelay,
    firebase: FirebaseProvider,
) : ViewModel() {

    data class UiState(
        val code: String = "",
        val loading: Boolean = false,
        val error: UiText? = null,
        val blocked: Boolean = false,
        val joinedFamilyName: String? = null,
        /** The family a typed code belongs to, before it is spent. */
        val preview: com.tarek.tekanet.data.remote.FamilyRepository.PairingPreview? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val backendConfigured: Boolean = firebase.isConfigured

    init {
        // A phone that already belongs to a family cannot be paired again.
        viewModelScope.launch {
            val session = sessionRepository.current()
            // Blocked only when this phone really belongs to a family. A leftover role with
            // no family is exactly the phone that needs this screen, and it was being
            // refused with a disabled field and no way forward.
            if (session.isPaired) _state.update { it.copy(blocked = true) }
        }
        // A QR scanned with any camera app arrives here with the code already filled in.
        viewModelScope.launch {
            deepLinkRelay.code.collect { incoming ->
                if (incoming != null) {
                    _state.update { it.copy(code = incoming, error = null) }
                    // A scanned QR shows whose family it is and whether it is expired or
                    // spent, exactly as a typed code does. Without this the confirm tap was
                    // the first time the person learned anything about it.
                    preview(incoming)
                    deepLinkRelay.clear()
                }
            }
        }
    }

    fun onCodeChange(value: String) {
        val digits = value.filter(Char::isDigit).take(AppConstants.PAIRING_CODE_LENGTH)
        _state.update { it.copy(code = digits, error = null) }
        if (digits.length == AppConstants.PAIRING_CODE_LENGTH) preview(digits) else {
            _state.update { it.copy(preview = null) }
        }
    }

    /** Empties the field: a wrong or expired code has to be easy to replace. */
    fun clearCode() {
        _state.update { it.copy(code = "", error = null, preview = null) }
    }

    /** Whose family this code is, before he commits to it. */
    private fun preview(code: String) {
        viewModelScope.launch {
            val found = runCatching { familyRepository.previewCode(code) }.getOrNull()
            _state.update {
                if (it.code == code) it.copy(preview = found) else it
            }
        }
    }

    fun submit() {
        val current = _state.value
        if (current.loading || current.blocked) return
        if (current.code.length != AppConstants.PAIRING_CODE_LENGTH) {
            _state.update { it.copy(error = UiText.Res(R.string.join_error_length)) }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val device = familyRepository.joinFamily(
                    rawCode = current.code,
                    deviceLabel = Build.MODEL.orEmpty(),
                )
                sessionRepository.completeChildSetup(
                    familyId = device.familyId,
                    familyName = device.familyName,
                    deviceLabel = device.displayName,
                )
                // The code is spent and now deletable by this phone. Left in place it stays
                // readable by id to any signed-in account for ever, as a permanent pointer
                // to the family.
                runCatching { familyRepository.deleteSpentCode(current.code) }
                // A phone that was reset and paired again keeps its id: replace any old
                // list of its own blocks with what it really holds now.
                runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                        childBlockRepository.publish(
                            device.familyId,
                            device.deviceId,
                            preferences.childBlockedApps(),
                        )
                    }
                }
                _state.update { it.copy(loading = false, joinedFamilyName = device.familyName) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                _state.update { it.copy(loading = false, error = error.toUiText()) }
            }
        }
    }
}
