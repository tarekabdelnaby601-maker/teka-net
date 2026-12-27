package com.tarek.tekanet.ui.parent

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.CommandType
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.CommandRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One page of one device's controls. Every page reads the same settings document and
 * writes back only what the parent actually changed on it.
 */
@HiltViewModel
class DeviceSectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val commandRepository: CommandRepository,
    private val familyRepository: FamilyRepository,
) : ViewModel() {

    val deviceId: String = savedStateHandle.get<String>("deviceId").orEmpty()
    val section: DeviceSection = DeviceSection.fromKey(savedStateHandle.get<String>("section"))

    data class UiState(
        val loading: Boolean = true,
        val settingsLoaded: Boolean = false,
        val settings: DeviceSettings = DeviceSettings(),
        val device: DeviceDoc? = null,
        val saving: Boolean = false,
        val saved: Boolean = false,
        /** Something was changed here and has not been written yet. */
        val dirty: Boolean = false,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            if (familyId.isBlank() || deviceId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            viewModelScope.launch {
                familyRepository.observeDevices(familyId)
                    .catch { }
                    .collect { devices ->
                        _state.update { it.copy(device = devices.firstOrNull { it.deviceId == deviceId }) }
                    }
            }
            settingsRepository.observe(familyId, deviceId)
                .catch { }
                .collect { settings ->
                    _state.update {
                        it.copy(
                                settings = if (it.dirty) it.settings else settings,
                                loading = false,
                                settingsLoaded = true,
                            )
                    }
                }
        }
    }

    /**
     * Reads the device's settings from the family's document.
     *
     * It used to read the local cache, which returns defaults when there is nothing
     * cached: the page then showed those defaults as the phone's settings, and a later
     * save diffed them against the live document and turned the child's real quota or
     * blocking off. settingsLoaded stays false when the read fails, which is what stops a
     * save from writing anything.
     */
    fun retry() {
        if (familyId.isBlank() || deviceId.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { settingsRepository.read(familyId, deviceId) }
                .onSuccess { settings ->
                    if (settings == null) {
                        _state.update { it.copy(loading = false, error = null) }
                    } else {
                        _state.update {
                            it.copy(
                                settings = if (it.dirty) it.settings else settings,
                                loading = false,
                                settingsLoaded = true,
                            )
                        }
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = error.toUiText()) }
                }
        }
    }

    /** The keys this screen changed, so the save writes them and nothing else. */
    private val touchedKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** One background save at a time: ON_PAUSE and ON_STOP both fire, and both wrote. */
    private val backgroundSave = java.util.concurrent.atomic.AtomicBoolean(false)

    /** A snapshot that can be handed to another thread without racing the edit. */
    private fun takeTouched(): Set<String> = synchronized(touchedKeys) { touchedKeys.toSet() }

    /**
     * Clears only the keys that were written.
     *
     * Clearing the whole set after a write dropped an edit made while the write was in
     * flight: it was never in that write, and then the screen said اتحفظ with dirty=false.
     */
    private fun clearTouched(taken: Set<String>) = synchronized(touchedKeys) {
        touchedKeys.removeAll(taken)
    }


    fun edit(transform: (DeviceSettings) -> DeviceSettings) {
        _state.update { current ->
            val next = transform(current.settings)
            touchedKeys.addAll(next.changedFrom(current.settings).keys)
            current.copy(settings = next, saved = false, dirty = true)
        }
    }

    fun save(onSaved: (() -> Unit)? = null) {
        // Never write defaults over a device's real settings.
        if (!_state.value.settingsLoaded) {
            onSaved?.invoke()
            return
        }
        if (familyId.isBlank() || deviceId.isBlank()) {
            onSaved?.invoke()
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                // Only the keys this screen touched: its copy of the settings is from the
                // moment it opened, and writing the whole of it put stale values back over
                // whatever another screen changed in between.
                val taken = takeTouched()
                settingsRepository.write(
                    familyId,
                    deviceId,
                    _state.value.settings,
                    changedKeys = taken,
                )
                clearTouched(taken)
                // Written is saved: a refused reload command is not a failed save, and
                // saying so put the parent back on the page with the change already stored.
                runCatching { commandRepository.send(familyId, deviceId, CommandType.RELOAD_SETTINGS) }
                _state.update {
                    // Anything moved while the write was in flight is still unsaved.
                    it.copy(saving = false, saved = true, dirty = takeTouched().isNotEmpty())
                }
                onSaved?.invoke()
            } catch (error: Throwable) {
                // Left on the page with the error visible: leaving now would discard the
                // edit and say nothing about it.
                _state.update { it.copy(saving = false, error = error.toUiText()) }
            }
        }
    }


    /**
     * Saves from a scope that outlives this view model.
     *
     * The app lock is drawn on pause, which cuts the graph and clears this view model with
     * it, so a write launched on [viewModelScope] was cancelled by the very lock that
     * arrived right after it: the switch went back to whatever the document said and the
     * parent saw a change that had never been written.
     */
    fun saveFromBackground() {
        if (!_state.value.settingsLoaded || !_state.value.dirty) return
        val keys = takeTouched()
        if (keys.isEmpty() || familyId.isBlank() || deviceId.isBlank()) return
        // Pause and stop both call this, and the second call has nothing left to write.
        if (!backgroundSave.compareAndSet(false, true)) return
        val snapshot = _state.value.settings
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            try {
                runCatching {
                    settingsRepository.write(familyId, deviceId, snapshot, changedKeys = keys)
                }.onSuccess {
                    clearTouched(keys)
                    // Written is saved: the page must not keep offering to save it - but an
                    // edit made while this write was in flight is still unsaved.
                    _state.update { it.copy(saved = true, dirty = takeTouched().isNotEmpty()) }
                    runCatching { commandRepository.send(familyId, deviceId, CommandType.RELOAD_SETTINGS) }
                }
            } finally {
                backgroundSave.set(false)
            }
        }
    }

    /**
     * Leaves the page, writing first if anything was changed.
     *
     * The section pages kept their edits in this view model and only wrote them from the
     * save button, so going back discarded a change the parent had already made and shown
     * as made. The write runs here, before the page is popped, so it is not cancelled by
     * the navigation that follows it.
     */
    fun saveAndExit(onDone: () -> Unit) {
        if (!_state.value.dirty) {
            onDone()
            return
        }
        save(onSaved = onDone)
    }
}
