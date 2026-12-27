package com.tarek.tekanet.ui.parent

import com.tarek.tekanet.ui.components.heroSurface
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.components.SectionCard
import com.tarek.tekanet.core.asString
import com.tarek.tekanet.domain.Size

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            FilterChip(selected = index == selected, onClick = { onPick(index) }, label = { Text(label) })
        }
    }
}

/** A projection for display only: nothing here limits any phone. */
@Composable
fun SavingsCard(dailyBytes: Long, categoryDaily: Map<com.tarek.tekanet.data.model.AppCategory, Long>, remaining: Long) {
    var pick by remember { mutableStateOf(3) }
    var percent by remember { mutableStateOf(25f) }
    val categories = listOf(
        com.tarek.tekanet.data.model.AppCategory.VIDEO,
        com.tarek.tekanet.data.model.AppCategory.SOCIAL,
        com.tarek.tekanet.data.model.AppCategory.GAMES,
    )
    val target = categories.getOrNull(pick)?.let { categoryDaily[it] ?: 0L } ?: dailyBytes
    val saved = target * percent.toInt() / 100
    SectionCard(title = stringResource(R.string.saver_title)) {
        ChoiceRow(
            listOf(
                stringResource(R.string.cat_video),
                stringResource(R.string.cat_social),
                stringResource(R.string.cat_games),
                stringResource(R.string.saver_all),
            ),
            pick,
        ) { pick = it }
        androidx.compose.material3.Slider(
            value = percent,
            onValueChange = { percent = kotlin.math.round(it / 5f) * 5f },
            valueRange = 0f..50f,
            steps = 9,
        )
        Text(stringResource(R.string.saver_cut, percent.toInt()), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(R.string.saver_result, Size.format(saved * 30).asString()),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.saver_new_daily, Size.format((dailyBytes - saved).coerceAtLeast(0L)).asString()),
            style = MaterialTheme.typography.bodySmall,
        )
        val newDaily = dailyBytes - saved
        if (remaining > 0L && saved > 0L && newDaily > 0L) {
            val extraDays = remaining.toDouble() / newDaily - remaining.toDouble() / dailyBytes
            Text(
                stringResource(R.string.saver_extra_days, kotlin.math.round(extraDays).toInt()),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(stringResource(R.string.saver_note), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun CopyMessageCard(lines: List<Pair<String, Long>>) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var template by remember { mutableStateOf(0) }
    val title = stringResource(R.string.message_head)
    val body = lines.map { (name, bytes) -> name + ": " + Size.format(bytes).asString() }
    val total = stringResource(R.string.msg_total, Size.format(lines.sumOf { it.second }).asString())
    val top = lines.maxByOrNull { it.second }?.first.orEmpty()
    val tip = stringResource(R.string.msg_kind, top)
    val message = when (template) {
        1 -> listOf(title, total)
        2 -> listOf(title, total, tip)
        else -> listOf(title) + body
    }.joinToString("\n")
    SectionCard(title = stringResource(R.string.message_title)) {
        ChoiceRow(
            listOf(
                stringResource(R.string.msg_detailed),
                stringResource(R.string.msg_short),
                stringResource(R.string.msg_friendly),
            ),
            template,
        ) {
            template = it
            copied = false
        }
        Text(message, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { clipboard.setText(AnnotatedString(message)); copied = true }) {
            Text(stringResource(if (copied) R.string.message_copied else R.string.message_copy))
        }
    }
}

@Composable
fun UpdatesCard(updates: Long, total: Long, apps: List<Pair<String, Long>>) {
    SectionCard(title = stringResource(R.string.updates_title)) {
        Text(Size.format(updates).asString(), style = MaterialTheme.typography.titleMedium)
        if (total > 0L) {
            Text(
                stringResource(R.string.updates_share, (updates * 100 / total).toInt()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        apps.forEach { (name, bytes) ->
            Text(
                name + " · " + Size.format(bytes).asString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
            com.tarek.tekanet.ui.components.ProgressBar(fraction = bytes.toFloat() / updates.coerceAtLeast(1L))
        }
    }
}

@Composable
fun CategoryCard(perDevice: List<Map<com.tarek.tekanet.data.model.AppCategory, Long>>) {
    val names = com.tarek.tekanet.data.model.AppCategory.entries.map { category ->
        category to stringResource(
            when (category) {
                com.tarek.tekanet.data.model.AppCategory.GAMES -> R.string.cat_games
                com.tarek.tekanet.data.model.AppCategory.SOCIAL -> R.string.cat_social
                com.tarek.tekanet.data.model.AppCategory.VIDEO -> R.string.cat_video
                com.tarek.tekanet.data.model.AppCategory.STUDY -> R.string.cat_study
                com.tarek.tekanet.data.model.AppCategory.OTHER -> R.string.cat_other
            },
        )
    }
    val parts = names.map { (category, name) -> name to perDevice.sumOf { it[category] ?: 0L } }
        .filter { it.second > 0L }
    if (parts.isEmpty()) return
    SectionCard(title = stringResource(R.string.cat_title)) {
        com.tarek.tekanet.ui.components.Donut(parts)
    }
}

/** This week for every measured phone together, on a hero card. */
@Composable
fun WeekHero(bytes: Long, devices: Int, change: Int?) {
    val white = androidx.compose.ui.graphics.Color.White
    Column(modifier = Modifier.fillMaxWidth().heroSurface(0L, 1L).padding(20.dp)) {
        Text(stringResource(R.string.report_this_week), style = MaterialTheme.typography.labelMedium, color = white)
        Text(Size.format(bytes).asString(), style = MaterialTheme.typography.headlineMedium, color = white)
        Text(stringResource(R.string.week_devices, devices), style = MaterialTheme.typography.bodySmall, color = white)
        if (change != null) {
            Text(
                stringResource(
                    if (change >= 0) R.string.week_more else R.string.week_less,
                    kotlin.math.abs(change),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = white,
            )
        }
    }
}

/** Two phones side by side over the same week. */
@Composable
fun TwoDevicesCard(lines: List<Pair<String, Long>>) {
    if (lines.size < 2) return
    var first by remember { mutableStateOf(0) }
    var second by remember { mutableStateOf(1) }
    val a = lines[first.coerceIn(0, lines.lastIndex)]
    val b = lines[second.coerceIn(0, lines.lastIndex)]
    val max = maxOf(a.second, b.second, 1L)
    SectionCard(title = stringResource(R.string.two_title)) {
        val names = lines.map { it.first }
        Row(Modifier.horizontalScroll(rememberScrollState())) { ChoiceRow(names, first) { first = it } }
        Row(Modifier.horizontalScroll(rememberScrollState())) { ChoiceRow(names, second) { second = it } }
        CompareBar(a.first, a.second, true, max)
        CompareBar(b.first, b.second, true, max)
    }
}
