package studio.creator.core.model

/** Pure waveform peak helpers. Samples are signed 16-bit PCM; peaks are normalized to 0..1. */
object Waveform {
    const val DEFAULT_BUCKETS = 512

    /**
     * Splits interleaved PCM16 [samples] into [bucketCount] time buckets and returns the largest
     * absolute sample value in each bucket. A value of 32768 and -32768 both map to 1.0.
     */
    fun peaksFromPcm16(samples: ShortArray, channels: Int, bucketCount: Int): List<Float> {
        require(channels > 0) { "channels must be > 0" }
        require(bucketCount > 0) { "bucketCount must be > 0" }
        val peaks = FloatArray(bucketCount)
        val frames = samples.size / channels
        if (frames == 0) return peaks.toList()
        for (frame in 0 until frames) {
            var peak = 0
            for (channel in 0 until channels) {
                val value = kotlin.math.abs(samples[frame * channels + channel].toInt())
                if (value > peak) peak = value
            }
            val bucket = ((frame.toLong() * bucketCount) / frames).toInt().coerceIn(0, bucketCount - 1)
            val normalized = peak / 32768f
            if (normalized > peaks[bucket]) peaks[bucket] = normalized
        }
        return peaks.toList()
    }

    /** Resamples a peak list to [targetBuckets], keeping the maximum peak in each new bucket. */
    fun resample(peaks: List<Float>, targetBuckets: Int): List<Float> {
        if (targetBuckets <= 0) return emptyList()
        if (peaks.isEmpty()) return List(targetBuckets) { 0f }
        if (peaks.size == targetBuckets) return peaks
        return List(targetBuckets) { index ->
            val start = (index.toLong() * peaks.size / targetBuckets).toInt().coerceIn(0, peaks.size - 1)
            val rawEnd = ((index + 1).toLong() * peaks.size / targetBuckets).toInt()
            val end = rawEnd.coerceAtLeast(start + 1).coerceAtMost(peaks.size)
            var max = 0f
            for (i in start until end) if (peaks[i] > max) max = peaks[i]
            max
        }
    }
}
