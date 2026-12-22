package studio.creator.app.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import studio.creator.app.audio.PcmDecoder
import studio.creator.app.audio.PcmFile
import studio.creator.app.audio.PcmMixer
import studio.creator.app.media.FrameExtractor
import studio.creator.app.media.VideoFrameReader
import studio.creator.app.render.GlCompositor
import studio.creator.core.model.AudioPlanner
import studio.creator.core.model.ClipKind
import studio.creator.core.model.EncodeSchedule
import studio.creator.core.model.ExportPlanner
import studio.creator.core.model.ExportSettings
import studio.creator.core.model.FrameLayer
import studio.creator.core.model.FramePlanner
import studio.creator.core.model.Project
import studio.creator.core.model.VideoCodec
import studio.creator.core.project.ProjectRepository
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

class ExportException(message: String) : Exception(message)

data class ExportProgress(val stage: String, val fraction: Float)

data class ExportResult(val output: ExportOutput, val frameCount: Int, val hadAudio: Boolean)

/**
 * Exports a project to an MP4 file: H.264 or H.265 video through MediaCodec, frames rendered
 * by the OpenGL ES compositor into the encoder input surface, and AAC-LC audio mixed from the
 * project's audio clips through TimeMaps. Audio is written after video, so the MP4 is not
 * interleaved (MediaMuxer buffers both tracks correctly).
 *
 * The track formats come from each encoder's INFO_OUTPUT_FORMAT_CHANGED callback. Until both
 * formats are known, encoded samples are buffered in memory, then the muxer starts with both
 * tracks. Call from one background thread. Throws [ExportException] with a readable message on
 * failure, or [CancellationException] when cancelled; no partial file is kept in either case.
 */
