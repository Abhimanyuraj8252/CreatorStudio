package studio.creator.app.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import studio.creator.core.model.MediaKind
import java.io.File
import kotlin.math.roundToInt

/** Decodes real image and video frames from project media files. Returns null when decoding fails. */
object FrameExtractor {

    fun extractFrame(
        file: File,
        kind: MediaKind,
        atMicros: Long,
        maxSizePx: Int,
        exact: Boolean = true,
    ): Bitmap? = try {
        when (kind) {
            MediaKind.IMAGE -> decodeSampledImage(file, maxSizePx)
            MediaKind.VIDEO -> VideoFrameReader().use { it.frame(file, atMicros, maxSizePx, exact) }
            MediaKind.AUDIO -> null
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun decodeSampledImage(file: File, maxSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / (sampleSize * 2) >= maxSizePx) sampleSize *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = try {
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } ?: return null
        return scaleDown(decoded, maxSizePx)
    }

    /** Scales [bitmap] down so its longest side is at most [maxSizePx]. Recycles the input when scaled. */
    fun scaleDown(bitmap: Bitmap, maxSizePx: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSizePx || longest <= 0) return bitmap
        val scale = maxSizePx.toFloat() / longest
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}
