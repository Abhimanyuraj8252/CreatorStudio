package studio.creator.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface

/** Rasterizes a text clip into a transparent bitmap that covers the whole canvas. */
object TextRasterizer {
    fun rasterize(text: String, width: Int, height: Int, colorArgb: Long): Bitmap? {
        if (text.isBlank() || width <= 0 || height <= 0) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val lines = text.lines()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = minOf(width, height) * 0.09f
            isSubpixelText = true
        }
        val widest = lines.maxOfOrNull { paint.measureText(it) } ?: 0f
        val maxWidth = width * 0.9f
        if (widest > maxWidth) paint.textSize = (paint.textSize * maxWidth / widest).coerceAtLeast(8f)
        val metrics = paint.fontMetrics
        val lineHeight = (metrics.descent - metrics.ascent) * 1.15f
        var baseline = height / 2f - lineHeight * lines.size / 2f - metrics.ascent
        for (line in lines) {
            canvas.drawText(line, width / 2f, baseline, paint)
            baseline += lineHeight
        }
        return bitmap
    }
}
