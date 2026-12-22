package studio.creator.core.model

/** Exact frame and audio sample schedules for export encoding. */
object EncodeSchedule {
    /** AAC-LC frame size in PCM samples. */
    const val AAC_FRAME_SAMPLES = 1024

    /** Output PCM sample rate used by the exporter. */
    const val OUTPUT_SAMPLE_RATE = 48_000

    /** Number of video frames needed so the last frame covers the whole timeline. */
    fun frameCount(durationMicros: Long, fps: Rational): Int {
        if (durationMicros <= 0L) return 0
        val numerator = durationMicros * fps.numerator
        val denominator = Micros.PER_SECOND * fps.denominator
        return ((numerator + denominator - 1) / denominator).toInt()
    }

    /** Presentation timestamp of frame [index] in microseconds (floor, never accumulates drift). */
    fun presentationTimeUs(index: Int, fps: Rational): Long {
        require(index >= 0) { "frame index must be >= 0" }
        return index.toLong() * Micros.PER_SECOND * fps.denominator / fps.numerator
    }

    /** Timeline time in microseconds of output sample [sampleIndex] at [sampleRate]. */
    fun sampleToMicros(sampleIndex: Long, sampleRate: Int): Long {
        require(sampleRate > 0) { "sample rate must be > 0" }
        return sampleIndex * Micros.PER_SECOND / sampleRate
    }

    /** PCM samples at [sampleRate] that cover [durationMicros], rounded up. */
    fun pcmSamplesForDuration(durationMicros: Long, sampleRate: Int): Long {
        if (durationMicros <= 0L || sampleRate <= 0) return 0L
        return (durationMicros * sampleRate + Micros.PER_SECOND - 1) / Micros.PER_SECOND
    }

    /** Rounds [samples] up to a whole number of AAC frames. */
    fun aacPaddedSamples(samples: Long): Long {
        if (samples <= 0L) return 0L
        return ((samples + AAC_FRAME_SAMPLES - 1) / AAC_FRAME_SAMPLES) * AAC_FRAME_SAMPLES
    }
}

/** Pure PCM helpers for audio mixing. PCM16 data is interleaved signed 16-bit. */
object AudioMath {
    /** Lowest clip gain the editor accepts (silence for practical purposes). */
    const val MIN_VOLUME_DB = -60f

    /** Highest clip gain the editor accepts. */
    const val MAX_VOLUME_DB = 24f

    /** Converts a decibel gain to a linear gain. 0 dB is 1.0, -6 dB is about 0.5. */
    fun dbToGain(db: Float): Float = Math.pow(10.0, db / 20.0).toFloat()

    /**
     * Linear fade envelope for output frame [frame] of a clip that spans [startFrame] until
     * [endFrame] (exclusive). [fadeInFrames] and [fadeOutFrames] are measured in output frames.
     * Returns 0..1; when the two fades overlap, the lower curve wins.
     */
    fun fadeGain(frame: Long, startFrame: Long, endFrame: Long, fadeInFrames: Long, fadeOutFrames: Long): Float {
        if (endFrame <= startFrame) return 0f
        val position = frame - startFrame
        if (position < 0L || frame >= endFrame) return 0f
        var gain = 1f
        if (fadeInFrames > 0L) gain = minOf(gain, (position + 1).toFloat() / fadeInFrames.toFloat())
        if (fadeOutFrames > 0L) gain = minOf(gain, (endFrame - frame).toFloat() / fadeOutFrames.toFloat())
        return gain.coerceIn(0f, 1f)
    }

    /**
     * Reads one linearly interpolated frame at fractional frame position [framePos] from
     * interleaved PCM16 [pcm]. Writes [channels] values in -1..1 to [out].
     * Returns false when [framePos] is outside the source.
     */
    fun readFrame(pcm: ShortArray, channels: Int, framePos: Double, out: FloatArray): Boolean {
        require(channels > 0) { "channels must be > 0" }
        require(out.size >= channels) { "out is smaller than the channel count" }
        val frames = pcm.size / channels
        if (frames <= 0 || framePos < 0.0 || framePos > (frames - 1).toDouble()) return false
        val index = framePos.toInt()
        val next = minOf(index + 1, frames - 1)
        val fraction = (framePos - index).toFloat()
        for (channel in 0 until channels) {
            val a = pcm[index * channels + channel] / 32768f
            val b = pcm[next * channels + channel] / 32768f
            out[channel] = a + (b - a) * fraction
        }
        return true
    }
}
