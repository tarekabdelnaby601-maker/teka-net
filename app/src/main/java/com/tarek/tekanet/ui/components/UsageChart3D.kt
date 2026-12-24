package com.tarek.tekanet.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeomSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.tarek.tekanet.domain.ChartPoint
import com.tarek.tekanet.ui.theme.Mint
import com.tarek.tekanet.ui.theme.MintBright
import com.tarek.tekanet.ui.theme.MintDeep

/**
 * The app's usage as extruded bars with a glowing curve along their tops.
 *
 * Drawn by hand rather than animated: nothing here ticks, nothing recomposes per frame.
 * The canvas is repainted only when the state behind it changes, which is what a chart
 * that a person looks at once actually needs. The bars run right to left, the way the
 * page reads, and a span with no data still gets a slab on the floor so the gap in the
 * data is visible as a zero, not as a missing month.
 */
@Composable
fun UsageChart3D(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    barColor: Color = MintBright,
) {
    if (points.isEmpty()) return
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    val labelSizePx = with(density) { 10.dp.toPx() }
    val labelPaint = remember(labelSizePx, labelColor) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = labelSizePx
            color = labelColor.toArgb()
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val maxValue = remember(points) { points.maxOf { it.bytes }.coerceAtLeast(1L) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(190.dp),
    ) {
        drawUsageBars(points, maxValue, barColor, labelPaint)
    }
}

private fun DrawScope.drawUsageBars(
    points: List<ChartPoint>,
    maxValue: Long,
    barColor: Color,
    labelPaint: android.graphics.Paint,
) {
    val count = points.size
    val labelBand = 18.dp.toPx()
    val floorY = size.height - labelBand
    // Room above the tallest bar for its top face and the dot on the curve.
    val topLimit = 14.dp.toPx()

    val step = size.width / count
    val barWidth = (step * 0.56f).coerceAtLeast(2f)
    val depthX = (barWidth * 0.42f).coerceAtMost(12.dp.toPx())
    val depthY = depthX * 0.62f

    val front = Brush.verticalGradient(
        colors = listOf(barColor, Mint),
        startY = topLimit,
        endY = floorY,
    )
    val topFace = barColor.copy(alpha = 0.95f)
    val sideFace = MintDeep.copy(alpha = 0.85f)

    val curve = Path()
    var started = false
    var previousX = 0f
    var previousY = 0f

    points.forEachIndexed { index, point ->
        // Right to left: the first point sits at the right edge, the newest at the left.
        val right = size.width - index * step
        val left = right - step
        val centerX = (left + right) / 2f

        val x0 = centerX - barWidth / 2f
        val x1 = centerX + barWidth / 2f

        // A span with no stored day is a gap, not a measured zero: it draws as a flat
        // marker on the floor with no bar and no curve point, so an unmeasured day and a
        // quiet one stop looking identical.
        if (!point.measured) {
            drawLine(
                color = barColor.copy(alpha = 0.28f),
                start = androidx.compose.ui.geometry.Offset(x0, floorY - 1.dp.toPx()),
                end = androidx.compose.ui.geometry.Offset(x1, floorY - 1.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )
            drawContext.canvas.nativeCanvas.drawText(
                point.label,
                centerX,
                size.height - 4.dp.toPx(),
                labelPaint,
            )
            return@forEachIndexed
        }
        val ratio = point.bytes.toFloat() / maxValue.toFloat()
        // A measured day with no traffic keeps a thin slab, so the floor reads as zero.
        val barHeight = (ratio * (floorY - topLimit)).coerceAtLeast(2.dp.toPx())
        val barTop = floorY - barHeight

        // Top face: the bar's roof, pushed back and up.
        val roof = Path().apply {
            moveTo(x0, barTop)
            lineTo(x1, barTop)
            lineTo(x1 + depthX, barTop - depthY)
            lineTo(x0 + depthX, barTop - depthY)
            close()
        }
        drawPath(roof, topFace)

        // Side face: the right wall, so the bar has a thickness.
        val wall = Path().apply {
            moveTo(x1, barTop)
            lineTo(x1 + depthX, barTop - depthY)
            lineTo(x1 + depthX, floorY - depthY)
            lineTo(x1, floorY)
            close()
        }
        drawPath(wall, sideFace)

        // Front face: the surface that carries the height.
        drawRect(
            brush = front,
            topLeft = Offset(x0, barTop),
            size = GeomSize(barWidth, floorY - barTop),
        )

        val dotX = centerX + depthX / 2f
        val dotY = barTop - depthY
        if (!started) {
            curve.moveTo(dotX, dotY)
            started = true
        } else {
            // A flat cubic between neighbouring points: the line reads as a curve without
            // overshooting the bars it is supposed to trace.
            val midX = (previousX + dotX) / 2f
            curve.cubicTo(midX, previousY, midX, dotY, dotX, dotY)
        }
        previousX = dotX
        previousY = dotY

        // The dot on top of every bar, whether or not the bar has height.
        drawCircle(barColor.copy(alpha = 0.18f), radius = 6.dp.toPx(), center = Offset(dotX, dotY))
        drawCircle(barColor, radius = 2.6.dp.toPx(), center = Offset(dotX, dotY))

        // Labels: every bar when there are few, every second for a year's twelve months,
        // every fifth for a month's thirty days. Crowded labels read as noise.
        val showLabel = when {
            count <= 8 -> true
            count <= 14 -> index % 2 == 1
            else -> index % 5 == 0 || index == count - 1
        }
        if (showLabel) {
            drawContext.canvas.nativeCanvas.drawText(
                point.label,
                centerX,
                floorY + labelBand - 3.dp.toPx(),
                labelPaint,
            )
        }
    }

    // The glowing curve, drawn three times: two wide halos and the line itself.
    if (started) {
        drawPath(curve, barColor.copy(alpha = 0.10f), style = Stroke(width = 9.dp.toPx()))
        drawPath(curve, barColor.copy(alpha = 0.20f), style = Stroke(width = 4.5.dp.toPx()))
        drawPath(curve, barColor, style = Stroke(width = 1.6.dp.toPx()))
    }

    // The floor: one line, so the empty bars have something to sit on.
    drawLine(
        color = barColor.copy(alpha = 0.16f),
        start = Offset(0f, floorY),
        end = Offset(size.width, floorY),
        strokeWidth = 1.dp.toPx(),
    )
}
