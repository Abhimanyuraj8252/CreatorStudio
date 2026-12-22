package studio.creator.app.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import studio.creator.app.audio.PcmDecoder
import studio.creator.app.audio.PcmFile
import studio.creator.app.audio.PcmMixer
import studio.creator.core.model.AudioPlanner
import studio.creator.core.model.EncodeSchedule
import studio.creator.core.model.Project
import studio.creator.core.project.ProjectRepository
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Exports only the sound of a project (or of one clip) as an M4A file: AAC-LC audio in an
 * MPEG-4 container with no video track, so the file is far smaller than the video.
 * Uses the same decoder, mixer and TimeMaps mapping as the MP4 export and preview playback.
 */
class AudioExporter(
    private val context: Context,
    private val repository: ProjectRepository,
    private val workDir: File,
) {
    suspend fun export(
        project: Project,
        bitrateBps: Int,
        channels: Int = 2,
        onProgress: (ExportProgress) -> Unit,
    ): ExportResult {
        if (bitrateBps !in MIN_AUDIO_BPS..MAX_AUDIO_BPS) {
            throw ExportException("Audio bitrate must be between ${MIN_AUDIO_BPS / 1000} and ${MAX_AUDIO_BPS / 1000} kbps.")
        }
        val durationUs = project.durationMicros
        if (durationUs <= 0L) throw ExportException("The timeline is empty. Add a video or audio clip first.")
        val mixPlan = AudioPlanner.mixClips(project)
        if (mixPlan.isEmpty()) throw ExportException("There is no sound to save. Add an audio clip, or a video clip with sound that is not muted.")
        if (!workDir.exists() && !workDir.mkdirs()) throw ExportException("Could not create the export work folder.")
        val outputFile = File(workDir, "audio-${System.nanoTime()}.m4a")
        val pcmTemps = ArrayList<File>()
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var mixer: PcmMixer? = null
        var encoded = false
        fun report(stage: String, fraction: Float) = onProgress(ExportProgress(stage, fraction.coerceIn(0f, 1f)))

        try {
            report("Preparing audio", 0f)
            val decoded = LinkedHashMap<String, PcmFile>()
            for (mix in mixPlan) {
                val assetId = mix.asset.id
                if (assetId in decoded) continue
                val source = repository.assetFile(project.id, mix.asset.relativePath)?.takeIf { it.exists() } ?: continue
                val temp = File(workDir, "audio-pcm-$assetId-${System.nanoTime()}.raw")
                pcmTemps += temp
                val pcm = runCatching { PcmDecoder.decode(source, temp) }.getOrNull()
                if (pcm != null && pcm.frames > 0) decoded[assetId] = pcm else temp.delete()
            }
            val clips = mixPlan.mapNotNull { mix -> decoded[mix.asset.id]?.let { mix.clip to it } }
            if (clips.isEmpty()) throw ExportException("The sound of this timeline could not be decoded on this device.")

            val sampleRate = EncodeSchedule.OUTPUT_SAMPLE_RATE
            val totalSamples = EncodeSchedule.aacPaddedSamples(EncodeSchedule.pcmSamplesForDuration(durationUs, sampleRate))
            if (totalSamples <= 0L) throw ExportException("The timeline is too short to save as audio.")
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            val codec = try {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            } catch (_: Exception) {
                throw ExportException("This device has no AAC audio encoder.")
            }
            encoder = codec
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val mux = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val activeMixer = PcmMixer(clips, sampleRate, channels)
            mixer = activeMixer

            var audioTrack = -1
            val pending = ArrayList<Pair<ByteArray, MediaCodec.BufferInfo>>()
            fun writeSample(index: Int, info: MediaCodec.BufferInfo) {
                val output = codec.getOutputBuffer(index) ?: return
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                if (info.size <= 0) return
                output.position(info.offset)
                output.limit(info.offset + info.size)
                if (audioTrack >= 0) {
                    mux.writeSampleData(audioTrack, output, info)
                } else {
                    val bytes = ByteArray(info.size)
                    output.get(bytes)
                    pending += bytes to MediaCodec.BufferInfo().apply { set(0, bytes.size, info.presentationTimeUs, info.flags) }
                }
            }
            fun drain(endOfStream: Boolean): Boolean {
                val info = MediaCodec.BufferInfo()
                var idle = 0
                while (true) {
                    val index = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (audioTrack < 0) {
                                audioTrack = mux.addTrack(codec.outputFormat)
                                mux.start()
                                for ((bytes, sampleInfo) in pending) {
                                    mux.writeSampleData(audioTrack, ByteBuffer.wrap(bytes), sampleInfo)
                                }
                                pending.clear()
                            }
                        }
                        index >= 0 -> {
                            idle = 0
                            writeSample(index, info)
                            codec.releaseOutputBuffer(index, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                        }
                        index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) return false
                            idle++
                            if (idle > 500) throw ExportException("The audio encoder stopped responding.")
                        }
                    }
                }
            }

            val mix = FloatArray(EncodeSchedule.AAC_FRAME_SAMPLES * channels)
            val pcm = ByteBuffer.allocate(EncodeSchedule.AAC_FRAME_SAMPLES * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
            var cursor = 0L
            while (cursor < totalSamples) {
                if (!coroutineContext.isActive) throw CancellationException("Export cancelled.")
                val frames = minOf(EncodeSchedule.AAC_FRAME_SAMPLES.toLong(), totalSamples - cursor).toInt()
                activeMixer.mix(cursor, mix, frames)
                pcm.clear()
                for (index in 0 until frames) {
                    for (channel in 0 until channels) {
                        pcm.putShort((mix[index * channels + channel].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                    }
                }
                val bytes = frames * channels * 2
                val ptsUs = cursor * 1_000_000L / sampleRate
                var idle = 0
                while (true) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val input = codec.getInputBuffer(inputIndex) ?: throw ExportException("The audio encoder returned no input buffer.")
                        input.clear()
                        input.put(pcm.array(), 0, bytes)
                        codec.queueInputBuffer(inputIndex, 0, bytes, ptsUs, 0)
                        break
                    }
                    idle++
                    if (idle > 500) throw ExportException("The audio encoder stopped accepting data.")
                }
                drain(endOfStream = false)
                cursor += frames
                report("Encoding audio ${(cursor * 100 / totalSamples).coerceAtMost(100)}%", 0.95f * cursor / totalSamples)
            }
            var idle = 0
            while (true) {
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    break
                }
                idle++
                if (idle > 500) throw ExportException("The audio encoder stopped accepting data.")
            }
            drain(endOfStream = true)
            report("Finishing file", 0.99f)
            encoded = true
        } finally {
            runCatching { mixer?.close() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            encoder?.let { codec ->
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            pcmTemps.forEach { it.delete() }
            if (!encoded) outputFile.delete()
        }

        val output = try {
            ExportDestination.publishAudio(context, outputFile, ExportDestination.newAudioDisplayName(project.name))
        } catch (e: Exception) {
            outputFile.delete()
            throw ExportException(e.message ?: "Could not save the audio file.")
        }
        report("Done", 1f)
        return ExportResult(output, frameCount = 0, hadAudio = true)
    }

    private companion object {
        const val MIN_AUDIO_BPS = 32_000
        const val MAX_AUDIO_BPS = 512_000
    }
}
