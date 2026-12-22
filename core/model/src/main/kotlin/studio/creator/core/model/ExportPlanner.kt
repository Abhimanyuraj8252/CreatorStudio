package studio.creator.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode

@Serializable
enum class VideoCodec(val label: String) { H264("H.264 / AVC"), HEVC("H.265 / HEVC") }

@Serializable
data class ExportSettings(
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Rational = Rational(30, 1),
    val videoCodec: VideoCodec = VideoCodec.H264,
    val videoBitrateBps: Int = 6_000_000,
    val audioBitrateBps: Int = 128_000,
    val audioChannels: Int = 2,
    val includeAudio: Boolean = true,
)

enum class ExportMode { SMART, QUALITY, TARGET_SIZE, MANUAL }

/** Default export plan: 1080p30 H.264 at the smart bitrate, stereo AAC 128 kbps. */
val EXPORT_SMART_DEFAULT: ExportSettings = ExportSettings(
    width = 1080,
    height = 1920,
    fps = Rational(30, 1),
    videoCodec = VideoCodec.H264,
    videoBitrateBps = ExportPlanner.smartBitrateBps(1080, 1920, Rational(30, 1)),
    audioBitrateBps = 128_000,
)

object ExportPlanner {
    private const val BYTES_PER_MB = 1_000_000.0
    private const val BYTES_PER_MIB = 1_048_576.0
    private const val MUX_OVERHEAD_RATIO = 0.005

    /** Total bitrate in bits per second (video + audio). */
    fun totalBitrate(settings: ExportSettings): Long =
        settings.videoBitrateBps.toLong() + if (settings.includeAudio) settings.audioBitrateBps.toLong() else 0L

    /**
     * Estimated payload bytes before mux overhead:
     * duration_seconds * (video_bps + audio_bps) / 8.
     */
    fun estimatePayloadBytes(durationMicros: Long, settings: ExportSettings): Long {
        if (durationMicros <= 0L) return 0L
        val numerator = BigDecimal.valueOf(durationMicros)
            .multiply(BigDecimal.valueOf(totalBitrate(settings)))
        return numerator.divide(BigDecimal.valueOf(8L * 1_000_000L), 0, RoundingMode.HALF_UP).longValueExact()
    }

    /** Estimated container overhead in bytes (about 0.5% of payload, at least 2 KB). */
    fun estimateMuxOverheadBytes(payloadBytes: Long): Long =
        maxOf(2_048L, (payloadBytes * MUX_OVERHEAD_RATIO).toLong())

    fun estimateTotalBytes(durationMicros: Long, settings: ExportSettings): Long {
        val payload = estimatePayloadBytes(durationMicros, settings)
        return payload + if (payload > 0) estimateMuxOverheadBytes(payload) else 0L
    }

    fun bytesToMegabytes(bytes: Long): Double = bytes / BYTES_PER_MB
    fun bytesToMebibytes(bytes: Long): Double = bytes / BYTES_PER_MIB

    /** Live file-size estimate in decimal MB with 2 decimals. */
    fun formatMegabytes(bytes: Long): String = String.format(java.util.Locale.US, "%.2f MB", bytesToMegabytes(bytes))

    /** Recommended smart bitrate from pixels per frame, frame rate and codec. */
    fun smartBitrateBps(width: Int, height: Int, fps: Rational, codec: VideoCodec = VideoCodec.H264): Int {
        val codecFactor = if (codec == VideoCodec.HEVC) 0.72 else 1.0
        val pixels = width.toDouble() * height.toDouble()
        val frameRate = fps.toDouble().coerceIn(1.0, 240.0)
        val bitsPerPixelPerFrame = 0.085 * codecFactor
        val raw = pixels * frameRate * bitsPerPixelPerFrame
        val clamped = raw.coerceIn(800_000.0, 60_000_000.0)
        return (clamped / 10_000.0).toLong().times(10_000L).toInt()
    }

    /** Video bitrate for a target total file size, or null when the target is too small. */
    fun videoBitrateForTargetBytes(durationMicros: Long, settings: ExportSettings, targetBytes: Long): Long? {
        if (durationMicros <= 0L || targetBytes <= 0L) return null
        val durationSeconds = BigDecimal.valueOf(durationMicros).divide(BigDecimal.valueOf(1_000_000L), 12, RoundingMode.HALF_UP)
        val totalBits = BigDecimal.valueOf(targetBytes).multiply(BigDecimal.valueOf(8L))
        val totalBps = totalBits.divide(durationSeconds, 0, RoundingMode.DOWN)
        val audioBps = if (settings.includeAudio) BigDecimal.valueOf(settings.audioBitrateBps.toLong()) else BigDecimal.ZERO
        // Reserve headroom for mux overhead.
        val usable = totalBps.multiply(BigDecimal.valueOf(1.0 - MUX_OVERHEAD_RATIO))
        val videoBps = usable.subtract(audioBps).toLong()
        if (videoBps < 50_000L) return null
        return videoBps.coerceAtMost(200_000_000L)
    }

    /** True when both dimensions are even, as required by common 4:2:0 encoders. */
    fun hasEvenDimensions(width: Int, height: Int): Boolean = width % 2 == 0 && height % 2 == 0

    /** Returns null when [settings] can be encoded, otherwise a readable problem. */
    fun validateForEncoding(settings: ExportSettings, durationMicros: Long): String? {
        if (durationMicros <= 0L) return "The timeline is empty."
        if (!hasEvenDimensions(settings.width, settings.height)) return "Export size must use even numbers."
        if (settings.width > 8192 || settings.height > 8192) return "Export size is larger than 8192 px."
        if (settings.videoBitrateBps !in 100_000..200_000_000) return "Video bitrate is out of range."
        if (settings.includeAudio && settings.audioBitrateBps !in 32_000..512_000) return "Audio bitrate is out of range."
        val fps = settings.fps
        if (fps.numerator <= 0 || fps.denominator <= 0 || fps.toDouble() < 1.0 || fps.toDouble() > 240.0) {
            return "Frame rate must be between 1 and 240 fps."
        }
        val frames = EncodeSchedule.frameCount(durationMicros, fps)
        if (frames <= 0 || frames.toLong() > 24L * 60 * 60 * 240) return "The timeline is too long to export at this frame rate."
        return null
    }
}
