package com.tarek.tekanet.ui.features

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.domain.features.FeatureFlags
import com.tarek.tekanet.domain.features.FeatureId
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The per-feature switches for this phone.
 *
 * Ten areas, one switch each. A feature that goes wrong can be switched off while the rest
 * of the app keeps working, and the tunnel, the check and the screens all read the same
 * answer, so a switch that is off is off everywhere.
 *
 * The stored list is the areas that are OFF, and an empty list means every feature is on:
 * that is the shape an existing family already has, so nothing has to be migrated and a
 * phone that never opens this screen keeps everything it had.
 */
@HiltViewModel
class PerFeatureViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    data class Switch(
        val id: FeatureId,
        val on: Boolean,
    )

    data class UiState(
        val loading: Boolean = true,
        /** True once the phone's real document has been read, not the defaults. */
        val loaded: Boolean = false,
        val switches: List<Switch> = emptyList(),
        val saving: Boolean = false,
        /** This phone cannot write its own settings: only the main device can. */
        val notAllowed: Boolean = false,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var deviceId: String = ""
    private var settings: DeviceSettings = DeviceSettings()

    init {
        load()
    }

    /**
     * Reads the session and follows this phone's settings.
     *
     * Also what the retry button calls: it promised a second read and did nothing at all.
     */
    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, notAllowed = false) }
            val session = runCatching { sessionRepository.current() }.getOrNull()
            familyId = session?.familyId.orEmpty()
            deviceId = session?.deviceId.orEmpty()
            // The parent's document is the parent's to write: on a child phone every switch
            // here was refused by the rules and snapped back with an error.
            if (familyId.isBlank() || deviceId.isBlank() || sessionRepository.isReallyChild()) {
                _state.update { it.copy(loading = false, notAllowed = true) }
                return@launch
            }
            settingsRepository.observe(familyId, deviceId)
                .catch { }
                .collect { updated ->
                    settings = updated
                    _state.update {
                        it.copy(
                            loading = false,
                            loaded = true,
                            switches = updated.toSwitches(),
                        )
                    }
                }
        }
    }

    private fun DeviceSettings.toSwitches(): List<Switch> =
        // Only the switches something reads. ALERTS and FORCED_UPDATE have no code behind
        // them yet: a switch that looks live and changes nothing is exactly what this screen
        // must not offer, so the rows are gone until they are wired.
        ENFORCED_SWITCHES.map { id -> Switch(id = id, on = FeatureFlags.isOn(this, id)) }

    private companion object {
        val ENFORCED_SWITCHES: List<FeatureId> = FeatureFlags.switchable
    }

    /**
     * Turns one area on or off, and writes it straight away.
     *
     * A switch is an instruction to this phone's own document, not a draft waiting for a
     * save button: the screen has no save button, so a change that stayed local would look
     * applied and change nothing.
     */
    fun set(id: FeatureId, on: Boolean) {
        val current = _state.value
        if (!current.loaded || current.saving) return
        val before = settings
        val updated = FeatureFlags.withSwitch(settings, id, on)
        // The keys this switch moved, so a stale copy of another area is never written back.
        val touched = updated.changedFrom(before).keys
        settings = updated
        _state.update {
            it.copy(switches = updated.toSwitches(), saving = true, error = null)
        }
        viewModelScope.launch {
            runCatching { settingsRepository.write(familyId, deviceId, updated, changedKeys = touched) }
                .onFailure { error ->
                    // Put back: a switch drawn as written over a document that refused the
                    // write is the same lie as a switch that does nothing.
                    _state.update { it.copy(error = error.toUiText(), saving = false) }
                    runCatching { settingsRepository.read(familyId, deviceId) }.getOrNull()
                        ?.let { stored ->
                            settings = stored
                            _state.update { it.copy(switches = stored.toSwitches()) }
                        }
                }
                .onSuccess { _state.update { it.copy(saving = false) } }
        }
    }

    /** One line per area, for the summary under the switches. */
    fun offCount(): Int = _state.value.switches.count { !it.on }
}
