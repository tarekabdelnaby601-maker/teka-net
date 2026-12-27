package com.tarek.tekanet.ui.parent

import androidx.lifecycle.ViewModel
import com.tarek.tekanet.R
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.DeviceDoc
import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The package, broken down by phone.
 *
 * Two kinds of number live on this screen and they are never mixed: the package size is
 * what the parent typed, and every consumption figure is what that phone measured on
 * Wi-Fi and published. A device's own quota is a third thing again, and it is the only
 * one anything cuts on.
 */
@HiltViewModel
class PackageViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: FamilyRepository,
    private val settingsRepository: com.tarek.tekanet.data.repository.SettingsRepository,
) : ViewModel() {

    data class Row(
        val deviceId: String,
        val name: String,
        /** The parent's own phone: measured, never cut, no quota. */
        val isParent: Boolean,
        val monthBytes: Long,
        val quotaOn: Boolean,
        val quotaMb: Int,
        val usageAccessGranted: Boolean,
        val online: Boolean,
        /** False when the phone's number is from an earlier month, so it is not this month's use. */
        val monthFresh: Boolean = true,
    ) {
        val quotaBytes: Long get() = if (quotaOn && quotaMb > 0) quotaMb.toLong() * 1_000_000L else 0L
        val remainingBytes: Long get() = (quotaBytes - monthBytes).coerceAtLeast(0L)
        val overQuota: Boolean get() = quotaBytes > 0L && monthBytes >= quotaBytes
    }

    data class UiState(
        val loading: Boolean = true,
        val packageMb: Int = 0,
        val measuredBytes: Long = 0L,
        /** Any row for this month: no row is unread, not zero. */
        val monthMeasured: Boolean = false,
        val rows: List<Row> = emptyList(),
        val parentUsageGranted: Boolean = true,
        /** What he is typing, in GB. Written only when he saves. */
        val packageDraftGb: Int = 0,
        /** True once he has typed: a devices emission must not overwrite what he typed. */
        val draftDirty: Boolean = false,
        val saving: Boolean = false,
        val saved: Boolean = false,
        val error: UiText? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val session = sessionRepository.current()
            val familyId = session.familyId.orEmpty()
            if (familyId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            familyRepository.observeDevices(familyId)
                .catch { error -> _state.update { it.copy(loading = false, error = error.toUiText()) } }
                .collect { devices -> _state.update { stateFor(devices, session.deviceId) } }
        }
    }

    /** Reads the family again after a failed load. */
    fun retry() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull()
                ?: return@launch
            val familyId = session.familyId.orEmpty()
            if (familyId.isBlank()) {
                _state.update { it.copy(loading = false) }
                return@launch
            }
            // Server, not cache: the package breakdown missed a phone paired since.
            runCatching { familyRepository.fetchDevicesOnce(familyId) }
                .onSuccess { devices -> _state.update { stateFor(devices, session.deviceId) } }
                .onFailure { error ->
                    _state.update { it.copy(loading = false, error = error.toUiText()) }
                }
        }
    }

    /** The typed size, in GB. A keystroke is not a write. */
    fun setPackageDraft(gb: Int) {
        _state.update {
            it.copy(packageDraftGb = gb.coerceAtLeast(0), draftDirty = true, saved = false)
        }
    }

    /**
     * Writes the typed size as the app leaves the screen.
     *
     * Detached from [viewModelScope] on purpose: the lock clears this view model on pause,
     * and a write on that scope was cancelled before it landed.
     */
    fun saveFromBackground() {
        if (!_state.value.draftDirty) return
        val gb = _state.value.packageDraftGb
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch {
            val session = runCatching { sessionRepository.current() }.getOrNull() ?: return@launch
            val familyId = session.familyId.orEmpty()
            val deviceId = session.deviceId
            if (familyId.isBlank() || deviceId.isBlank()) return@launch
            // The same three states as the button: a main device whose document has no
            // settings yet is a document this screen may write, and returning here made
            // the background save give up silently on exactly the phone it was added for.
            val document = runCatching {
                settingsRepository.documentState(familyId, deviceId)
            }.getOrNull()
            val current = when (document) {
                is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Settings ->
                    document.settings
                com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.NoSettings ->
                    com.tarek.tekanet.data.model.DeviceSettings()
                else -> return@launch
            }
            runCatching {
                settingsRepository.write(
                    familyId,
                    deviceId,
                    current.copy(packageMb = gb * 1000),
                    changedKeys = setOf("packageMb"),
                )
            }
        }
    }

    /** One write per save, to the parent's own document, where the family's size lives. */
    fun savePackage(onSaved: (() -> Unit)? = null) {
        val gb = _state.value.packageDraftGb
        viewModelScope.launch {
            val session = runCatching { sessionRepository.current() }.getOrNull() ?: return@launch
            val familyId = session.familyId.orEmpty()
            val deviceId = session.deviceId
            if (familyId.isBlank() || deviceId.isBlank()) {
                onSaved?.invoke()
                return@launch
            }
            _state.update { it.copy(saving = true, saved = false) }
            // The main device's own document starts with no settings at all: refusing here
            // made the family size impossible to save on a fresh install, and writing this
            // one key is what creates them. A document that could not be read still aborts:
            // a default copy would rewrite every other key the phone had.
            val document = runCatching {
                settingsRepository.documentState(familyId, deviceId)
            }.getOrNull()
            val current = when (document) {
                is com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.Settings ->
                    document.settings
                com.tarek.tekanet.data.repository.SettingsRepository.DocumentState.NoSettings ->
                    com.tarek.tekanet.data.model.DeviceSettings()
                else -> null
            }
            if (current == null) {
                // Aborted, not defaulted: writing a default document to change one field
                // rewrote every other key the phone had.
                _state.update {
                    it.copy(saving = false, error = UiText.Res(R.string.package_save_failed))
                }
                onSaved?.invoke()
                return@launch
            }
            val written = runCatching {
                settingsRepository.write(
                    familyId,
                    deviceId,
                    current.copy(packageMb = gb * 1000),
                    // One field, named: the rest of the document is not this screen's.
                    changedKeys = setOf("packageMb"),
                )
            }.isSuccess
            // "اتحفظ" over a failed write is a promise the app did not keep.
            _state.update {
                it.copy(
                    saving = false,
                    saved = written,
                    draftDirty = if (written) false else it.draftDirty,
                    // A failed write used to leave error null: the button just went back to
                    // its old state and nothing said the save had not landed.
                    error = if (written) null else UiText.Res(R.string.package_save_failed),
                )
            }
            onSaved?.invoke()
        }
    }

    /**
     * Leaves the page, writing first if the size was changed.
     *
     * The typed size lived in this view model until the save button, so going back threw
     * away a number the parent had already entered.
     */
    fun saveAndExit(onDone: () -> Unit) {
        if (!_state.value.draftDirty) {
            onDone()
            return
        }
        savePackage(onSaved = onDone)
    }

    private fun stateFor(devices: List<DeviceDoc>, parentDeviceId: String): UiState {
        // Children first, then the parent's own phone: the order the totals are read in.
        val ordered = devices.sortedWith(
            compareBy<DeviceDoc> { it.role != DeviceRole.CHILD }.thenBy { it.displayName },
        )
        val rows = ordered.map { device ->
            Row(
                deviceId = device.deviceId,
                name = device.displayName.ifBlank { device.deviceId },
                isParent = device.deviceId == parentDeviceId || device.role == DeviceRole.PARENT,
                monthBytes = device.monthBytes,
                // Blank is a phone that never published a month, which is not a phone that
                // used nothing: it shows a dash and stays out of the family total.
                // Short of days is not a complete month: the package card compared a
                // partial sum against the whole line.
                // Shown whenever the month has any row at all: requiring a row for every
                // day elapsed blanked a phone that was off for a week until the 1st.
                monthFresh = com.tarek.tekanet.domain.MonthCoverage.isShowable(
                    device.monthKey,
                    currentMonthKey(),
                    device.monthDays,
                ),
                quotaOn = device.deviceId != parentDeviceId && device.role != DeviceRole.PARENT &&
                    com.tarek.tekanet.domain.features.FeatureFlags.quotaOn(device.settings),
                quotaMb = com.tarek.tekanet.domain.DailyQuota.monthLimitMb(device.settings),
                usageAccessGranted = device.usageAccessGranted,
                online = device.online,
            )
        }
        val parent = devices.firstOrNull { it.deviceId == parentDeviceId }
        val storedMb = parent?.settings?.packageMb ?: 0
        return _state.value.copy(
            loading = false,
            packageMb = storedMb,
            // The field follows the stored value until he types. It used to reseed on every
            // devices emission, and a child rewrites its document every fifteen minutes: a
            // typed 100 GB snapped back, and while the field had focus the stepper showed
            // the typed digits while the state held the old number, so حفظ was disabled
            // with no explanation.
            packageDraftGb = if (_state.value.draftDirty) _state.value.packageDraftGb else storedMb / 1000,
            // Last month's number is not this month's use: it stays out of the family total.
            measuredBytes = rows.filter { row -> row.monthFresh }.sumOf { row -> row.monthBytes },
            monthMeasured = rows.any { row -> row.monthFresh },
            rows = rows,
            parentUsageGranted = parent?.usageAccessGranted ?: false,
        )
    }

    /** "2026-12": the month the package card is about. */
    private fun currentMonthKey(): String =
        com.tarek.tekanet.core.TrustedClock.monthKey()
}
