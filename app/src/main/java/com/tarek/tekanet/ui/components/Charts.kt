package com.tarek.tekanet.ui.components

import com.tarek.tekanet.domain.Size as DataSize
import com.tarek.tekanet.core.asString
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.R
import com.tarek.tekanet.ui.theme.Azure
import com.tarek.tekanet.ui.theme.LocalPalette
import com.tarek.tekanet.ui.theme.Mint
import com.tarek.tekanet.ui.theme.MintBright
import com.tarek.tekanet.ui.theme.MintDeep
import kotlinx.coroutines.delay

data class Bar(val label: String, val wifi: Long, val measured: Boolean = true)

/**
 * One bar per day, Wi-Fi only. Each bar grows from the floor on its own spring, staggered
 * left to right, and the glow follows the height.
 */
@Composable
fun UsageBarChart(
    bars: List<Bar>,
    modifier: Modifier = Modifier,
    wifiColor: Color = MintBright,
) {
    if (bars.isEmpty()) return
    val reduce = LocalReduceMotion.current
    val maxValue = bars.maxOf { it.wifi }.coerceAtLeast(1L)
    // The gap is fixed in dp while the bars share the width, so thirty bars at 8dp of
    // space were slivers with more gap than bar. It closes as the range grows, and the
    // labels thin out instead of running into each other.
    val gap = when {
        bars.size > 20 -> 2.dp
        bars.size > 10 -> 4.dp
        else -> 8.dp
    }
    val labelStride = if (bars.size > 14) (bars.size / 6).coerceAtLeast(1) else 1

    var picked by remember(bars) { mutableStateOf<Int?>(null) }
    val measured = bars.filter { it.measured }
    val average = if (measured.isEmpty()) 0L else measured.sumOf { it.wifi } / measured.size
    val selected = picked?.let { bars.getOrNull(it) }
    val averageColor = LocalPalette.current.accentAlt

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = when {
                selected == null -> stringResource(R.string.chart_tap_hint)
                selected.measured -> selected.label + " · " + DataSize.format(selected.wifi).asString()
                else -> selected.label + " · " + stringResource(R.string.report_not_measured)
            } + " — " + stringResource(R.string.chart_average, DataSize.format(average).asString()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                bars.forEachIndexed { index, bar ->
                    BarColumn(
                        bar = bar,
                        maxValue = maxValue,
                        index = index,
                        wifiColor = if (index == picked) averageColor else wifiColor,
                        modifier = Modifier.weight(1f).clickable { picked = index },
                    )
                }
            }
            if (average > 0L) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val y = size.height * (1f - average.toFloat() / maxValue)
                    drawLine(
                        color = averageColor.copy(alpha = 0.55f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            bars.forEachIndexed { index, bar ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (index % labelStride == 0) bar.label else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // One series: the family counts Wi-Fi, so there is nothing to stack under it.
            LegendDot(wifiColor, stringResource(R.string.legend_wifi))
            LegendDot(averageColor, stringResource(R.string.legend_average))
            LegendDot(wifiColor.copy(alpha = 0.18f), stringResource(R.string.report_not_measured))
        }
    }
}

@Composable
private fun BarColumn(
    bar: Bar,
    maxValue: Long,
    index: Int,
    wifiColor: Color,
    modifier: Modifier = Modifier,
) {
    val reduce = LocalReduceMotion.current
    val growth = remember(bar.wifi) { Animatable(if (reduce) 1f else 0f) }

    LaunchedEffect(bar.wifi, reduce) {
        if (reduce) {
            growth.snapTo(1f)
        } else {
            delay(index * 70L)
            growth.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessVeryLow,
                ),
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // No bar for a day nobody measured, only a baseline: a missing day and a measured
        // zero used to draw the same nothing.
        if (!bar.measured) {
            drawRoundRect(
                color = wifiColor.copy(alpha = 0.18f),
                topLeft = Offset(size.width * 0.19f, size.height - 2.dp.toPx()),
                size = Size(size.width * 0.62f, 2.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
            return@Canvas
        }
        val total = bar.wifi.toFloat()
        if (total <= 0f) return@Canvas
        val full = size.height * (total / maxValue) * growth.value
        val width = size.width * 0.62f
        val x = (size.width - width) / 2f
        val wifiHeight = full
        val radius = CornerRadius(7.dp.toPx())

        // Glow under the bar, following the height.
        drawRoundRect(
            color = wifiColor.copy(alpha = 0.20f),
            topLeft = Offset(x - 3.dp.toPx(), size.height - full),
            size = Size(width + 6.dp.toPx(), full),
            cornerRadius = radius,
        )
        if (wifiHeight > 0f) {
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(wifiColor, MintDeep)),
                topLeft = Offset(x, size.height - wifiHeight),
                size = Size(width, wifiHeight),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(9.dp)) {
            drawRoundRect(color = color, cornerRadius = CornerRadius(3.dp.toPx()))
        }
        Text(
            text = "  $label",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A horizontal progress bar with a soft gradient. */
@Composable
fun ProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = MintBright,
    /** The share of the whole bar that is a temporary boost, tinted at its end. */
    extraFraction: Float = 0f,
) {
    val extraColor = LocalPalette.current.accentAlt.copy(alpha = 0.3f)
    val reduce = LocalReduceMotion.current
    val safe = fraction.coerceIn(0f, 1f)
    val animated = remember { Animatable(if (reduce) safe else 0f) }
    LaunchedEffect(safe, reduce) {
        if (reduce) animated.snapTo(safe) else animated.animateTo(safe, tween(500, easing = FastOutSlowInEasing))
    }
    val track = LocalPalette.current.track
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp),
    ) {
        drawRoundRect(
            color = track,
            size = size,
            cornerRadius = CornerRadius(size.height / 2f),
        )
        if (extraFraction > 0f) {
            // Right-to-left screen, filled from the left edge: the boost sits at the far end.
            val width = size.width * extraFraction.coerceAtMost(1f)
            drawRoundRect(
                color = extraColor,
                topLeft = androidx.compose.ui.geometry.Offset(size.width - width, 0f),
                size = Size(width, size.height),
                cornerRadius = CornerRadius(size.height / 2f),
            )
        }
        if (animated.value > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(color, MintDeep)),
                size = Size(size.width * animated.value, size.height),
                cornerRadius = CornerRadius(size.height / 2f),
            )
        }
    }
}

