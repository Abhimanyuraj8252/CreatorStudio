package studio.creator.app.media

import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import studio.creator.core.model.MediaAsset
import studio.creator.core.model.MediaDefaults
import studio.creator.core.model.MediaKind
import studio.creator.core.model.Rational
import java.io.File
import kotlin.math.roundToInt

class MediaProbeException(message: String) : Exception(message)

/**
 * Reads real container and stream metadata from an imported file with MediaExtractor,
 * MediaMetadataRetriever and BitmapFactory. No metadata is invented: a missing value stays 0/null.
 */
object MediaProbe {

    private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "mkv", "webm", "3gp", "3g2", "ts", "mts", "m2ts", "avi", "flv")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "mid", "midi", "wma")
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")

    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return ""
        val ext = name.substring(dot + 1).lowercase()
        return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ext else ""
    }

    /** Detects the media kind from the MIME type first, then from the file extension. */
    fun kindFor(mimeType: String, displayName: String): MediaKind? {
        val mime = mimeType.lowercase().substringBefore(';').trim()
        return when {
            mime.startsWith("video/") -> MediaKind.VIDEO
            mime.startsWith("audio/") -> MediaKind.AUDIO
            mime.startsWith("image/") -> MediaKind.IMAGE
            mime == "application/ogg" || mime == "application/x-flac" -> MediaKind.AUDIO
            else -> when (extensionOf(displayName)) {
                in VIDEO_EXTENSIONS -> MediaKind.VIDEO
                in AUDIO_EXTENSIONS -> MediaKind.AUDIO
                in IMAGE_EXTENSIONS -> MediaKind.IMAGE
                else -> null
            }
        }
    }

    /** Best-effort MIME type for a file name when the content resolver has none. */
    fun guessMime(displayName: String): String = when (extensionOf(displayName)) {
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "3gp" -> "video/3gpp"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "avi" -> "video/x-msvideo"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "wav" -> "audio/x-wav"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "flac" -> "audio/flac"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        "heic", "heif" -> "image/heic"
        else -> "application/octet-stream"
    }

    fun probe(
        file: File,
        mimeType: String,
        displayName: String,
        relativePath: String,
        assetId: String,
        sha256: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): MediaAsset {
        val normalizedMime = mimeType.lowercase().substringBefore(';').trim()
        val kind = kindFor(normalizedMime, displayName)
            ?: throw MediaProbeException("Unsupported file type: $displayName.")
        val common = ProbeCommon(
            file = file,
            mime = if (normalizedMime.startsWith("image/") || normalizedMime.startsWith("video/") || normalizedMime.startsWith("audio/")) normalizedMime else guessMime(displayName),
            displayName = displayName,
            relativePath = relativePath,
            assetId = assetId,
            sha256 = sha256,
            nowEpochMs = nowEpochMs,
        )
        return when (kind) {
            MediaKind.IMAGE -> probeImage(common)
            else -> probeMotion(common)
        }
    }

    private data class ProbeCommon(
        val file: File,
        val mime: String,
        val displayName: String,
        val relativePath: String,
        val assetId: String,
        val sha256: String,
        val nowEpochMs: Long,
    )

    private fun probeImage(common: ProbeCommon): MediaAsset {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(common.file.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw MediaProbeException("Could not read the image: ${common.displayName}.")
        }
        return MediaAsset(
            id = common.assetId,
            kind = MediaKind.IMAGE,
            displayName = common.displayName,
            relativePath = common.relativePath,
            mimeType = common.mime,
            sizeBytes = common.file.length(),
            sha256 = common.sha256,
            width = options.outWidth,
            height = options.outHeight,
            durationMicros = 0L,
            hasVideo = false,
            hasAudio = false,
            importedAtEpochMs = common.nowEpochMs,
        )
    }

    private fun probeMotion(common: ProbeCommon): MediaAsset {
        var videoFormat: MediaFormat? = null
        var audioFormat: MediaFormat? = null
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(common.file.absolutePath)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoFormat == null) videoFormat = format
                if (mime.startsWith("audio/") && audioFormat == null) audioFormat = format
            }
        } catch (e: Exception) {
            throw MediaProbeException("This file could not be read as video or audio.")
        } finally {
            runCatching { extractor.release() }
        }
        if (videoFormat == null && audioFormat == null) {
            throw MediaProbeException("No video or audio track was found in ${common.displayName}.")
        }

        val retriever = MediaMetadataRetriever()
        var metaDurationMs: Long? = null
        var metaRotation: Int? = null
        var metaWidth: Int? = null
        var metaHeight: Int? = null
        var metaBitrate: Int? = null
        var metaFrameRate: Float? = null
        try {
            retriever.setDataSource(common.file.absolutePath)
            metaDurationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            metaRotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
            metaWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            metaHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            metaBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            metaFrameRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()
        } catch (_: Exception) {
            // Fall back to the extractor formats below.
        } finally {
            runCatching { retriever.release() }
        }

        val durationMicros = when {
            videoFormat?.containsKey(MediaFormat.KEY_DURATION) == true -> videoFormat!!.getLong(MediaFormat.KEY_DURATION)
            audioFormat?.containsKey(MediaFormat.KEY_DURATION) == true -> audioFormat!!.getLong(MediaFormat.KEY_DURATION)
            metaDurationMs != null -> metaDurationMs * 1_000L
            else -> 0L
        }
        if (durationMicros < MediaDefaults.MIN_IMPORT_DURATION_MICROS) {
            throw MediaProbeException("The duration of ${common.displayName} could not be read.")
        }

        val vf = videoFormat
        val af = audioFormat
        val width = vf?.intOrNull(MediaFormat.KEY_WIDTH) ?: metaWidth ?: 0
        val height = vf?.intOrNull(MediaFormat.KEY_HEIGHT) ?: metaHeight ?: 0
        val rotation = (((vf?.intOrNull(MediaFormat.KEY_ROTATION) ?: metaRotation ?: 0) % 360) + 360) % 360
        val detectedKind = if (vf != null) MediaKind.VIDEO else MediaKind.AUDIO

        val fpsRaw = vf?.floatOrNull(MediaFormat.KEY_FRAME_RATE)
            ?: vf?.intOrNull(MediaFormat.KEY_FRAME_RATE)?.toFloat()
            ?: metaFrameRate
        val frameRate = fpsRaw?.takeIf { it > 0f && it <= 1_000f }?.let { fps ->
            Rational((fps * 1_000f).roundToInt().toLong(), 1_000L).reduced()
        }
        val bitrate = metaBitrate?.takeIf { it > 0 }
            ?: ((vf?.intOrNull(MediaFormat.KEY_BIT_RATE) ?: 0) + (af?.intOrNull(MediaFormat.KEY_BIT_RATE) ?: 0)).takeIf { it > 0 }
            ?: 0
        val trackMime = when {
            detectedKind == MediaKind.VIDEO -> vf?.getString(MediaFormat.KEY_MIME)
            else -> af?.getString(MediaFormat.KEY_MIME)
        }

        return MediaAsset(
            id = common.assetId,
            kind = detectedKind,
            displayName = common.displayName,
            relativePath = common.relativePath,
            mimeType = trackMime ?: common.mime,
            sizeBytes = common.file.length(),
            sha256 = common.sha256,
            width = if (detectedKind == MediaKind.VIDEO) width else 0,
            height = if (detectedKind == MediaKind.VIDEO) height else 0,
            durationMicros = durationMicros,
            rotationDegrees = if (detectedKind == MediaKind.VIDEO) rotation else 0,
            videoCodec = vf?.getString(MediaFormat.KEY_MIME),
            videoFrameRate = if (detectedKind == MediaKind.VIDEO) frameRate else null,
            hasVideo = vf != null,
            hasAudio = af != null,
            audioCodec = af?.getString(MediaFormat.KEY_MIME),
            audioSampleRate = af?.intOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: 0,
            audioChannels = af?.intOrNull(MediaFormat.KEY_CHANNEL_COUNT) ?: 0,
            bitrateBps = bitrate,
            importedAtEpochMs = common.nowEpochMs,
        )
    }

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private fun MediaFormat.floatOrNull(key: String): Float? =
        if (containsKey(key)) runCatching { getFloat(key) }.getOrNull() else null
}
