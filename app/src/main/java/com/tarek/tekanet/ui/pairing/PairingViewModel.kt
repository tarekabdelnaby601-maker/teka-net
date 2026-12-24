package com.tarek.tekanet.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.PairingCode
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class PairingViewModel @Inject constructor(
    private val familyRepository: FamilyRepository,
    private val sessionRepository: SessionRepository,
    firebase: com.tarek.tekanet.core.FirebaseProvider,
) : ViewModel() {

    private val backendConfigured: Boolean = firebase.isConfigured

    data class UiState(
        val loading: Boolean = true,
        val code: PairingCode? = null,
        val familyName: String = "",
        val devices: List<DeviceDoc> = emptyList(),
        val error: UiText? = null,
        /** No parent session or no family: no code can be made from here. */
        val notParent: Boolean = false,
        /**
         * This build has no Firebase configuration at all.
         *
         * Not the same as a network failure and not something the phone can fix: the app
         * was compiled without google-services.json, so every read and write has nowhere
         * to go. Said as itself, because "not configured on the server, talk to whoever
         * made the app" was a dead end for the person holding the phone.
         */
        val noBackend: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var devicesJob: Job? = null

    init {
        generateCode()
    }

    fun generateCode() {
        viewModelScope.launch {
            if (!backendConfigured) {
                // Nothing to attempt: there is no server in this build. Saying it once is
                // the whole fix; a write would only fail with a worse message.
                _state.update { it.copy(loading = false, noBackend = true, error = null) }
                return@launch
            }
            val session = sessionRepository.current()
            val familyId = session.familyId
            if (!session.isParent || familyId.isNullOrBlank()) {
                // Named as itself: this phone is not in a family, so there is nothing to
                // pair it with until it joins one.
                _state.update {
                    it.copy(
                        loading = false,
                        notParent = true,
                        error = UiText.Res(R.string.pairing_no_family),
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(loading = true, notParent = false, error = null, familyName = session.familyName.orEmpty())
            }
            observeDevices(familyId)

            try {
                val code = familyRepository.createPairingCode(
                    familyId = familyId,
                    familyName = session.familyName.orEmpty(),
                )
                _state.update { it.copy(loading = false, code = code) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                _state.update { it.copy(loading = false, error = error.toUiText()) }
            }
        }
    }

    private fun observeDevices(familyId: String) {
        if (devicesJob != null) return
        devicesJob = viewModelScope.launch {
            familyRepository.observeDevices(familyId)
                .catch { /* keep whatever was shown last */ }
                .collect { devices -> _state.update { it.copy(devices = devices) } }
        }
    }
}
