package com.tarek.tekanet.ui.parent

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.core.UiText
import com.tarek.tekanet.core.toUiText
import com.tarek.tekanet.data.model.AppInfo
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.model.UsageDay
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.AppInventoryRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.Dates
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Every app on one device, with its face, its name and today's usage.
 *
 * The list comes from the device itself, the icons come with it and are cached here, and
 * today's numbers come from the usage document, so one screen shows all three.
 */
@HiltViewModel
class DeviceAppsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sessionRepository: SessionRepository,
    private val inventoryRepository: AppInventoryRepository,
    private val usageRepository: UsageRepository,
    private val familyRepository: FamilyRepository,
) : ViewModel() {

    val deviceId: String = savedStateHandle.get<String>("deviceId").orEmpty()

    data class AppRow(
        val info: AppInfo,
        val todayBytes: Long,
        val png: String?,
    )

    data class UiState(
        val loading: Boolean = true,
        val inventoryLoaded: Boolean = false,
        val apps: List<AppInfo> = emptyList(),
        val icons: Map<String, String> = emptyMap(),
        val usage: Map<String, AppUsage> = emptyMap(),
        val query: String = "",
        val showSystem: Boolean = false,
        /** When this phone last reported anything, for the "this list may be old" line. */
        val lastSeenAt: Long = 0L,
        /** The list is real but the phone has gone quiet since it sent it. */
        val stale: Boolean = false,
        val error: UiText? = null,
        val rows: List<AppRow> = emptyList(),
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
                inventoryRepository.observeIcons(deviceId)
                    .catch { }
                    .collect { icons ->
                        _state.update { it.copy(icons = icons.associate { icon -> icon.packageName to icon.png }) }
                        rebuild()
                    }
            }
            // The list is only as fresh as the phone that sent it. A phone that stopped
            // reporting keeps a list that looks current, so the age of the last report is
            // watched here and said out loud on the screen.
            viewModelScope.launch {
                familyRepository.observeDevice(familyId, deviceId)
                    .catch { }
                    .collect { device ->
                        val lastSeen = device?.lastSeenAt ?: 0L
                        val stale = lastSeen > 0L &&
                            System.currentTimeMillis() - lastSeen > STALE_AFTER_MILLIS
                        _state.update { it.copy(lastSeenAt = lastSeen, stale = stale) }
                    }
            }
            viewModelScope.launch {
                usageRepository.observeDay(familyId, deviceId, com.tarek.tekanet.core.TrustedClock.dayKey())
                    .catch { }
                    .collect { day -> _state.update { it.copy(usage = day?.apps.orEmpty().associateBy { app -> app.packageName }) }; rebuild() }
            }
            inventoryRepository.observeInventory(familyId, deviceId)
                .catch { _state.update { it.copy(loading = false, inventoryLoaded = false) } }
                .collect { inventory ->
                    _state.update {
                        it.copy(
                            apps = inventory?.apps.orEmpty(),
                            inventoryLoaded = inventory != null,
                            loading = false,
                        )
                    }
                    rebuild()
                    // Only the icons this phone does not already hold are fetched.
                    if (!inventory?.apps.isNullOrEmpty()) {
                        viewModelScope.launch {
                            runCatching {
                                inventoryRepository.refreshIcons(
                                    familyId = familyId,
                                    deviceId = deviceId,
                                    // The apps that used data today first: those are the
                                    // icons the parent is about to look at.
                                    packages = inventory!!.apps
                                        .map { app -> app.packageName }
                                        .sortedByDescending { pkg ->
                                            _state.value.usage[pkg]?.totalBytes ?: 0L
                                        },
                                )
                            }
                        }
                    }
                }
        }
    }

    private companion object {
        /** Two missed daily reports, or a phone that has been off for a day. */
        const val STALE_AFTER_MILLIS = 24L * 60L * 60L * 1000L
    }

    fun setQuery(value: String) {
        _state.update { it.copy(query = value) }
        rebuild()
    }

    fun setShowSystem(value: Boolean) {
        _state.update { it.copy(showSystem = value) }
        rebuild()
    }

    fun refresh() {
        if (familyId.isBlank() || deviceId.isBlank()) return
        viewModelScope.launch {
            runCatching {
                inventoryRepository.refreshIcons(
                    familyId = familyId,
                    deviceId = deviceId,
                    packages = _state.value.apps.map { it.packageName },
                )
            }
        }
    }

    private fun rebuild() {
        _state.update { current ->
            val query = current.query.trim()
            val rows = current.apps
                .asSequence()
                // The same rule as the child's list; a used or searched app always shows.
                .filter { info ->
                    current.showSystem || query.isNotEmpty() || !info.system ||
                        (current.usage[info.packageName]?.totalBytes ?: 0L) > 0L
                }
                .filter { info ->
                    com.tarek.tekanet.domain.SearchText.matches(query, info.label, info.packageName)
                }
                .map { info ->
                    val usage = current.usage[info.packageName]
                    AppRow(
                        info = info,
                        todayBytes = usage?.totalBytes ?: 0L,
                        png = current.icons[info.packageName],
                    )
                }
                // Most data first, then alphabetical.
                .sortedWith(
                    compareByDescending<AppRow> { it.todayBytes }
                        .thenBy { it.info.label },
                )
                .toList()
            current.copy(rows = rows)
        }
    }
}
