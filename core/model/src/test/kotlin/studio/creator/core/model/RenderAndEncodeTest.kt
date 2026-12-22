package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderAndEncodeTest {

    private fun asset(
        id: String = "ast-v1",
        kind: MediaKind = MediaKind.VIDEO,
        hasAudio: Boolean = true,
    ) = MediaAsset(
        id = id,
        kind = kind,
        displayName = "$id.bin",
        relativePath = "media/$id.bin",
        sha256 = "sha-$id",
        width = 1920,
        height = 1080,
        durationMicros = if (kind == MediaKind.IMAGE) 0L else 6_000_000L,
        hasVideo = kind != MediaKind.AUDIO,
        hasAudio = hasAudio,
    )

    private fun projectOf(tracks: List<Track>, assets: List<MediaAsset> = emptyList()) = Project(
        id = "prj-render",
        name = "Render test",
        kind = ProjectKind.VIDEO,
        createdAtEpochMs = 0L,
        modifiedAtEpochMs = 0L,
        canvas = Canvas(1920, 1080, Rational(30)),
        tracks = tracks,
        assets = assets,
    )

    @Test
    fun framePlannerEvaluatesOpacityAndSourceMapping() {
        val color = ProjectFactory.starterClip(0L, 8_000_000L)
        val video = Clip(
            id = "clip-video",
            kind = ClipKind.VIDEO,
            name = "Holiday",
            timelineStartMicros = 2_000_000L,
            timelineDurationMicros = 4_000_000L,
            sourceInMicros = 0L,
            sourceDurationMicros = 6_000_000L,
            speed = SpeedSpec.Constant(Rational(2)),
            assetId = "ast-v1",
            colorArgb = 0xFF3D7BFF,
            keyframes = mapOf("opacity" to KeyframeTrack.of(Keyframe(0L, 0f), Keyframe(1_000_000L, 1f))),
        )
        val videoTrack = Track(id = "trk-v", kind = TrackKind.VIDEO, name = "Video 1", clips = listOf(color, video))
        val project = projectOf(listOf(videoTrack), listOf(asset()))

        // Before the video clip starts only the color layer is visible.
        val before = FramePlanner.layersAt(project, 1_000_000L)
        assertEquals(listOf(color.id), before.map { it.clipId })

        // Half a second into the 2x clip: opacity keyframe is at 0.5 and source time is 1 s.
        val layers = FramePlanner.layersAt(project, 2_500_000L)
        assertEquals(listOf(color.id, "clip-video"), layers.map { it.clipId })
        val videoLayer = layers.last()
        assertEquals(ClipKind.VIDEO, videoLayer.kind)
        assertEquals("ast-v1", videoLayer.assetId)
        assertEquals(0.5f, videoLayer.alpha, 0.0001f)
        assertEquals(1_000_000L, videoLayer.sourceMicros)
        assertEquals(1f, layers.first().alpha, 0f)

        // At the clip start the first opacity keyframe is exactly 0.
        assertEquals(0f, FramePlanner.layersAt(project, 2_000_000L).last().alpha, 0f)
        // Nothing is visible after the last clip ends.
        assertTrue(FramePlanner.layersAt(project, 8_000_000L).isEmpty())

        // A disabled clip is not part of the render graph.
        val disabled = project.copy(tracks = listOf(videoTrack.copy(clips = listOf(color, video.copy(enabled = false)))))
        assertEquals(listOf(color.id), FramePlanner.layersAt(disabled, 2_500_000L).map { it.clipId })
    }

    @Test
    fun centerCropUvCoversWideTallAndEqualSources() {
        // Landscape source into a portrait canvas: crop the left and right edges.
        val portrait = FrameGeometry.centerCropUv(1920, 1080, 1080, 1920)
        assertEquals(0.3418f, portrait.u0, 0.001f)
        assertEquals(0.6582f, portrait.u1, 0.001f)
        assertEquals(0f, portrait.v0, 0f)
        assertEquals(1f, portrait.v1, 0f)

        // Square source into a landscape canvas: crop the top and bottom edges.
        val landscape = FrameGeometry.centerCropUv(1080, 1080, 1920, 1080)
        assertEquals(0f, landscape.u0, 0f)
        assertEquals(1f, landscape.u1, 0f)
        assertEquals(0.21875f, landscape.v0, 0.001f)
        assertEquals(0.78125f, landscape.v1, 0.001f)

        // Same aspect ratio needs no crop.
        val equal = FrameGeometry.centerCropUv(1920, 1080, 1280, 720)
        assertEquals(UvRect(0f, 0f, 1f, 1f), equal)
    }

    @Test
    fun exportFrameScheduleMatchesExactRationalTiming() {
        val fps30 = Rational(30)
        assertEquals(300, EncodeSchedule.frameCount(10_000_000L, fps30))
        assertEquals(1, EncodeSchedule.frameCount(1L, fps30))
        assertEquals(0, EncodeSchedule.frameCount(0L, fps30))
        assertEquals(0L, EncodeSchedule.presentationTimeUs(0, fps30))
        assertEquals(33_333L, EncodeSchedule.presentationTimeUs(1, fps30))
        assertEquals(9_966_666L, EncodeSchedule.presentationTimeUs(299, fps30))

        // 29.97 fps (30000/1001): 1.001 s is exactly 30 frames and frame 30 starts at 1.001 s.
        val fps2997 = Rational(30000, 1001)
        assertEquals(30, EncodeSchedule.frameCount(1_001_000L, fps2997))
        assertEquals(31, EncodeSchedule.frameCount(1_001_001L, fps2997))
        assertEquals(33_366L, EncodeSchedule.presentationTimeUs(1, fps2997))
        assertEquals(1_001_000L, EncodeSchedule.presentationTimeUs(30, fps2997))
        assertEquals(1_501_500L, EncodeSchedule.presentationTimeUs(45, fps2997))
    }

    @Test
    fun audioSampleScheduleRoundsUpAndPadsToAacFrames() {
        assertEquals(1_000_000L, EncodeSchedule.sampleToMicros(48_000, 48_000))
        assertEquals(1_000L, EncodeSchedule.sampleToMicros(1, 1_000))
        assertEquals(48_000L, EncodeSchedule.pcmSamplesForDuration(1_000_000L, 48_000))
        assertEquals(48_001L, EncodeSchedule.pcmSamplesForDuration(1_000_001L, 48_000))
        assertEquals(0L, EncodeSchedule.pcmSamplesForDuration(0L, 48_000))
        assertEquals(1_024L, EncodeSchedule.aacPaddedSamples(1L))
        assertEquals(1_024L, EncodeSchedule.aacPaddedSamples(1_024L))
        assertEquals(2_048L, EncodeSchedule.aacPaddedSamples(1_025L))
        assertEquals(0L, EncodeSchedule.aacPaddedSamples(0L))
    }

    @Test
    fun audioPlannerRespectsMuteSoloDisableAndAssetAudio() {
        val videoAsset = asset("ast-v1", MediaKind.VIDEO, hasAudio = true)
        val silentImage = asset("ast-img", MediaKind.IMAGE, hasAudio = false)
        val audioAsset = asset("ast-a1", MediaKind.AUDIO, hasAudio = true)
        val audioAsset2 = asset("ast-a2", MediaKind.AUDIO, hasAudio = true)
        val videoClip = Clip("clip-v", ClipKind.VIDEO, "V", 0L, 3_000_000L, assetId = "ast-v1")
        val imageClip = Clip("clip-i", ClipKind.IMAGE, "I", 0L, 3_000_000L, assetId = "ast-img")
        val audioClip = Clip("clip-a1", ClipKind.AUDIO, "A1", 0L, 2_000_000L, assetId = "ast-a1")
        val disabledAudio = Clip("clip-a2", ClipKind.AUDIO, "A2", 0L, 2_000_000L, assetId = "ast-a2", enabled = false)
        val mutedAudio = Clip("clip-a3", ClipKind.AUDIO, "A3", 1_000_000L, 2_000_000L, assetId = "ast-a2")

        val videoTrack = Track("trk-v", TrackKind.VIDEO, "Video 1", clips = listOf(videoClip, imageClip))
        val audioTrack = Track("trk-a", TrackKind.AUDIO, "Audio 1", clips = listOf(audioClip, disabledAudio))
        val mutedTrack = Track("trk-m", TrackKind.AUDIO, "Audio 2", muted = true, clips = listOf(mutedAudio))
        val project = projectOf(listOf(videoTrack, audioTrack, mutedTrack), listOf(videoAsset, silentImage, audioAsset, audioAsset2))

        assertEquals(listOf("clip-v", "clip-a1"), AudioPlanner.mixClips(project).map { it.clip.id })

        // A solo track silences every other track, including the video audio.
        val solo = project.copy(tracks = listOf(
            videoTrack,
            audioTrack,
            mutedTrack.copy(muted = false, solo = true),
        ))
        assertEquals(listOf("clip-a3"), AudioPlanner.mixClips(solo).map { it.clip.id })
        assertFalse(AudioPlanner.mixClips(project).any { it.asset.id == silentImage.id })
    }

    @Test
    fun exportSettingsValidationCatchesUnencodablePlans() {
        val valid = ExportSettings(width = 1080, height = 1920, videoBitrateBps = 6_000_000, audioBitrateBps = 128_000)
        assertNull(ExportPlanner.validateForEncoding(valid, 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid, 0L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(width = 1081), 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(height = 1921), 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(width = 9000, height = 9000), 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(videoBitrateBps = 50_000), 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(audioBitrateBps = 8_000), 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(fps = Rational(0, 1)), 5_000_000L))
        assertNotNull(ExportPlanner.validateForEncoding(valid.copy(fps = Rational(300, 1)), 5_000_000L))
        // Audio validation is skipped when audio is not included.
        assertNull(ExportPlanner.validateForEncoding(valid.copy(includeAudio = false, audioBitrateBps = 8_000), 5_000_000L))
    }

    @Test
    fun audioMathConvertsDecibelsAndInterpolatesPcm() {
        assertEquals(1f, AudioMath.dbToGain(0f), 0.0001f)
        assertEquals(0.5f, AudioMath.dbToGain(-6.0206f), 0.001f)
        assertEquals(2f, AudioMath.dbToGain(6.0206f), 0.001f)

        val stereo = shortArrayOf(0, 16_384, 32_767, -32_768) // two frames
        val out = FloatArray(2)
        assertTrue(AudioMath.readFrame(stereo, 2, 0.0, out))
        assertEquals(0f, out[0], 0f)
        assertEquals(0.5f, out[1], 0.0001f)
        assertTrue(AudioMath.readFrame(stereo, 2, 0.5, out))
        assertEquals(0.5f, out[0], 0.0001f)
        assertEquals(-0.25f, out[1], 0.0001f)
        assertTrue(AudioMath.readFrame(stereo, 2, 1.0, out))
        assertEquals(1f, out[0], 0.0001f)
        assertEquals(-1f, out[1], 0f)
        assertFalse(AudioMath.readFrame(stereo, 2, 1.5, out))
        assertFalse(AudioMath.readFrame(stereo, 2, -0.1, out))
        assertFalse(AudioMath.readFrame(ShortArray(0), 2, 0.0, out))
    }

    @Test
    fun fadeEnvelopeRisesFallsAndNeverExceedsUnity() {
        // 4-frame clip at frames 10..13: 2-frame fade in, 2-frame fade out.
        assertEquals(0f, AudioMath.fadeGain(9, 10, 14, 2, 2), 0f)
        assertEquals(0.5f, AudioMath.fadeGain(10, 10, 14, 2, 2), 0.0001f)
        assertEquals(1f, AudioMath.fadeGain(11, 10, 14, 2, 2), 0.0001f)
        assertEquals(1f, AudioMath.fadeGain(12, 10, 14, 2, 2), 0.0001f)
        assertEquals(0.5f, AudioMath.fadeGain(13, 10, 14, 2, 2), 0.0001f)
        assertEquals(0f, AudioMath.fadeGain(14, 10, 14, 2, 2), 0f)
        // No fades keeps full gain; overlapping fades use the lower curve.
        assertEquals(1f, AudioMath.fadeGain(12, 10, 14, 0, 0), 0.0001f)
        assertEquals(0.25f, AudioMath.fadeGain(10, 10, 14, 4, 4), 0.0001f)
        assertEquals(0f, AudioMath.fadeGain(10, 10, 10, 2, 2), 0f)
    }
}
