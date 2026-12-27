package com.tarek.tekanet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.stringResource
import com.tarek.tekanet.R
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.ui.theme.TekText

/** Last seven days inside a hero card. An unmeasured day is a dashed line, never a zero bar. */
@Composable
fun SparkBars(bars: List<Bar>, format: @Composable (Long) -> String) {
    val week = bars.takeLast(7)
    if (week.isEmpty()) return
    var picked by remember { mutableStateOf<Int?>(null) }
    val top = week.maxOf { if (it.measured) it.wifi else 0L }.coerceAtLeast(1L)
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val day = picked?.let { week.getOrNull(it) }
        val info = if (day == null) " " else shortDay(day.label) + " · " + if (day.measured) format(day.wifi) else "—"
        Text(info, style = TekText.micro, color = Color.White)
        Row(modifier = Modifier.fillMaxWidth()) {
            week.forEachIndexed { index, bar ->
                Column(
                    modifier = Modifier.weight(1f).clickable { picked = index },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(40.dp)) {
                        val width = size.width * 0.45f
                        val left = (size.width - width) / 2f
                        if (bar.measured) {
                            val tall = (size.height * bar.wifi / top).coerceAtLeast(3.dp.toPx())
                            drawRoundRect(
                                color = Color.White.copy(alpha = if (picked == index) 1f else 0.6f),
                                topLeft = Offset(left, size.height - tall),
                                size = Size(width, tall),
                                cornerRadius = CornerRadius(4.dp.toPx()),
                            )
                        } else {
                            drawLine(
                                color = Color.White.copy(alpha = 0.5f),
                                start = Offset(left, size.height - 1.dp.toPx()),
                                end = Offset(left + width, size.height - 1.dp.toPx()),
                                strokeWidth = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                            )
                        }
                    }
                    Text(
                        text = if (index == week.lastIndex) stringResource(R.string.spark_today) else shortDay(bar.label),
                        style = TekText.micro,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The weekday alone, without the article, so seven of them fit one row. */
private fun shortDay(label: String): String = label.substringBefore(' ').removePrefix("ال")
