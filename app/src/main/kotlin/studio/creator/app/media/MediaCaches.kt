package studio.creator.app.media

import android.graphics.Bitmap
import studio.creator.core.model.MediaAsset
import studio.creator.core.model.MediaKind
import studio.creator.core.project.ProjectRepository
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Persistent on-device cache for derived media data (thumbnails and waveform peaks).
 * Cached files are keyed by asset id and can always be rebuilt from the project asset.
 */
class MediaCaches(root: File) {

    private val thumbnailsDir = File(root, "thumbnails")
    private val waveformsDir = File(root, "waveforms")

    fun ensureThumbnail(projectId: String, asset: MediaAsset, repository: ProjectRepository) {
        if (asset.kind == MediaKind.AUDIO) return
        val target = File(thumbnailsDir, "${asset.id}.jpg")
        if (target.exists() && target.length() > 0L) return
        val file = repository.assetFile(projectId, asset.relativePath)?.takeIf { it.exists() } ?: return
        val atMicros = if (asset.kind == MediaKind.VIDEO) minOf(asset.durationMicros / 3, 1_000_000L).coerceAtLeast(0L) else 0L
        val bitmap = FrameExtractor.extractFrame(file, asset.kind, atMicros, 512, exact = false) ?: return
        try {
            thumbnailsDir.mkdirs()
            val tmp = File(thumbnailsDir, "${asset.id}.jpg.part")
            FileOutputStream(tmp).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 84, out) }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (_: Exception) {
            // A thumbnail is cache data. A failure must not fail the import.
        } finally {
            bitmap.recycle()
        }
    }

    fun ensureWaveform(projectId: String, asset: MediaAsset, repository: ProjectRepository) {
        if (!asset.hasAudio) return
        val target = File(waveformsDir, "${asset.id}.wave")
        if (target.exists() && target.length() > 0L) return
        val file = repository.assetFile(projectId, asset.relativePath)?.takeIf { it.exists() } ?: return
        val data = runCatching { WaveformExtractor.extract(file) }.getOrNull() ?: return
        saveWaveform(asset.id, data)
    }

    fun saveWaveform(assetId: String, data: WaveformData) {
        waveformsDir.mkdirs()
        val text = buildString {
            append("waveform-v1 ").append(data.durationMicros).append(' ').append(data.peaks.size).append('\n')
            append(data.peaks.joinToString(",") { String.format(Locale.US, "%.4f", it) })
        }
        val target = File(waveformsDir, "$assetId.wave")
        val tmp = File(waveformsDir, "$assetId.wave.part")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    fun loadWaveform(assetId: String): List<Float>? {
        val file = File(waveformsDir, "$assetId.wave")
        if (!file.exists()) return null
        return try {
            val lines = file.readLines()
            if (lines.size < 2) return null
            val header = lines[0].split(' ')
            if (header.getOrNull(0) != "waveform-v1") return null
            val count = header.getOrNull(2)?.toIntOrNull() ?: return null
            if (count <= 0) return null
            val peaks = lines[1].split(',').mapNotNull { it.trim().toFloatOrNull() }
            if (peaks.size == count) peaks else null
        } catch (_: Exception) {
            null
        }
    }

    /** Decodes the cached JPEG thumbnail of an asset, scaled down to about [maxSizePx]. */
    fun loadThumbnail(assetId: String, maxSizePx: Int = 160): Bitmap? {
        val file = File(thumbnailsDir, "$assetId.jpg")
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= maxSizePx) sample *= 2
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
