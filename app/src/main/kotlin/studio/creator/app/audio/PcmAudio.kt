package studio.creator.app.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import studio.creator.core.model.AudioMath
import studio.creator.core.model.Clip
import studio.creator.core.model.EncodeSchedule
import studio.creator.core.model.Micros
import studio.creator.core.model.TimeMaps
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decoded PCM16 audio of one asset, stored as a little-endian raw file. */
data class PcmFile(val file: File, val sampleRate: Int, val channels: Int, val frames: Long)

object PcmDecoder {
    /**
     * Decodes the first audio track of [source] to interleaved PCM16 in a temp [target] file at
     * the source sample rate. Returns null when the file has no audio track. Throws when the
     * track exists but cannot be decoded (for example an unsupported PCM packing).
     */
    fun decode(source: File, target: File): PcmFile? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(source.absolutePath)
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
            val inputFormat = format ?: return null
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = inputFormat.intOr(MediaFormat.KEY_SAMPLE_RATE) ?: EncodeSchedule.OUTPUT_SAMPLE_RATE
            var channels = (inputFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT) ?: 1).coerceIn(1, 8)
            extractor.selectTrack(trackIndex)
            val codec = MediaCodec.createDecoderByType(mime)
            decoder = codec
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            var framesWritten = 0L
            var inputDone = false
            var outputDone = false
            var idleLoops = 0
            val info = MediaCodec.BufferInfo()
            BufferedOutputStream(FileOutputStream(target), 256 * 1024).use { out ->
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(20_000)
                        if (inputIndex >= 0) {
                            val buffer = codec.getInputBuffer(inputIndex)
                            val size = if (buffer == null) {
                                -1
                            } else {
                                buffer.clear()
                                extractor.readSampleData(buffer, 0)
                            }
                            if (size < 0) {
                                codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outputIndex = codec.dequeueOutputBuffer(info, 20_000)
                    if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outputFormat = codec.outputFormat
                        outputFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT)?.let { channels = it.coerceIn(1, 8) }
                        outputFormat.intOr(MediaFormat.KEY_SAMPLE_RATE)?.let { sampleRate = it }
                        outputFormat.intOr(MediaFormat.KEY_PCM_ENCODING)?.let { pcmEncoding = it }
                        if (pcmEncoding != AudioFormat.ENCODING_PCM_16BIT && pcmEncoding != AudioFormat.ENCODING_PCM_FLOAT) {
                            throw IllegalStateException("Unsupported audio PCM encoding ($pcmEncoding).")
                        }
                    } else if (outputIndex >= 0) {
                        idleLoops = 0
                        if (info.size > 0) {
                            val output = codec.getOutputBuffer(outputIndex)
                            if (output != null) {
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                val data = ByteArray(info.size)
                                output.get(data)
                                val frameBytes = channels * 2
                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    val floats = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                    val frames = floats.remaining() / channels
                                    val bytes = ByteBuffer.allocate(frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
                                    for (sample in 0 until frames * channels) {
                                        bytes.putShort((floats.get(sample).coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                                    }
                                    out.write(bytes.array(), 0, frames * frameBytes)
                                    framesWritten += frames
                                } else {
                                    val usable = data.size / frameBytes * frameBytes
                                    if (usable > 0) {
                                        out.write(data, 0, usable)
                                        framesWritten += usable / frameBytes
                                    }
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    } else if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                        idleLoops++
                        if (idleLoops > 200) break
                    }
                }
            }
            return PcmFile(target, sampleRate, channels, framesWritten)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun MediaFormat.intOr(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null
}

/**
 * Mixes the active audio clips of a project into interleaved float PCM at [outputSampleRate].
 * Clips are read from temp PCM files; speed, reverse and hold use TimeMaps so audio follows
 * the same source-time mapping as video. There is no pitch-preserving stretch yet.
 */
class PcmMixer(
    clips: List<Pair<Clip, PcmFile>>,
    private val outputSampleRate: Int = EncodeSchedule.OUTPUT_SAMPLE_RATE,
    private val outputChannels: Int = 2,
) : AutoCloseable {
    private class Reader(
        val clip: Clip,
        val pcm: PcmFile,
        val file: RandomAccessFile,
        val gain: Float,
        val startFrame: Long,
        val endFrame: Long,
        val fadeInFrames: Long,
        val fadeOutFrames: Long,
    ) {
        val frameBytes: Int = pcm.channels * 2
        val scratch = FloatArray(pcm.channels)
        val cacheData = ByteArray(frameBytes * CACHE_FRAMES)
        var cacheStart = -1L
        var cacheCount = 0
    }

    private val readers: List<Reader> = ArrayList<Reader>(clips.size).also { opened ->
        try {
            for ((clip, pcm) in clips) {
                opened += Reader(
                    clip = clip,
                    pcm = pcm,
                    file = RandomAccessFile(pcm.file, "r"),
                    gain = AudioMath.dbToGain(clip.volumeDb),
                    startFrame = frameAtOrAfter(clip.timelineStartMicros, outputSampleRate),
                    endFrame = frameAtOrAfter(clip.timelineEndMicros, outputSampleRate),
                    fadeInFrames = framesFor(clip.fadeInMicros, outputSampleRate),
                    fadeOutFrames = framesFor(clip.fadeOutMicros, outputSampleRate),
                )
            }
        } catch (e: Exception) {
            // Never leave earlier readers open when one source file cannot be read.
            opened.forEach { runCatching { it.file.close() } }
            throw e
        }
    }

    /** Mixes [frames] output frames starting at output frame [startFrame] into [out] (cleared first). */
    fun mix(startFrame: Long, out: FloatArray, frames: Int) {
        require(out.size >= frames * outputChannels) { "output buffer is too small" }
        java.util.Arrays.fill(out, 0, frames * outputChannels, 0f)
        for (reader in readers) {
            val from = maxOf(startFrame, reader.startFrame)
            val to = minOf(startFrame + frames, reader.endFrame)
            if (from >= to) continue
            for (frame in from until to) {
                val localMicros = EncodeSchedule.sampleToMicros(frame, outputSampleRate) - reader.clip.timelineStartMicros
                val sourceMicros = TimeMaps.sourceAt(reader.clip, localMicros)
                val sourcePos = sourceMicros.toDouble() * reader.pcm.sampleRate / Micros.PER_SECOND
                if (!readFrame(reader, sourcePos)) continue
                val base = ((frame - startFrame) * outputChannels).toInt()
                val gain = reader.gain * AudioMath.fadeGain(frame, reader.startFrame, reader.endFrame, reader.fadeInFrames, reader.fadeOutFrames)
                for (channel in 0 until outputChannels) {
                    val sourceChannel = if (reader.pcm.channels == 1) 0 else channel % reader.pcm.channels
                    out[base + channel] += reader.scratch[sourceChannel] * gain
                }
            }
        }
        for (index in 0 until frames * outputChannels) out[index] = out[index].coerceIn(-1f, 1f)
    }

    private fun readFrame(reader: Reader, position: Double): Boolean {
        val frames = reader.pcm.frames
        if (frames <= 0 || position < 0.0 || position > (frames - 1).toDouble()) return false
        val index = position.toInt()
        val hasNext = index.toLong() + 1L < frames
        val cacheEnd = reader.cacheStart + reader.cacheCount
        if (reader.cacheCount == 0 || index < reader.cacheStart || index >= cacheEnd || (hasNext && index + 1 >= cacheEnd)) {
            fillCache(reader, index.toLong())
            if (reader.cacheCount == 0) return false
        }
        val offset = ((index - reader.cacheStart) * reader.frameBytes).toInt()
        val nextOffset = if (hasNext) offset + reader.frameBytes else offset
        val fraction = (position - index).toFloat()
        for (channel in 0 until reader.pcm.channels) {
            val channelOffset = channel * 2
            val a = shortAt(reader.cacheData, offset + channelOffset) / 32768f
            val b = if (nextOffset != offset) shortAt(reader.cacheData, nextOffset + channelOffset) / 32768f else a
            reader.scratch[channel] = a + (b - a) * fraction
        }
        return true
    }

    /** Reads up to [CACHE_FRAMES] frames starting at [firstFrame] so reads do not seek per sample. */
    private fun fillCache(reader: Reader, firstFrame: Long) {
        val remaining = reader.pcm.frames - firstFrame
        val wantedFrames = minOf(CACHE_FRAMES.toLong(), remaining).toInt()
        if (wantedFrames <= 0) {
            reader.cacheStart = -1L
            reader.cacheCount = 0
            return
        }
        val wantedBytes = wantedFrames * reader.frameBytes
        reader.file.seek(firstFrame * reader.frameBytes)
        var read = 0
        while (read < wantedBytes) {
            val count = reader.file.read(reader.cacheData, read, wantedBytes - read)
            if (count <= 0) break
            read += count
        }
        reader.cacheStart = firstFrame
        reader.cacheCount = read / reader.frameBytes
    }

    private fun shortAt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) or (bytes[offset + 1].toInt() shl 8)).toShort().toInt()

    override fun close() {
        readers.forEach { runCatching { it.file.close() } }
    }

    private companion object {
        const val CACHE_FRAMES = 2048

        /** First output frame at or after [micros]. Split into whole seconds so it cannot overflow. */
        fun frameAtOrAfter(micros: Long, sampleRate: Int): Long =
            (micros / Micros.PER_SECOND) * sampleRate +
                ((micros % Micros.PER_SECOND) * sampleRate + Micros.PER_SECOND - 1) / Micros.PER_SECOND

        /** Output frames that fit in [micros], rounded down. Split so it cannot overflow. */
        fun framesFor(micros: Long, sampleRate: Int): Long {
            if (micros <= 0L) return 0L
            return (micros / Micros.PER_SECOND) * sampleRate + (micros % Micros.PER_SECOND) * sampleRate / Micros.PER_SECOND
        }
    }
}
