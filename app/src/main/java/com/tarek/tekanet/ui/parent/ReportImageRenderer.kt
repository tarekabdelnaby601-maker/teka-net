package com.tarek.tekanet.ui.parent

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface

/** One "label ..... value" line inside a device block. */
data class ReportRow(val label: String, val value: String)

/** One device's part of the report. */
data class ReportBlock(
    val title: String,
    val rows: List<ReportRow>,
    val topAppsTitle: String,
    val topApps: List<ReportRow>,
)

/** Everything the PNG needs, already resolved to text. */
data class ReportImage(
    val familyName: String,
    val rangeLabel: String,
    val blocks: List<ReportBlock>,
    val emptyTitle: String,
    val emptySubtitle: String,
)

/**
 * Draws the weekly report as one tall PNG, always 1080 px wide.
 *
 * Drawn with Canvas rather than by capturing the live Compose tree: the picture then looks
 * the same on every phone whatever its screen size, and nothing has to be attached to a
 * window or measured twice. The colours are the report screen's own, so the image reads as
 * the screen it came from. Every string is prefixed with a right-to-left mark so Arabic
 * and the Latin digits inside it resolve the way they do on screen.
 */
object ReportImageRenderer {

    private const val WIDTH = 1080
    private const val PAD = 72f
    private const val CARD_PAD = 60f
    private const val CARD_RADIUS = 90f
    private const val CARD_GAP = 48f
    private const val ROW_HEIGHT = 78f
    private const val TITLE_HEIGHT = 92f
    private const val APPS_GAP = 40f

    private const val BACKGROUND = 0xFF050A0B.toInt()
    private const val CARD_TOP = 0xFF122422.toInt()
    private const val CARD_MID = 0xFF0A1514.toInt()
    private const val CARD_BOTTOM = 0xFF081110.toInt()
    private const val TEXT = 0xFFEAF5F2.toInt()
    private const val MUTED = 0xFF7FA39C.toInt()
    private const val HAIRLINE = 0x1778FFE1
    private const val TEAL_GLOW = 0x333EE0BE
    private const val BLUE_GLOW = 0x243A8CFF

    private const val RTL = "\u200F"

    fun render(image: ReportImage): Bitmap {
        // Over-allocate, then crop to what was actually drawn: no second measuring pass
        // that could disagree with the drawing pass.
        val estimate = 800 + image.blocks.sumOf { block ->
            500 + (block.rows.size + block.topApps.size) * ROW_HEIGHT.toInt()
        } + 400

        // RGB_565, not ARGB_8888: a five-device report is about 6400 px tall, and the
        // 32-bit buffer plus the crop copy peaked around 52 MB on a phone that may have far
        // less free. The report is flat colour and text, so the half-size buffer is enough.
        val tall = Bitmap.createBitmap(WIDTH, estimate, Bitmap.Config.RGB_565)
        val canvas = Canvas(tall)
        drawBackground(canvas, estimate)

        var y = 150f
        val namePaint = paint(88f, TEXT, bold = true)
        val rangePaint = paint(46f, MUTED)
        drawRight(canvas, image.familyName, namePaint, WIDTH - PAD, y + 88f)
        y += 88f + 70f
        drawRight(canvas, image.rangeLabel, rangePaint, WIDTH - PAD, y + 46f)
        y += 46f + 90f

        if (image.blocks.isEmpty()) {
            y = drawEmpty(canvas, image, y)
        } else {
            image.blocks.forEach { block ->
                y = drawBlock(canvas, block, y)
                y += CARD_GAP
            }
        }

        y += 110f

        val height = y.toInt().coerceAtMost(estimate).coerceAtLeast(1)
        if (height >= estimate) return tall
        val cropped = Bitmap.createBitmap(tall, 0, 0, WIDTH, height)
        tall.recycle()
        return cropped
    }

