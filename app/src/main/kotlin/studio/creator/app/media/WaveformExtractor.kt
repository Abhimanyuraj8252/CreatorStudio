package studio.creator.app.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import studio.creator.core.model.Waveform
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs

data class WaveformData(val peaks: List<Float>, val durationMicros: Long)

/**
 * Decodes the first audio track of a file to PCM with MediaCodec and reduces it to peak buckets.
 * Works for audio files and for the audio track of video files.
 */
object WaveformExtractor {

    private const val CHUNK_FRAMES = 1_024L
    private const val MAX_CHUNKS = 400_000

    fun extract(file: File, bucketCount: Int = Waveform.DEFAULT_BUCKETS): WaveformData {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(index)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = index
                    format = candidate
                    break
                }
            }
            if (trackIndex < 0 || format == null) throw MediaProbeException("This file has no audio track.")
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw MediaProbeException("Unknown audio format.")
            val durationMicros = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            channels = channels.coerceAtLeast(1)

            extractor.selectTrack(trackIndex)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val chunkPeaks = ArrayList<Float>(1_024)
            var chunkMax = 0f
            var chunkFrames = 0L
            var inputDone = false
            var outputDone = false
            var idleLoops = 0
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            val info = MediaCodec.BufferInfo()

            fun addFramePeak(peak: Int) {
                val normalized = abs(peak) / 32768f
                if (normalized > chunkMax) chunkMax = normalized
                chunkFrames++
                if (chunkFrames >= CHUNK_FRAMES) {
                    if (chunkPeaks.size < MAX_CHUNKS) chunkPeaks.add(chunkMax)
                    chunkMax = 0f
                    chunkFrames = 0L
                }
            }

            while (!outputDone) {
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(20_000)
                    if (inputIndex >= 0) {
                        val buffer = decoder.getInputBuffer(inputIndex)
                        val sampleSize = if (buffer == null) {
                            -1
                        } else {
                            buffer.clear()
                            extractor.readSampleData(buffer, 0)
                        }
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(info, 20_000)
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outputFormat = decoder.outputFormat
                    if (outputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    }
                    if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                } else if (outputIndex >= 0) {
                    idleLoops = 0
                    if (info.size > 0) {
                        val output = decoder.getOutputBuffer(outputIndex)
                        if (output != null) {
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            val safeChannels = channels.coerceAtLeast(1)
                            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val floats = output.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                val count = floats.remaining()
                                var index = 0
                                while (index + safeChannels <= count) {
                                    var peak = 0f
                                    for (channel in 0 until safeChannels) {
                                        val value = abs(floats.get(index + channel))
                                        if (value > peak) peak = value
                                    }
                                    addFramePeak((peak.coerceIn(0f, 1f) * 32768f).toInt())
                                    index += safeChannels
                                }
                            } else {
                                val shorts = output.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val count = shorts.remaining()
                                var index = 0
                                while (index + safeChannels <= count) {
                                    var peak = 0
                                    for (channel in 0 until safeChannels) {
                                        val value = abs(shorts.get(index + channel).toInt())
                                        if (value > peak) peak = value
                                    }
                                    addFramePeak(peak)
                                    index += safeChannels
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outputIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    idleLoops++
                    if (idleLoops > 200) break
                }
            }

            if (chunkFrames > 0 && chunkPeaks.size < MAX_CHUNKS) chunkPeaks.add(chunkMax)
            val peaks = if (chunkPeaks.isEmpty()) List(bucketCount) { 0f } else Waveform.resample(chunkPeaks, bucketCount)
            return WaveformData(peaks = peaks, durationMicros = durationMicros)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