class Mp4Exporter(
    private val context: Context,
    private val repository: ProjectRepository,
    private val workDir: File,
) {
    suspend fun export(
        project: Project,
        settings: ExportSettings,
        onProgress: (ExportProgress) -> Unit,
    ): ExportResult {
        ExportPlanner.validateForEncoding(settings, project.durationMicros)?.let { throw ExportException(it) }
        if (!workDir.exists() && !workDir.mkdirs()) throw ExportException("Could not create the export work folder.")
        val outputFile = File(workDir, "export-${System.nanoTime()}.mp4")
        val pcmTemps = ArrayList<File>()
        val channels = settings.audioChannels.coerceIn(1, 2)
        val durationUs = project.durationMicros

        fun report(stage: String, fraction: Float) = onProgress(ExportProgress(stage, fraction.coerceIn(0f, 1f)))

        report("Preparing media", 0f)
        val plannedMixClips = if (settings.includeAudio) AudioPlanner.mixClips(project) else emptyList()
        val decoded = LinkedHashMap<String, PcmFile>()
        for (mix in plannedMixClips) {
            val assetId = mix.asset.id
            if (assetId in decoded) continue
            val source = repository.assetFile(project.id, mix.asset.relativePath) ?: continue
            if (!source.exists()) continue
            val temp = File(workDir, "pcm-$assetId-${System.nanoTime()}.raw")
            pcmTemps += temp
            val pcm = runCatching { PcmDecoder.decode(source, temp) }.getOrNull()
            if (pcm != null && pcm.frames > 0) decoded[assetId] = pcm else temp.delete()
        }
        val mixClips = plannedMixClips.mapNotNull { mix -> decoded[mix.asset.id]?.let { mix.clip to it } }
        val hadAudio = mixClips.isNotEmpty()

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var sink: MuxSink? = null
        var compositor: GlCompositor? = null
        var mixer: PcmMixer? = null
        // Access-ordered so the least recently used image is evicted first when the budget is exceeded.
        val imageCache = LinkedHashMap<String, Bitmap>(8, 0.75f, true)
        var imageCacheBytes = 0L
        val videoReaders = HashMap<String, VideoFrameReader>()
        var frameCount = 0
        var encoded = false
        try {
            // ---- video encoder with a Surface input
            val videoMime = if (settings.videoCodec == VideoCodec.HEVC) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
            val fpsInt = kotlin.math.round(settings.fps.toDouble()).toInt().coerceAtLeast(1)
            val videoFormat = MediaFormat.createVideoFormat(videoMime, settings.width, settings.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, settings.videoBitrateBps)
                setInteger(MediaFormat.KEY_FRAME_RATE, fpsInt)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val vEncoder = try {
                MediaCodec.createEncoderByType(videoMime)
            } catch (_: Exception) {
                throw ExportException("This device has no ${settings.videoCodec.label} video encoder.")
            }
            videoEncoder = vEncoder
            vEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = vEncoder.createInputSurface()
            inputSurface = surface
            vEncoder.start()

            val muxSink = MuxSink(outputFile)
            sink = muxSink
            val gl = GlCompositor().also { it.init() }
            compositor = gl

            val maxDimension = maxOf(settings.width, settings.height)
            // Decoded layers are capped so an 8K canvas cannot allocate one huge bitmap per layer.
            val decodeSizePx = minOf(maxDimension, MAX_DECODE_SIZE_PX)
            val totalFrames = EncodeSchedule.frameCount(durationUs, settings.fps)
            frameCount = totalFrames

            fun cachedImage(layer: FrameLayer): Bitmap {
                imageCache[layer.clipId]?.takeIf { !it.isRecycled }?.let { return it }
                val bitmap = decodeImage(project, layer, decodeSizePx)
                    ?: throw ExportException("Could not decode image for ${layer.name}.")
                imageCache[layer.clipId] = bitmap
                imageCacheBytes += bitmap.allocationByteCount.toLong()
                val iterator = imageCache.entries.iterator()
                while (imageCacheBytes > IMAGE_CACHE_BUDGET_BYTES && imageCache.size > 1 && iterator.hasNext()) {
                    val entry = iterator.next()
                    if (entry.key == layer.clipId) continue
                    iterator.remove()
                    imageCacheBytes -= entry.value.allocationByteCount.toLong()
                    runCatching { entry.value.recycle() }
                }
                return bitmap
            }

            fun renderFrame(index: Int) {
                val ptsUs = EncodeSchedule.presentationTimeUs(index, settings.fps)
                val layers = FramePlanner.layersAt(project, ptsUs)
                val fresh = ArrayList<Bitmap>()
                try {
                    gl.renderToSurface(surface, settings.width, settings.height, project.canvas, layers, ptsUs * 1_000L) { layer ->
                        when (layer.kind) {
                            ClipKind.IMAGE -> cachedImage(layer)
                            ClipKind.VIDEO -> {
                                val bitmap = decodeVideo(project, layer, decodeSizePx, videoReaders)
                                    ?: throw ExportException("Could not decode video frame for ${layer.name}.")
                                fresh += bitmap
                                bitmap
                            }
                            else -> null
                        }
                    }
                } finally {
                    fresh.forEach { it.recycle() }
                }
            }

            // ---- audio encoder: queue the first AAC frame so its real format (with codec config) is known
            val sampleRate = EncodeSchedule.OUTPUT_SAMPLE_RATE
            val totalAudioSamples = if (hadAudio) {
                EncodeSchedule.aacPaddedSamples(EncodeSchedule.pcmSamplesForDuration(durationUs, sampleRate))
            } else 0L
            val audioMix = FloatArray(EncodeSchedule.AAC_FRAME_SAMPLES * channels)
            val audioPcm = ByteBuffer.allocate(EncodeSchedule.AAC_FRAME_SAMPLES * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
            var audioFormat: MediaFormat? = null
            var aEncoder: MediaCodec? = null
            var activeMixer: PcmMixer? = null
            if (hadAudio && totalAudioSamples > 0L) {
                val aacFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, settings.audioBitrateBps)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                }
                val created = try {
                    MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                } catch (_: Exception) {
                    throw ExportException("This device has no AAC audio encoder.")
                }
                audioEncoder = created
                aEncoder = created
                created.configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                created.start()
                val active = PcmMixer(mixClips, sampleRate, channels)
                activeMixer = active
                mixer = active
                val firstFrames = minOf(EncodeSchedule.AAC_FRAME_SAMPLES.toLong(), totalAudioSamples).toInt()
                queueAudioChunk(created, active, audioMix, audioPcm, channels, 0L, firstFrames)
                audioFormat = awaitOutputFormat(created, muxSink, AUDIO_TRACK)
            }

            // ---- video format handshake: render frame 0, read the encoder format, then start the muxer
            if (totalFrames > 0) renderFrame(0)
            val videoTrackFormat = awaitOutputFormat(vEncoder, muxSink, VIDEO_TRACK)
            muxSink.start(videoTrackFormat, audioFormat)
            for (index in 1 until totalFrames) {
                if (!coroutineContext.isActive) throw CancellationException("Export cancelled.")
                renderFrame(index)
                drainEncoder(vEncoder, muxSink, VIDEO_TRACK, endOfStream = false)
                val done = index + 1
                report("Rendering frame $done of $totalFrames", 0.9f * done / totalFrames)
            }
            vEncoder.signalEndOfInputStream()
            drainEncoder(vEncoder, muxSink, VIDEO_TRACK, endOfStream = true)

            // ---- remaining audio
            if (aEncoder != null && activeMixer != null) {
                encodeAudio(aEncoder, activeMixer, muxSink, channels, audioMix, audioPcm, totalAudioSamples) { fraction ->
                    report("Encoding audio", 0.9f + 0.1f * fraction)
                }
            }
            report("Finishing file", 0.99f)
            encoded = true
        } finally {
            runCatching { mixer?.close() }
            runCatching { compositor?.release() }
            audioEncoder?.let { codec ->
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            videoEncoder?.let { codec ->
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            runCatching { inputSurface?.release() }
            runCatching { sink?.stop() }
            videoReaders.values.forEach { runCatching { it.close() } }
            imageCache.values.forEach { runCatching { it.recycle() } }
            pcmTemps.forEach { it.delete() }
            if (!encoded) outputFile.delete()
        }

        val output = try {
            ExportDestination.publish(context, outputFile, ExportDestination.newDisplayName(project.name))
        } catch (e: Exception) {
            outputFile.delete()
            throw ExportException(e.message ?: "Could not save the exported file.")
        }
        report("Done", 1f)
        return ExportResult(output, frameCount, hadAudio)
    }

    private fun decodeImage(project: Project, layer: FrameLayer, maxDimension: Int): Bitmap? {
        val asset = layer.assetId?.let { project.findAsset(it) } ?: return null
        val file = repository.assetFile(project.id, asset.relativePath)?.takeIf { it.exists() } ?: return null
        return FrameExtractor.decodeSampledImage(file, maxDimension)
    }

    private fun decodeVideo(
        project: Project,
        layer: FrameLayer,
        maxDimension: Int,
        readers: MutableMap<String, VideoFrameReader>,
    ): Bitmap? {
        val asset = layer.assetId?.let { project.findAsset(it) } ?: return null
        val file = repository.assetFile(project.id, asset.relativePath)?.takeIf { it.exists() } ?: return null
        val reader = readers.getOrPut(file.absolutePath) { VideoFrameReader() }
        return reader.frame(file, layer.sourceMicros.coerceIn(0L, asset.durationMicros.coerceAtLeast(0L)), maxDimension, exact = true)
    }

    /** Drains output buffers until the encoder reports its real output format (with codec config). */
    private fun awaitOutputFormat(encoder: MediaCodec, sink: MuxSink, track: Int): MediaFormat {
        val info = MediaCodec.BufferInfo()
        repeat(FORMAT_WAIT_LOOPS) {
            val outputIndex = encoder.dequeueOutputBuffer(info, 10_000)
            when {
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> return encoder.outputFormat
                outputIndex >= 0 -> writeOutput(encoder, sink, track, outputIndex, info)
                else -> Unit
            }
        }
        throw ExportException("The encoder did not report its output format.")
    }

    private fun writeOutput(encoder: MediaCodec, sink: MuxSink, track: Int, outputIndex: Int, info: MediaCodec.BufferInfo) {
        val buffer = encoder.getOutputBuffer(outputIndex)
            ?: throw ExportException("The encoder returned no output buffer.")
        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
        if (info.size > 0) sink.write(track, buffer, info)
        encoder.releaseOutputBuffer(outputIndex, false)
    }

    private fun drainEncoder(encoder: MediaCodec, sink: MuxSink, track: Int, endOfStream: Boolean) {
        val info = MediaCodec.BufferInfo()
        var idle = 0
        while (true) {
            val outputIndex = encoder.dequeueOutputBuffer(info, 10_000)
            when {
                outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    idle++
                    if (idle > 500) throw ExportException("The encoder stopped responding.")
                }
                outputIndex >= 0 -> {
                    idle = 0
                    writeOutput(encoder, sink, track, outputIndex, info)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> Unit
            }
        }
    }

    /** Encodes and writes the audio frames after the first AAC frame that was queued during format handshake. */
    private suspend fun encodeAudio(
        encoder: MediaCodec,
        mixer: PcmMixer,
        sink: MuxSink,
        channels: Int,
        mix: FloatArray,
        pcm: ByteBuffer,
        totalSamples: Long,
        onFraction: (Float) -> Unit,
    ) {
        drainEncoder(encoder, sink, AUDIO_TRACK, endOfStream = false)
        var cursor = EncodeSchedule.AAC_FRAME_SAMPLES.toLong()
        while (cursor < totalSamples) {
            if (!coroutineContext.isActive) throw CancellationException("Export cancelled.")
            val frames = minOf(EncodeSchedule.AAC_FRAME_SAMPLES.toLong(), totalSamples - cursor).toInt()
            queueAudioChunk(encoder, mixer, mix, pcm, channels, cursor, frames)
            drainEncoder(encoder, sink, AUDIO_TRACK, endOfStream = false)
            cursor += frames
            onFraction(cursor.toFloat() / totalSamples.coerceAtLeast(1L))
        }
        var idle = 0
        while (true) {
            if (!coroutineContext.isActive) throw CancellationException("Export cancelled.")
            val inputIndex = encoder.dequeueInputBuffer(10_000)
            if (inputIndex >= 0) {
                encoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            idle++
            if (idle > 500) throw ExportException("The audio encoder stopped accepting data.")
        }
        drainEncoder(encoder, sink, AUDIO_TRACK, endOfStream = true)
    }

    private fun queueAudioChunk(
        encoder: MediaCodec,
        mixer: PcmMixer,
        mix: FloatArray,
        pcm: ByteBuffer,
        channels: Int,
        startFrame: Long,
        frames: Int,
    ) {
        mixer.mix(startFrame, mix, frames)
        pcm.clear()
        for (sample in 0 until EncodeSchedule.AAC_FRAME_SAMPLES) {
            for (channel in 0 until channels) {
                val value = if (sample < frames) mix[sample * channels + channel] else 0f
                pcm.putShort((value.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        }
        val bytes = frames * channels * 2
        val ptsUs = startFrame * 1_000_000L / EncodeSchedule.OUTPUT_SAMPLE_RATE
        var idle = 0
        while (true) {
            val inputIndex = encoder.dequeueInputBuffer(10_000)
            if (inputIndex >= 0) {
                val input = encoder.getInputBuffer(inputIndex)
                    ?: throw ExportException("The audio encoder returned no input buffer.")
                input.clear()
                input.put(pcm.array(), 0, bytes)
                encoder.queueInputBuffer(inputIndex, 0, bytes, ptsUs, 0)
                return
            }
            idle++
            if (idle > 500) throw ExportException("The audio encoder stopped accepting data.")
        }
    }

    private companion object {
        const val VIDEO_TRACK = 0
        const val AUDIO_TRACK = 1
        const val FORMAT_WAIT_LOOPS = 300
        const val MAX_DECODE_SIZE_PX = 4096
        const val IMAGE_CACHE_BUDGET_BYTES = 96L * 1024 * 1024
    }
}

/**
 * Wraps MediaMuxer and buffers encoded samples until both track formats are known. Tracks are
 * added in a fixed order: video is track 0 and optional audio is track 1.
 */
private class MuxSink(private val outputFile: File) {
    private class PendingSample(val track: Int, val data: ByteArray, val presentationTimeUs: Long, val flags: Int)

    private var muxer: MediaMuxer? = null
    private val pending = ArrayList<PendingSample>()

    fun start(videoFormat: MediaFormat, audioFormat: MediaFormat?) {
        if (muxer != null) return
        val mux = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = mux
        mux.addTrack(videoFormat)
        if (audioFormat != null) mux.addTrack(audioFormat)
        mux.start()
        for (sample in pending) {
            val info = MediaCodec.BufferInfo().apply {
                set(0, sample.data.size, sample.presentationTimeUs, sample.flags)
            }
            mux.writeSampleData(sample.track, ByteBuffer.wrap(sample.data), info)
        }
        pending.clear()
    }

    fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (info.size <= 0) return
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        val mux = muxer
        if (mux != null) {
            mux.writeSampleData(track, buffer, info)
        } else {
            val data = ByteArray(info.size)
            buffer.get(data)
            pending += PendingSample(track, data, info.presentationTimeUs, info.flags)
        }
    }

    fun stop() {
        val mux = muxer ?: return
        muxer = null
        runCatching { mux.stop() }
        runCatching { mux.release() }
        pending.clear()
    }
}
