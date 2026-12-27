package com.tarek.tekanet.ui.components

import com.tarek.tekanet.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.TekText

/** One square per day, darker means more. An unmeasured day is only outlined. */
@Composable
fun DayGrid(
    days: List<Bar>,
    weekdays: Boolean = false,
    /** The date of the first cell, for a calendar month. Null: the run ends today. */
    start: java.time.LocalDate? = null,
    /** Today's index in the run; the days after it have not happened yet. */
    todayIndex: Int = days.lastIndex,
    /** The biggest app of the day at this index, when the caller knows it. */
    topApp: (Int) -> String? = { null },
    /** The device that drew the most that day, for a family calendar. */
    topDevice: (Int) -> String? = { null },
    format: @Composable (Long) -> String,
) {
    val palette = LocalPalette.current
    var picked by remember { mutableStateOf<Int?>(null) }
    val top = days.maxOfOrNull { if (it.measured) it.wifi else 0L }?.coerceAtLeast(1L) ?: return
    // Empty cells before the first day put each day under its weekday, Saturday first.
    // Only for a run of days that ends today.
    val lead = if (weekdays) {
        (start ?: java.time.LocalDate.now().minusDays(days.size - 1L)).dayOfWeek.value % 7
    } else {
        0
    }
    val first = (lead + 1) % 7
    val blanks = if (weekdays) first else 0
    if (weekdays) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("س", "ح", "ن", "ث", "ر", "خ", "ج").forEach { name ->
                Text(name, modifier = Modifier.weight(1f), style = TekText.micro, color = palette.textTertiary)
            }
        }
    }
    val cells: List<Bar?> = List<Bar?>(blanks) { null } + days
    cells.chunked(7).forEachIndexed { row, week ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            week.forEachIndexed { column, cell ->
                val day = cell
                if (day == null) {
                    Box(modifier = Modifier.weight(1f))
                    return@forEachIndexed
                }
                val index = row * 7 + column - blanks
                val share = day.wifi.toFloat() / top
                val strength = when {
                    share < 0.25f -> 0.18f
                    share < 0.55f -> 0.38f
                    share < 0.82f -> 0.68f
                    else -> 1f
                }
                val shape = RoundedCornerShape(6.dp)
                if (index > todayIndex) {
                    Box(modifier = Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        Text(day.label, style = TekText.micro, color = palette.textTertiary.copy(alpha = 0.5f))
                    }
                    return@forEachIndexed
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(shape)
                        .then(
                            if (day.measured) Modifier.background(palette.accent.copy(alpha = strength))
                            else Modifier.drawBehind {
                                drawRoundRect(
                                    color = palette.textTertiary,
                                    cornerRadius = CornerRadius(6.dp.toPx()),
                                    style = Stroke(
                                        width = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                                    ),
                                )
                            },
                        )
                        .then(
                            // Today is ringed.
                            if (index == todayIndex) Modifier.border(2.dp, palette.accentAlt, shape)
                            else Modifier,
                        )
                        .clickable { picked = index },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day.label,
                        style = TekText.micro,
                        color = if (day.measured && strength > 0.5f) palette.base else palette.textPrimary,
                    )
                }
            }
            repeat(7 - week.size) { Box(modifier = Modifier.weight(1f)) }
        }
    }
    val measured = days.filter { it.measured }
    val average = if (measured.isEmpty()) 0L else measured.sumOf { it.wifi } / measured.size
    picked?.let { index -> days.getOrNull(index)?.let { index to it } }?.let { (index, day) ->
        Text(
            day.label + " · " + if (day.measured) format(day.wifi) else stringResource(R.string.report_not_measured),
            style = TekText.label,
            color = palette.textSecondary,
        )
        if (!day.measured) {
            Text(stringResource(R.string.day_unmeasured_note), style = TekText.micro, color = palette.textTertiary)
        } else if (average > 0L) {
            val diff = ((day.wifi - average) * 100 / average).toInt()
            if (kotlin.math.abs(diff) >= 18) {
                Text(
                    stringResource(if (diff > 0) R.string.day_high_by else R.string.day_quiet_by, kotlin.math.abs(diff)),
                    style = TekText.micro,
                    color = if (diff > 0) palette.warning else palette.positive,
                )
            }
            topDevice(index)?.let {
                Text(stringResource(R.string.day_top_device, it), style = TekText.micro, color = palette.textSecondary)
            }
            topApp(index)?.let {
                Text(stringResource(R.string.habit_top, it), style = TekText.micro, color = palette.textSecondary)
            }
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.grid_less), style = TekText.micro, color = palette.textTertiary)
        listOf(0.18f, 0.38f, 0.68f, 1f).forEach { strength ->
            Box(Modifier.size(10.dp).background(palette.accent.copy(alpha = strength)))
        }
        Text(stringResource(R.string.grid_more), style = TekText.micro, color = palette.textTertiary)
        Text(
            " · " + stringResource(R.string.grid_measured, measured.size),
            style = TekText.micro,
            color = palette.textTertiary,
        )
    }
}