/**
 * The ring gauge from the mockup: a teal-to-azure sweep that runs up to the real value on
 * first composition, with a glow that follows the head of the arc.
 */
@Composable
fun RingGauge(
    progress: Float,
    centerValue: String,
    centerCaption: String,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 14.dp,
    /** Replaces the built-in centre column, for a ring that carries more than two lines. */
    center: (@Composable () -> Unit)? = null,
    /** The arc's colour: the caller decides when a quota is close enough to warn. */
    progressColor: Color? = null,
    trackColor: Color? = null,
) {
    val reduce = LocalReduceMotion.current
    val palette = LocalPalette.current
    val safe = progress.coerceIn(0f, 1f)
    val sweep = remember { Animatable(if (reduce) safe else 0f) }
    LaunchedEffect(safe, reduce) {
        if (reduce) {
            sweep.snapTo(safe)
        } else {
            sweep.animateTo(safe, tween(durationMillis = 700, easing = FastOutSlowInEasing))
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                // The sheet's track, not a white veil: on the light theme a white track
                // on a white card is invisible, so the ring read as a broken arc.
                color = trackColor ?: palette.track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (sweep.value > 0f) {
                val angle = 360f * sweep.value
                // One hue, not a mint-to-blue sweep: the ring was the last place the old
                // second accent survived, and it read as a different product's chart.
                drawArc(
                    color = progressColor ?: palette.accent,
                    startAngle = -90f,
                    sweepAngle = angle,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = (progressColor ?: palette.accent).copy(alpha = 0.25f),
                    startAngle = -90f,
                    sweepAngle = angle,
                    useCenter = false,
                    topLeft = Offset(inset - 4.dp.toPx(), inset - 4.dp.toPx()),
                    size = Size(arcSize.width + 8.dp.toPx(), arcSize.height + 8.dp.toPx()),
                    style = Stroke(width = stroke + 6.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (center != null) {
                center()
                return@Column
            }
            // The sheet's figure is the number, at 46; the unit is small print under it.
            // The whole "14.2 جيجا" at 46 did not fit in the ring and wrapped in two.
            val parts = centerValue.split(" ", limit = 2)
            Text(
                text = parts[0],
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            if (parts.size > 1) {
                Text(
                    text = parts[1],
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Text(
                text = centerCaption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
