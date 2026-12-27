package com.tarek.tekanet.ui.parent

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tarek.tekanet.R
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.data.model.AppUsage
import com.tarek.tekanet.data.remote.FamilyRepository
import com.tarek.tekanet.data.repository.SessionRepository
import com.tarek.tekanet.data.repository.UsageRepository
import com.tarek.tekanet.domain.AppRollup
import com.tarek.tekanet.domain.Size
import com.tarek.tekanet.ui.components.PrimaryButton
import com.tarek.tekanet.ui.components.SectionCard
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Usage between two dates, and the same for a second period, side by side. */
@HiltViewModel
class PeriodCompareViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val familyRepository: FamilyRepository,
    private val usageRepository: UsageRepository,
) : ViewModel() {

    data class Total(val bytes: Long, val measuredDays: Int, val topApps: List<AppUsage>)
    data class Line(val name: String, val first: Total, val second: Total)
    data class UiState(
        val from1: String,
        val to1: String,
        val from2: String,
        val to2: String,
        val loading: Boolean = false,
        val failed: Boolean = false,
        val lines: List<Line> = emptyList(),
    )

    private val today = LocalDate.parse(com.tarek.tekanet.core.TrustedClock.dayKey())
    private val _state = MutableStateFlow(
        UiState(
            from1 = today.minusDays(6).toString(),
            to1 = today.toString(),
            from2 = today.minusDays(13).toString(),
            to2 = today.minusDays(7).toString(),
        ),
    )
    val state = _state.asStateFlow()

    /** which: 0 from1, 1 to1, 2 from2, 3 to2. */
    fun setDate(which: Int, date: String) = _state.update {
        val next = when (which) {
            0 -> it.copy(from1 = date, to1 = maxOf(it.to1, date))
            1 -> it.copy(to1 = date, from1 = minOf(it.from1, date))
            2 -> it.copy(from2 = date, to2 = maxOf(it.to2, date))
            else -> it.copy(to2 = date, from2 = minOf(it.from2, date))
        }
        next.copy(lines = emptyList(), failed = false)
    }

    fun compare() {
        val asked = _state.value
        if (asked.loading) return
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            var stale = false
            val result = runCatching {
                val familyId = sessionRepository.current().familyId.orEmpty()
                familyRepository.fetchDevicesOnce(familyId).map { device ->
                    suspend fun total(from: String, to: String): Total {
                        val span = ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)).toInt() + 1
                        val (days, old) = usageRepository.fetchForReport(familyId, device.deviceId, span, from, to)
                        if (old) stale = true
                        return Total(days.sumOf { it.totalBytes }, days.size, AppRollup.topApps(days, 3))
                    }
                    Line(device.displayName, total(asked.from1, asked.to1), total(asked.from2, asked.to2))
                }
            }
            _state.update {
                // A date changed while reading: this answer belongs to the old choice.
                val same = it.from1 == asked.from1 && it.to1 == asked.to1 &&
                    it.from2 == asked.from2 && it.to2 == asked.to2
                it.copy(
                    loading = false,
                    failed = same && (result.isFailure || stale),
                    lines = if (same) result.getOrDefault(emptyList()) else emptyList(),
                )
            }
        }
    }
}

@Composable
fun PeriodCompareCard(viewModel: PeriodCompareViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SectionCard(title = stringResource(R.string.period_title)) {
        PeriodRow(stringResource(R.string.period_first), state.from1, state.to1, 0, viewModel::setDate)
        PeriodRow(stringResource(R.string.period_second), state.from2, state.to2, 2, viewModel::setDate)
        PrimaryButton(
            text = stringResource(R.string.period_compare),
            onClick = viewModel::compare,
            modifier = Modifier.fillMaxWidth(),
            loading = state.loading,
        )
        if (state.failed) {
            Text(stringResource(R.string.report_read_failed), color = MaterialTheme.colorScheme.error)
        }
        state.lines.forEach { line ->
            Text(line.name, style = MaterialTheme.typography.titleMedium)
            val max = maxOf(line.first.bytes, line.second.bytes, 1L)
            CompareBar(stringResource(R.string.period_first), line.first.bytes, line.first.measuredDays > 0, max)
            CompareBar(stringResource(R.string.period_second), line.second.bytes, line.second.measuredDays > 0, max)
            if (line.first.measuredDays > 0 && line.second.bytes > 0L) {
                ChangeText(line.first.bytes, line.second.bytes)
            }
            Text(
                stringResource(R.string.period_days, line.first.measuredDays, line.second.measuredDays),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(
                R.string.period_first to line.first,
                R.string.period_second to line.second,
            ).forEach { (title, total) ->
                if (total.topApps.isNotEmpty()) {
                    Text(stringResource(title), style = MaterialTheme.typography.labelMedium)
                    total.topApps.forEach { app ->
                        com.tarek.tekanet.ui.components.AppUsageLine(app.packageName, app.label, app.totalBytes)
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodRow(title: String, from: String, to: String, index: Int, onPick: (Int, String) -> Unit) {
    val context = LocalContext.current
    fun pick(which: Int, current: String) {
        val date = LocalDate.parse(current)
        DatePickerDialog(
            context,
            { _, year, month, day -> onPick(which, LocalDate.of(year, month + 1, day).toString()) },
            date.year,
            date.monthValue - 1,
            date.dayOfMonth,
        ).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
    }
    Column {
        Text(title, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pick(index, from) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.period_from, from))
            }
            OutlinedButton(onClick = { pick(index + 1, to) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.period_to, to))
            }
        }
    }
}

@Composable
fun CompareBar(label: String, bytes: Long, measured: Boolean, max: Long) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(
                text = if (measured) Size.format(bytes).asString() else stringResource(R.string.report_not_measured),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        LinearProgressIndicator(
            progress = { if (measured) (bytes.toFloat() / max).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** How [now] stands against [before], in words. */
@Composable
fun ChangeText(now: Long, before: Long) {
    val percent = ((now - before) * 100 / before.coerceAtLeast(1L)).toInt()
    Text(
        text = when {
            percent > 0 -> stringResource(R.string.period_more, percent)
            percent < 0 -> stringResource(R.string.period_less, -percent)
            else -> stringResource(R.string.period_same)
        },
        style = MaterialTheme.typography.labelMedium,
        color = if (percent > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}
