package com.tarek.tekanet.ui.parent

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.CommandType
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.QuotaAction
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.AppInventoryRepository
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
 * The Feature Control screen: every switch the spec asks for, all off by default, one
 * device at a time or the whole family at once.
 */
@HiltViewModel
class FeatureControlViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val familyRepository: FamilyRepository,
    private val commandRepository: CommandRepository,
    private val inventoryRepository: AppInventoryRepository,
) : ViewModel() {

    val deviceId: String = savedStateHandle.get<String>("deviceId").orEmpty()

    data class UiState(
        val loading: Boolean = true,
        /** True once the device's real settings have arrived, not the defaults. */
        val settingsLoaded: Boolean = false,
        val settings: DeviceSettings = DeviceSettings(),
        val devices: List<DeviceDoc> = emptyList(),
        val applyToAll: Boolean = false,
        val saving: Boolean = false,
        val saved: Boolean = false,
        /** Something was changed here and has not been written yet. */
        val dirty: Boolean = false,
        /** Devices whose app lists were left alone because their list never arrived. */
        val applySkipped: List<String> = emptyList(),
        /** The package the family pays for, in MB. Family-wide, never enforced. */
        val packageMb: Int = 0,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""
    private var parentDeviceId: String = ""

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            parentDeviceId = session.deviceId
            if (familyId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            // Its own coroutine: a snapshot listener never completes, so collecting it
            // inline here blocked everything below it, including the settings read. That
            // is why this page could sit on defaults forever.
            viewModelScope.launch {
                familyRepository.observeDevices(familyId)
                    .catch { }
                    .collect { devices -> _state.update { it.copy(devices = devices) } }
            }
            if (deviceId.isNotBlank()) {
                viewModelScope.launch {
                    runCatching { settingsRepository.read(familyId, parentDeviceId) }
                        .getOrNull()
                        ?.let { parent -> _state.update { it.copy(packageMb = parent.packageMb) } }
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
            } else {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    /** Reads the settings once more, for the retry on a screen that never loaded. */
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

    /**
     * The keys this screen changed, so a save writes them and not the whole document.
     *
     * Synchronized: edit() touches it on the main thread and the background save reads and
     * clears it on IO, and a plain HashSet walked by one thread while the other adds is a
     * ConcurrentModificationException on the way out of the screen.
     */
    private val touchedKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** A snapshot that can be handed to another thread without racing the edit. */
    private fun takeTouched(): Set<String> = synchronized(touchedKeys) { touchedKeys.toSet() }

    private fun clearTouched(taken: Set<String>) = synchronized(touchedKeys) {
        touchedKeys.removeAll(taken)
    }

    fun edit(transform: (DeviceSettings) -> DeviceSettings) {
        _state.update { current ->
            val next = transform(current.settings)
            // Collected here, from what the parent moved. Diffing against the cached copy
            // sent every key that differs from a default for a device it had never read.
            touchedKeys += next.changedFrom(current.settings).keys
            current.copy(settings = next, saved = false, dirty = true)
        }
    }

    /**
     * The settings to write to one device, with its app lists kept to apps it really has.
     *
     * "Apply to all devices" copied package names to every phone, which is how a block
     * landed on a device that never had the app - and then the tunnel on that phone cut
     * for a package that was not there. A phone whose list has never arrived gets the
     * switches only; its own app lists are left exactly as they were.
     */
    /**
     * Writes what the parent moved as the app leaves the screen.
     *
     * The app lock is drawn on pause and cuts the graph, so a write started in
     * [viewModelScope] was cancelled by the lock that followed it and the switches came back
     * as they were.
     */
    fun saveFromBackground() {
        if (!_state.value.settingsLoaded || !_state.value.dirty) return
        val family = familyId
        if (family.isBlank()) return
        val touched = takeTouched()
        if (touched.isEmpty()) return
        val targets = if (_state.value.applyToAll) {
            _state.value.devices
                .filter { it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD }
                .map { it.deviceId }
        } else {
            listOf(deviceId)
        }.filter { it.isNotBlank() }
        // Apply-to-all with the device list not yet arrived is not "nothing to do": it is a
        // switch the parent moved and a write with nowhere to go. The page stays dirty and
        // still offers the save, instead of quietly calling it saved.
        if (targets.isEmpty()) return
        // Pause and stop both call this, and the second call has nothing left to write.
        if (!backgroundSave.compareAndSet(false, true)) return
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            try {
                val skipped = mutableListOf<String>()
                var landed = 0
                targets.forEach { target ->
                    val settings = settingsFor(family, target, skipped) ?: return@forEach
                    val written = runCatching {
                        settingsRepository.write(family, target, settings, changedKeys = touched)
                    }
                    if (written.isSuccess) {
                        landed++
                        runCatching { commandRepository.send(family, target, CommandType.RELOAD_SETTINGS) }
                    }
                }
                if (landed > 0) {
                    // Written is saved: the keys this save took are cleared, so the next
                    // pause does not write them again and the page stops offering to save.
                    // Anything moved while the write was in flight stays dirty.
                    clearTouched(touched)
                    _state.update { it.copy(saved = true, dirty = takeTouched().isNotEmpty()) }
                }
            } finally {
                backgroundSave.set(false)
            }
        }
    }

    /** One save from the background at a time. */
    private val backgroundSave = java.util.concurrent.atomic.AtomicBoolean(false)

    private suspend fun settingsFor(
        familyId: String,
        deviceId: String,
        skipped: MutableList<String>,
    ): DeviceSettings? {
        // The phone being edited keeps its own cut, mode and line size: a save made to flip
        // a monitoring switch used to set that child's cutMode to MANUAL and blank the
        // package, which silently stopped the quota from ever cutting. Only the OTHER
        // phones in an apply-to-all get those fields cleared, so a cut here cannot travel
        // to a sibling.
        // Each target keeps its OWN cut, mode and line size. Writing this phone's values onto
        // a sibling is how a save made for a monitoring switch turned a sibling's AUTO quota
        // into MANUAL, which means nothing cuts it any more, and how a cut here travelled.
        val viewed = _state.value.settings
        val base = if (deviceId == this.deviceId) {
            viewed
        } else {
            val theirs = runCatching { settingsRepository.read(familyId, deviceId) }.getOrNull()
            if (theirs == null) {
                // Cannot read it: write NOTHING for this target. The invented document this
                // used to return still carried the viewed phone's blocked apps, whitelist
                // and per-app limits, so a failed read replaced a sibling's own block list
                // with another child's and left it un-cut in the same write.
                skipped += _state.value.devices.firstOrNull { it.deviceId == deviceId }
                    ?.displayName ?: deviceId
                return null
            }
            theirs.copy(
                monitoringEnabled = viewed.monitoringEnabled,
                syncEnabled = viewed.syncEnabled,
                foregroundOnly = viewed.foregroundOnly,
                wifiQuotaEnabled = viewed.wifiQuotaEnabled,
                wifiQuotaMb = viewed.wifiQuotaMb,
                checkEveryMinutes = viewed.checkEveryMinutes,
                wifiQuotaAction = viewed.wifiQuotaAction,
                blockedApps = theirs.blockedApps,
                whitelist = theirs.whitelist,
                perAppDataLimitsMb = theirs.perAppDataLimitsMb,
                perAppDataLimitsEnabled = theirs.perAppDataLimitsEnabled,
            )
        }
        val inventory = runCatching { inventoryRepository.inventoryOnce(familyId, deviceId) }
            .getOrNull()
        // An inventory document that exists but parses to an empty app list is the same
        // hazard as a missing one: installed = emptySet() stripped every block and limit for
        // that phone on a save made to flip one switch.
        if (inventory == null || inventory.apps.isEmpty()) {
            // The phone being edited writes its switches and leaves the app lists exactly as
            // they are stored: a newly paired phone has no inventory until its first sync,
            // and with no inventory at all this screen could not save anything at all.
            if (deviceId == this.deviceId) return base
            // A sibling: the inventory is what its app lists are filtered against, so
            // without it the only safe answer is to write nothing. Substituting an empty
            // list cleared a child's real blocks on a save made to flip one switch.
            skipped += _state.value.devices.firstOrNull { it.deviceId == deviceId }?.displayName
                ?: deviceId
            return null
        }
        val installed = inventory.apps.map { it.packageName }.toSet()
        return base.copy(
            blockedApps = base.blockedApps.filter { it in installed },
            whitelist = base.whitelist.filter { it in installed },
            perAppDataLimitsMb = base.perAppDataLimitsMb.filterKeys { it in installed },
        )
    }

    /**
     * The package size, in GB as typed, stored in MB.
     *
     * It lives on the parent's own device document because it belongs to the family, not
     * to one phone, and because nothing enforces it: it is the size of the line, and the
     * dashboard compares it with what the phones measured.
     */
    fun setQuotaAction(action: QuotaAction) = edit { it.copy(wifiQuotaAction = action) }
    fun setApplyToAll(value: Boolean) = _state.update { it.copy(applyToAll = value) }

    fun save(onSaved: (() -> Unit)? = null) {
        if (!_state.value.settingsLoaded) {
            onSaved?.invoke()
            return
        }
        val familyId = familyId
        if (familyId.isBlank()) {
            onSaved?.invoke()
            return
        }
        val targets = if (_state.value.applyToAll) {
            _state.value.devices.filter { it.role == com.tarek.tekanet.data.model.DeviceRole.CHILD }.map { it.deviceId }
        } else {
            listOf(deviceId)
        }.filter { it.isNotBlank() }
        // Nothing to write to: with the switch on and no children, save did nothing at all
        // and the screen said nothing either, so the parent was left with a switch in its
        // new position and no document behind it.
        if (targets.isEmpty() && _state.value.applyToAll) {
            _state.update { it.copy(error = UiText.Res(R.string.features_apply_all_empty)) }
            onSaved?.invoke()
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null, applySkipped = emptyList()) }
            try {
                val skipped = mutableListOf<String>()
                // Taken once, before the loop: per target it re-read a set that the first
                // write had already cleared, so the second target was written with no keys.
                val touched = takeTouched()
                var failed = 0
                var landed = 0
                targets.forEach { target ->
                    // Per target, and the write separated from the reload: one failure used
                    // to abandon every target after it, and a failed reload reported a save
                    // that had landed as failed.
                    val settings = settingsFor(familyId, target, skipped) ?: return@forEach
                    // The keys the parent moved, not everything that differs from the
                    // stored copy: a screen that opened minutes ago must not write back the
                    // areas it did not touch.
                    val written = runCatching {
                        settingsRepository.write(familyId, target, settings, changedKeys = touched)
                    }
                    if (written.isFailure) {
                        failed++
                        return@forEach
                    }
                    landed++
                    runCatching { commandRepository.send(familyId, target, CommandType.RELOAD_SETTINGS) }
                }
                if (failed == 0 && landed > 0) clearTouched(touched)
                _state.update {
                    it.copy(
                        saving = false,
                        // Nothing written is not saved: with apply-to-all on and an empty
                        // target list the screen said اتحفظ while no document changed.
                        saved = failed == 0 && landed > 0,
                        // Only clean when nothing new arrived while the write was going.
                        dirty = if (failed == 0 && landed > 0) {
                            takeTouched().isNotEmpty()
                        } else {
                            it.dirty
                        },
                        applySkipped = skipped,
                        // Nothing landed and something was skipped is a failure the parent
                        // has to see, not a quiet no-op with the switch left in its new
                        // position.
                        error = if (failed > 0 || (landed == 0 && skipped.isNotEmpty())) {
                            UiText.Res(R.string.settings_save_failed)
                        } else {
                            null
                        },
                    )
                }
                // The switches the parent moved were only ever local until a document was
                // written: with nothing written, the screen has to go back to what is
                // stored rather than keep an edit that never happened.
                if (landed == 0) runCatching { retry() }
                onSaved?.invoke()
            } catch (error: Throwable) {
                // Left on the page with the error: leaving now would drop the edit and say
                // nothing about it.
                _state.update { it.copy(saving = false, error = error.toUiText()) }
            }
        }
    }

    /** Leaves the page, writing first if anything was changed. */
    fun saveAndExit(onDone: () -> Unit) {
        if (!_state.value.dirty) {
            onDone()
            return
        }
        save(onSaved = onDone)
    }
}
