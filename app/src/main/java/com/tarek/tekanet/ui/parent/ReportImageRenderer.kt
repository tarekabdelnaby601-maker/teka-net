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
    /** The family's week by app category, already named. */
    val categories: List<Pair<String, Long>> = emptyList(),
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
    private const val CARD_RADIUS = 24f
    private const val CARD_GAP = 48f
    private const val ROW_HEIGHT = 78f
    private const val TITLE_HEIGHT = 92f
    private const val APPS_GAP = 40f

    private const val BACKGROUND = 0xFFF3F5F9.toInt()
    private const val CARD = 0xFFFFFFFF.toInt()
    private const val TEXT = 0xFF101828.toInt()
    private const val MUTED = 0xFF667085.toInt()
    private const val HAIRLINE = 0xFFE6E9F0.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val HEADER_HEIGHT = 340f
    private val SLICES = intArrayOf(
        0xFF0E5F52.toInt(), 0xFF1546B0.toInt(), 0xFF5CCBB0.toInt(), 0xFFB45F06.toInt(), 0xFF98A2B3.toInt(),
    )

    private const val RTL = "\u200F"

    private var regular: Typeface = Typeface.DEFAULT
    private var heavy: Typeface = Typeface.DEFAULT_BOLD

    fun render(image: ReportImage, regularFace: Typeface?, boldFace: Typeface?): Bitmap {
        regular = regularFace ?: Typeface.DEFAULT
        heavy = boldFace ?: Typeface.DEFAULT_BOLD
        // Over-allocate, then crop to what was actually drawn: no second measuring pass
        // that could disagree with the drawing pass.
        val estimate = 800 + image.blocks.sumOf { block ->
            500 + (block.rows.size + block.topApps.size) * ROW_HEIGHT.toInt()
        } + 900

        // RGB_565, not ARGB_8888: a five-device report is about 6400 px tall, and the
        // 32-bit buffer plus the crop copy peaked around 52 MB on a phone that may have far
        // less free. The report is flat colour and text, so the half-size buffer is enough.
        val tall = Bitmap.createBitmap(WIDTH, estimate, Bitmap.Config.RGB_565)
        val canvas = Canvas(tall)
        canvas.drawColor(BACKGROUND)
        drawHeader(canvas, image)
        var y = HEADER_HEIGHT + CARD_GAP
        if (image.categories.isNotEmpty()) {
            y = drawCategories(canvas, image.categories, y) + CARD_GAP
        }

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
            color = CARD
            setShadowLayer(18f, 0f, 6f, 0x14000000)
        }
        canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, fill)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = HAIRLINE
        }
        canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, edge)
    }

    /** The gradient band with the mark, the family and the week. */
    private fun drawHeader(canvas: Canvas, image: ReportImage) {
        val rect = RectF(0f, -48f, WIDTH.toFloat(), HEADER_HEIGHT)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEADER_HEIGHT,
                intArrayOf(0xFF0E5F52.toInt(), 0xFF115284.toInt(), 0xFF1546B0.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, 48f, 48f, fill)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(120f, 40f, 420f, 0x40FFFFFF, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, 48f, 48f, glow)

        // The mark: a white arc, a mint arc inside it and the dot.
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 12f
            strokeCap = Paint.Cap.ROUND
            color = WHITE
        }
        val cx = 140f
        val cy = 190f
        canvas.drawArc(RectF(cx - 62f, cy - 62f, cx + 62f, cy + 62f), 215f, 110f, false, arc)
        arc.color = 0xFF5CCBB0.toInt()
        canvas.drawArc(RectF(cx - 34f, cy - 34f, cx + 34f, cy + 34f), 215f, 110f, false, arc)
        canvas.drawCircle(cx, cy, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE })

        drawRight(canvas, image.familyName, paint(76f, WHITE, bold = true), WIDTH - PAD, 160f, WIDTH - 340f)
        drawRight(canvas, image.rangeLabel, paint(42f, 0xD9FFFFFF.toInt()), WIDTH - PAD, 250f, WIDTH - 340f)
    }

    /** One stacked bar for the week's categories, then a line for each. */
    private fun drawCategories(canvas: Canvas, parts: List<Pair<String, Long>>, top: Float): Float {
        val total = parts.sumOf { it.second }.coerceAtLeast(1L)
        val height = CARD_PAD * 2 + 48f + parts.size * ROW_HEIGHT
        drawCard(canvas, top, height)
        val left = PAD + CARD_PAD
        val right = WIDTH - PAD - CARD_PAD
        var y = top + CARD_PAD
        var end = right
        parts.forEachIndexed { index, part ->
            val width = (right - left) * part.second / total
            canvas.drawRect(end - width, y, end, y + 28f, Paint().apply { color = SLICES[index % SLICES.size] })
            end -= width
        }
        y += 48f
        parts.forEachIndexed { index, part ->
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SLICES[index % SLICES.size] }
            canvas.drawCircle(right - 14f, y + 42f, 14f, dot)
            drawRight(canvas, part.first, paint(42f, TEXT), right - 44f, y + 56f)
            drawLeft(canvas, "${part.second * 100 / total}%", paint(42f, MUTED), left, y + 56f)
            y += ROW_HEIGHT
        }
        return top + height
    }

    private fun paint(sizePx: Float, color: Int, bold: Boolean = false): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            this.color = color
            typeface = if (bold) heavy else regular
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
