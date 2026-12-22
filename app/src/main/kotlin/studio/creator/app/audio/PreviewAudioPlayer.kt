package studio.creator.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import studio.creator.core.model.Clip
import studio.creator.core.model.EncodeSchedule
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

/**
 * Plays the mixed project audio for timeline preview through an AudioTrack stream. Runs on one
 * background thread; the caller cancels the coroutine to stop playback and free the track.
 * Audio is mixed at the same 48 kHz stereo rate as export, so speed, reverse and hold mapping match.
 */
class PreviewAudioPlayer {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "preview-audio").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()

    /**
     * Plays [clips] from output frame [startFrame] for [frameCount] frames at 48 kHz stereo.
     * Suspends until the audio ends or the coroutine is cancelled.
     */
    suspend fun play(clips: List<Pair<Clip, PcmFile>>, startFrame: Long, frameCount: Long) = withContext(dispatcher) {
        if (clips.isEmpty() || frameCount <= 0L) return@withContext
        val sampleRate = EncodeSchedule.OUTPUT_SAMPLE_RATE
        val channels = 2
        val minBufferBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBufferBytes <= 0) return@withContext
        val bufferFrames = maxOf(EncodeSchedule.AAC_FRAME_SAMPLES, minBufferBytes / (channels * 2))
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(bufferFrames * channels * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        var mixer: PcmMixer? = null
        try {
            if (track.state != AudioTrack.STATE_INITIALIZED) return@withContext
            val active = PcmMixer(clips, sampleRate, channels)
            mixer = active
            track.play()
            val mix = FloatArray(bufferFrames * channels)
            val pcm = ByteArray(bufferFrames * channels * 2)
            val endFrame = startFrame + frameCount
            var cursor = startFrame
            while (cursor < endFrame && coroutineContext.isActive) {
                val frames = minOf(bufferFrames.toLong(), endFrame - cursor).toInt()
                active.mix(cursor, mix, frames)
                var offset = 0
                for (sample in 0 until frames) {
                    for (channel in 0 until channels) {
                        val value = (mix[sample * channels + channel].coerceIn(-1f, 1f) * 32767f).toInt()
                        pcm[offset++] = (value and 0xFF).toByte()
                        pcm[offset++] = ((value shr 8) and 0xFF).toByte()
                    }
                }
                val bytes = frames * channels * 2
                var written = 0
                while (written < bytes && coroutineContext.isActive) {
                    val count = track.write(pcm, written, bytes - written, AudioTrack.WRITE_BLOCKING)
                    if (count <= 0) break
                    written += count
                }
                cursor += frames
            }
        } finally {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
            runCatching { mixer?.close() }
        }
    }

    fun shutdown() {
        runCatching { executor.shutdown() }
    }
}
