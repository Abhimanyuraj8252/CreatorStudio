package studio.creator.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import studio.creator.core.model.TextFont
import studio.creator.core.model.TextStyleSpec

/**
 * Rasterizes a text clip into a transparent bitmap that covers the whole canvas. The same
 * style spec is used by the GPU preview, by the Compose fallback preview and by the export.
 */
object TextRasterizer {

    private const val BASE_SIZE_FRACTION = 0.085f
    private const val MAX_TEXT_WIDTH_FRACTION = 0.9f
    private const val BOX_PADDING_FRACTION = 0.22f
    private const val BOX_CORNER_FRACTION = 0.18f

    fun rasterize(text: String, width: Int, height: Int, colorArgb: Long): Bitmap? =
        rasterize(text, width, height, TextStyleSpec(colorArgb = colorArgb))

    fun rasterize(text: String, width: Int, height: Int, spec: TextStyleSpec): Bitmap? {
        if (text.isBlank() || width <= 0 || height <= 0) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val lines = text.lines().ifEmpty { listOf(text) }
        val shortSide = minOf(width, height).toFloat()
        val baseSize = shortSide * BASE_SIZE_FRACTION * spec.scale.coerceIn(TextStyleSpec.MIN_SCALE, TextStyleSpec.MAX_SCALE)
        val typeface = typefaceFor(spec)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.colorArgb.toInt()
            textAlign = Paint.Align.CENTER
            this.typeface = typeface
            textSize = baseSize
            isSubpixelText = true
        }
        val widest = lines.maxOfOrNull { fill.measureText(it) } ?: 0f
        val maxWidth = width * MAX_TEXT_WIDTH_FRACTION
        if (widest > maxWidth && widest > 0f) {
            fill.textSize = (fill.textSize * maxWidth / widest).coerceAtLeast(6f)
        }
        val metrics = fill.fontMetrics
        val lineHeight = (metrics.descent - metrics.ascent) * 1.18f
        // Keep the block inside the canvas even for many lines.
        val maxBlock = height * 0.94f
        if (lineHeight * lines.size > maxBlock) {
            val adjust = maxBlock / (lineHeight * lines.size)
            fill.textSize = (fill.textSize * adjust).coerceAtLeast(4f)
        }
        val scaledMetrics = fill.fontMetrics
        val scaledLineHeight = (scaledMetrics.descent - scaledMetrics.ascent) * 1.18f
        val blockHeight = scaledLineHeight * lines.size
        val blockWidth = (lines.maxOfOrNull { fill.measureText(it) } ?: 0f).coerceAtLeast(1f)

        val centerX = (spec.posX.coerceIn(0f, 1f) * width).coerceIn(blockWidth / 2f + 4f, width - blockWidth / 2f - 4f)
        val top = (spec.posY.coerceIn(0f, 1f) * height - blockHeight / 2f)
            .coerceIn(height * 0.02f, (height * 0.98f - blockHeight).coerceAtLeast(height * 0.02f))

        // Optional box behind the block (highlight style).
        if (spec.bgArgb != 0L) {
            val pad = fill.textSize * BOX_PADDING_FRACTION
            val box = RectF(
                centerX - blockWidth / 2f - pad,
                top - pad * 0.6f,
                centerX + blockWidth / 2f + pad,
                top + blockHeight + pad * 0.6f,
            )
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = spec.bgArgb.toInt() }
            canvas.drawRoundRect(box, fill.textSize * BOX_CORNER_FRACTION, fill.textSize * BOX_CORNER_FRACTION, boxPaint)
        }

        // Outline first, then the fill on top, so the fill stays crisp.
        if (spec.strokeWidth > 0f) {
            val stroke = Paint(fill).apply {
                color = spec.strokeArgb.toInt()
                style = Paint.Style.STROKE
                strokeWidth = fill.textSize * spec.strokeWidth.coerceIn(0f, TextStyleSpec.MAX_STROKE)
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            drawLines(canvas, lines, centerX, top, scaledMetrics.ascent, scaledLineHeight, stroke)
        }
        drawLines(canvas, lines, centerX, top, scaledMetrics.ascent, scaledLineHeight, fill)
        return bitmap
    }

    private fun drawLines(
        canvas: Canvas,
        lines: List<String>,
        centerX: Float,
        top: Float,
        ascent: Float,
        lineHeight: Float,
        paint: Paint,
    ) {
        var baseline = top - ascent
        for (line in lines) {
            canvas.drawText(line, centerX, baseline, paint)
            baseline += lineHeight
        }
    }

    fun typefaceFor(spec: TextStyleSpec): Typeface {
        val style = when {
            spec.bold && spec.italic -> Typeface.BOLD_ITALIC
            spec.bold -> Typeface.BOLD
            spec.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return when (spec.font) {
            TextFont.SANS -> Typeface.create("sans-serif", style)
            TextFont.DISPLAY -> Typeface.create("sans-serif-black", if (spec.italic) Typeface.BOLD_ITALIC else Typeface.BOLD)
            TextFont.SERIF -> Typeface.create("serif", style)
            TextFont.MONO -> Typeface.create("monospace", style)
        }
    }
}
