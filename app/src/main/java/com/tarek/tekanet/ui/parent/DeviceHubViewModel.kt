package com.tarek.tekanet.ui.parent

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.CommandType
import com.tarek.tekanet.data.model.CutMode
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceSettings
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.CommandRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.SettingsRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.Dates
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The device hub: who this phone is, how today looks, and a way into each area.
 *
 * Deliberately light. It reads the device document, its settings and today's usage, and
 * nothing else; the charts, alerts and app list live on the pages behind the buttons.
 */
@HiltViewModel
class DeviceHubViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    private val usageRepository: UsageRepository,
    private val familyRepository: FamilyRepository,
    private val commandRepository: CommandRepository,
    private val childBlockRepository: com.tarek.tekanet.data.repository.ChildBlockRepository,
    private val inventoryRepository: com.tarek.tekanet.data.repository.AppInventoryRepository,
) : ViewModel() {

    /** The parent's own block, which holds whatever the child does with his. */
    fun setParentBlock(packageName: String, on: Boolean) {
        viewModelScope.launch {
            updateSettings {
                val next = if (on) (it.blockedApps + packageName).distinct() else it.blockedApps - packageName
                it.copy(blockedApps = next)
            }
        }
    }

    /** Stops the store and cloud backup apps, only those this phone actually has. */
    fun setBlockUpdates(on: Boolean) {
        viewModelScope.launch {
            val installed = runCatching {
                inventoryRepository.inventoryOnce(familyId, deviceId)?.apps.orEmpty()
                    .map { it.packageName }.toSet()
            }.getOrDefault(emptySet())
            updateSettings {
                val next = if (on) {
                    (it.blockedApps + UPDATE_AND_BACKUP_APPS.filter(installed::contains)).distinct()
                } else {
                    it.blockedApps - UPDATE_AND_BACKUP_APPS
                }
                it.copy(blockedApps = next)
            }
        }
    }

    private fun faster(minutes: Int) =
        if (minutes == com.tarek.tekanet.domain.CheckInterval.DEFAULT_MINUTES) 5 else minutes

    fun setHomeSsid(name: String) {
        val home = name.trim()
        viewModelScope.launch {
            // Checks every 5 minutes from here on, unless another interval was chosen.
            updateSettings { it.copy(homeSsid = home, checkEveryMinutes = faster(it.checkEveryMinutes)) }
            // One home network for the whole family: every other phone gets the same name.
            if (familyId.isBlank()) return@launch
            runCatching {
                familyRepository.observeDevices(familyId).first()
                    .filter { it.deviceId != deviceId && it.settings.homeSsid != home }
                    .forEach { other ->
                        runCatching {
                            settingsRepository.write(
                                familyId,
                                other.deviceId,
                                other.settings.copy(
                                    homeSsid = home,
                                    checkEveryMinutes = faster(other.settings.checkEveryMinutes),
                                ),
                                changedKeys = setOf("homeSsid", "checkEveryMinutes"),
                            )
                            commandRepository.send(familyId, other.deviceId, CommandType.RELOAD_SETTINGS)
                        }
                    }
            }
        }
    }

    val deviceId: String = savedStateHandle.get<String>("deviceId").orEmpty()

    data class UiState(
        val loading: Boolean = true,
        val settingsLoaded: Boolean = false,
        val settings: DeviceSettings = DeviceSettings(),
        val today: UsageDay? = null,
        val device: DeviceDoc? = null,
        val error: UiText? = null,
        val offline: Boolean = false,
        val saving: Boolean = false,
        val renameDraft: String = "",
        /** The last command: null none sent, 0 waiting, 1 arrived, 2 not confirmed yet. */
        val delivery: Int? = null,
        val renamed: Boolean = false,
        val removing: Boolean = false,
        val removed: Boolean = false,
        /** The document is gone: removed elsewhere, not merely offline. */
        val missing: Boolean = false,
        /** A device-list emission has arrived. The first one is the local cache and can be
         *  empty on a cleared cache or an offline open, which is not a removal. */
        val received: Boolean = false,
        /** The apps this phone cut off itself, from the copy it writes. */
        val childOwnBlocks: List<String> = emptyList(),
        /** False when that copy could not be read: not the same as an empty list. */
        val childOwnBlocksRead: Boolean = true,
        val childOwnNames: Map<String, String> = emptyMap(),
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var familyId: String = ""

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            familyId = session.familyId.orEmpty()
            if (familyId.isBlank() || deviceId.isBlank()) {
                _state.update { it.copy(loading = false, error = null) }
                return@launch
            }
            viewModelScope.launch {
                // The child writes this list and nothing read it: the parent had no way to
                // see what the phone itself had cut off.
                val own = childBlockRepository.fetch(familyId, deviceId)
                _state.update {
                    it.copy(childOwnBlocks = own.orEmpty(), childOwnBlocksRead = own != null)
                }
                val names = runCatching {
                    inventoryRepository.inventoryOnce(familyId, deviceId)?.apps.orEmpty()
                        .associate { it.packageName to it.label }
                }.getOrDefault(emptyMap())
                _state.update { it.copy(childOwnNames = names) }
            }
            viewModelScope.launch {
                familyRepository.observeDevices(familyId)
                    .catch { }
                    .collect { devices ->
                        val device = devices.firstOrNull { it.deviceId == deviceId }
                        _state.update { current ->
                            current.copy(
                                device = device,
                                // Only once something has arrived: with the first emission
                                // still pending, a null device drew the red offline warning
                                // on every open.
                                // A device already gone when the page opens is missing, not
                                // a live page: the switches would write to a document that
                                // does not exist. A device that was here and is now absent is
                                // offline - the read may be behind, and the screen tests
                                // missing first, so the old split made the offline branch
                                // unreachable and every gap read as "removed elsewhere".
                                offline = device == null && current.device != null,
                                // Only once a list has arrived, or when a non-empty list
                                // omits it: the first emission is the cache, and an empty
                                // cache told the parent a healthy phone had been removed.
                                missing = device == null &&
                                    (current.received || devices.isNotEmpty()),
                                received = true,
                                // Seed the field with the name it has now, once.
                                renameDraft = current.renameDraft.ifBlank {
                                    device?.displayName.orEmpty()
                                },
                            )
                        }
                    }
            }
            viewModelScope.launch {
                usageRepository.observeDay(familyId, deviceId, com.tarek.tekanet.core.TrustedClock.dayKey())
                    .catch { }
                    .collect { day -> _state.update { it.copy(today = day) } }
            }
            settingsRepository.observe(familyId, deviceId)
                .catch { }
                .collect { settings ->
                    _state.update {
                        it.copy(settings = settings, loading = false, settingsLoaded = true)
                    }
                }
        }
    }

    /** The mode decides who is allowed to cut this device's internet. */
    fun setCutMode(mode: CutMode) = updateSettings {
        // Going back to automatic clears the switch, so a device cannot sit there cut
        // by a switch the chosen mode says does nothing.
        it.copy(cutMode = mode, cutInternet = if (mode == CutMode.AUTO) false else it.cutInternet)
    }

    /** The device-wide switch. It only acts in manual mode, and it never expires. */
    fun setCutInternet(cut: Boolean) = updateSettings { it.copy(cutInternet = cut) }

    /**
     * Written straight to the document, because a cut is an instruction to a phone and
     * waiting for a save button would be the wrong shape for it. The device is told to
     * reload, so it applies within seconds.
     */
    private fun updateSettings(change: (DeviceSettings) -> DeviceSettings) {
        if (!_state.value.settingsLoaded) return
        if (familyId.isBlank() || deviceId.isBlank()) return
        val previous = _state.value.settings
        val updated = change(previous)
        if (updated == previous) return
        // Only the keys this switch moved: the copy in state was read when the screen
        // opened, so writing everything that differs from the document would put a stale
        // value back over whatever another screen changed in between.
        val touched = updated.changedFrom(previous).keys
        _state.update { it.copy(settings = updated, saving = true, error = null) }
        // On the app's scope, not this screen's: the parent's code lock clears this view
        // model on the next pause, and a cut he just made was cancelled by it - the switch
        // stayed on screen as set and the phone never received the instruction.
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            try {
                settingsRepository.write(familyId, deviceId, updated, changedKeys = touched)
                // The reload is how the phone hears about it, not the write itself: a
                // refused command used to roll the switch back and report a failure for a
                // setting that had already been saved.
                _state.update { it.copy(saving = false, delivery = 0) }
                val arrived = runCatching {
                    commandRepository.sendAndConfirm(familyId, deviceId, CommandType.RELOAD_SETTINGS)
                }.getOrDefault(false)
                _state.update { it.copy(delivery = if (arrived) 1 else 2) }
            } catch (error: Throwable) {
                // The page is put back. The switch was drawn as written and never rolled
                // back, so a failed write left the parent reading "النت مقطوع" over a phone
                // that was never cut.
                _state.update {
                    it.copy(settings = previous, saving = false, error = error.toUiText())
                }
            }
        }
    }

    /** The name this phone is shown under, everywhere. */
    fun setRenameDraft(value: String) {
        _state.update { it.copy(renameDraft = value.take(40), renamed = false) }
    }

    fun rename() {
        val name = _state.value.renameDraft.trim()
        if (name.isBlank() || familyId.isBlank() || deviceId.isBlank()) return
        viewModelScope.launch {
            runCatching { familyRepository.renameDevice(familyId, deviceId, name) }
                .onSuccess { _state.update { it.copy(renamed = true) } }
                .onFailure { error -> _state.update { it.copy(error = error.toUiText()) } }
        }
    }

    fun removeDevice() {
        if (familyId.isBlank() || deviceId.isBlank()) return
        viewModelScope.launch {
            _state.update { it.copy(removing = true, error = null) }
            runCatching { familyRepository.deleteDevice(familyId, deviceId) }
                .onSuccess { _state.update { it.copy(removing = false, removed = true) } }
                .onFailure { error ->
                    _state.update { it.copy(removing = false, error = error.toUiText()) }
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
        // The rest of the page listens live; the child's own blocks are read once.
        viewModelScope.launch {
            val own = childBlockRepository.fetch(familyId, deviceId) ?: return@launch
            _state.update { it.copy(childOwnBlocks = own, childOwnBlocksRead = true) }
            val names = runCatching {
                inventoryRepository.inventoryOnce(familyId, deviceId)?.apps.orEmpty()
                    .associate { it.packageName to it.label }
            }.getOrNull() ?: return@launch
            _state.update { it.copy(childOwnNames = names) }
        }
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching { settingsRepository.read(familyId, deviceId) }
                .onSuccess { settings ->
                    if (settings == null) {
                        _state.update { it.copy(loading = false, error = null) }
                    } else {
                        _state.update {
                            it.copy(settings = settings, loading = false, settingsLoaded = true)
                        }
                    }
                }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = error.toUiText()) }
                }
        }
    }
}

/** Store, GetApps, Photos, Drive and Xiaomi cloud: the usual quiet data eaters. */
val UPDATE_AND_BACKUP_APPS = setOf(
    "com.android.vending",
    "com.xiaomi.mipicks",
    "com.google.android.apps.photos",
    "com.google.android.apps.docs",
    "com.miui.cloudbackup",
    "com.miui.cloudservice",
)
