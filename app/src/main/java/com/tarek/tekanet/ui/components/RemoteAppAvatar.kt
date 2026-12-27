package com.tarek.tekanet.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.AppInventoryRepository
import com.tarek.tekanet.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Icons of apps that live on the children's phones, fetched once and cached. */
@HiltViewModel
class AppIconsViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: FamilyRepository,
    private val inventoryRepository: AppInventoryRepository,
) : ViewModel() {
    val icons = inventoryRepository.observeAllIcons()
        .map { list -> list.associate { it.packageName to it.png } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val asked = mutableSetOf<String>()
    private val pending = mutableSetOf<String>()
    private var job: Job? = null

    fun request(packageName: String) {
        if (!asked.add(packageName)) return
        pending.add(packageName)
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            while (pending.isNotEmpty()) {
                delay(250)
                val batch = pending.toList()
                pending.clear()
                runCatching {
                    val familyId = sessionRepository.current().familyId.orEmpty()
                    familyRepository.fetchDevicesOnce(familyId).forEach { device ->
                        inventoryRepository.refreshIcons(familyId, device.deviceId, batch)
                    }
                }
            }
        }
    }
}

@Composable
fun RemoteAppAvatar(
    packageName: String,
    label: String,
    size: Dp = 36.dp,
    viewModel: AppIconsViewModel = hiltViewModel(),
) {
    val icons by viewModel.icons.collectAsStateWithLifecycle()
    LaunchedEffect(packageName) { viewModel.request(packageName) }
    AppAvatar(packageName = packageName, label = label, png = icons[packageName], size = size)
}

/** One app in a usage list: icon, name, amount, and optionally its share of the biggest. */
@Composable
fun AppUsageLine(packageName: String, label: String, bytes: Long, share: Float? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RemoteAppAvatar(packageName = packageName, label = label, size = 32.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (share != null) {
                LinearProgressIndicator(progress = { share.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
        Text(
            text = Size.format(bytes).asString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