    private fun drawBlock(canvas: Canvas, block: ReportBlock, top: Float): Float {
        val rowsHeight = block.rows.size * ROW_HEIGHT
        val appsHeight = if (block.topApps.isEmpty()) {
            0f
        } else {
            APPS_GAP + TITLE_HEIGHT / 2f + block.topApps.size * ROW_HEIGHT
        }
        val height = CARD_PAD * 2 + TITLE_HEIGHT + rowsHeight + appsHeight

        drawCard(canvas, top, height)

        val left = PAD + CARD_PAD
        val right = WIDTH - PAD - CARD_PAD
        var y = top + CARD_PAD

        drawRight(canvas, block.title, paint(64f, TEXT, bold = true), right, y + 62f)
        y += TITLE_HEIGHT

        val labelPaint = paint(44f, MUTED)
        val valuePaint = paint(44f, TEXT)
        block.rows.forEach { row ->
            drawRight(canvas, row.label, labelPaint, right, y + 56f)
            drawLeft(canvas, row.value, valuePaint, left, y + 56f)
            y += ROW_HEIGHT
        }

        if (block.topApps.isNotEmpty()) {
            y += APPS_GAP
            drawRight(canvas, block.topAppsTitle, paint(40f, MUTED, bold = true), right, y + 48f)
            y += TITLE_HEIGHT / 2f
            val appPaint = paint(42f, TEXT)
            val appValuePaint = paint(42f, MUTED)
            block.topApps.forEach { row ->
                drawRight(canvas, row.label, appPaint, right, y + 52f)
                drawLeft(canvas, row.value, appValuePaint, left, y + 52f)
                y += ROW_HEIGHT
            }
        }

        return top + height
    }

    private fun drawEmpty(canvas: Canvas, image: ReportImage, top: Float): Float {
        val height = CARD_PAD * 2 + TITLE_HEIGHT + 80f
        drawCard(canvas, top, height)
        val left = PAD + CARD_PAD
        val right = WIDTH - PAD - CARD_PAD
        var y = top + CARD_PAD
        drawRight(canvas, image.emptyTitle, paint(56f, TEXT, bold = true), right, y + 56f)
        y += TITLE_HEIGHT
        drawRight(canvas, image.emptySubtitle, paint(40f, MUTED), right, y + 44f)
        return top + height
    }

    private fun drawCard(canvas: Canvas, top: Float, height: Float) {
        val rect = RectF(PAD, top, WIDTH - PAD, top + height)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(CARD_TOP, CARD_MID, CARD_BOTTOM),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, fill)

        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = HAIRLINE
        }
        canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, edge)
    }

    private fun drawBackground(canvas: Canvas, height: Int) {
        val background = Paint().apply { color = BACKGROUND }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), height.toFloat(), background)

        val teal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                WIDTH / 2f,
                80f,
                900f,
                intArrayOf(TEAL_GLOW, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), height.toFloat(), teal)

        val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                WIDTH / 2f,
                height.toFloat(),
                1000f,
                intArrayOf(BLUE_GLOW, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), height.toFloat(), blue)
    }

    private fun paint(sizePx: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            isSubpixelText = true
        }

    private fun drawRight(
        canvas: Canvas,
        text: String,
        paint: Paint,
        right: Float,
        baseline: Float,
        maxWidth: Float = WIDTH - 2f * PAD,
    ) {
        // A long device name ran straight off the card: the text is measured against the
        // room it has and cut with an ellipsis rather than drawn past the edge.
        val shaped = RTL + ellipsize(text, paint, maxWidth)
        canvas.drawText(shaped, right - paint.measureText(shaped), baseline, paint)
    }

    private fun drawLeft(
        canvas: Canvas,
        text: String,
        paint: Paint,
        left: Float,
        baseline: Float,
        maxWidth: Float = WIDTH / 2f,
    ) {
        canvas.drawText(RTL + ellipsize(text, paint, maxWidth), left, baseline, paint)
    }

    /** The longest prefix that fits, with an ellipsis when anything had to go. */
    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end -= 1
        }
        return text.substring(0, end) + ellipsis
    }

}
