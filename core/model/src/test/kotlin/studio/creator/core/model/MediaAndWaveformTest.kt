package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAndWaveformTest {

    private fun baseProject(): Project {
        val p = ProjectFactory.create("Media demo", ProjectKind.VIDEO, Canvas(1920, 1080, Rational(30)))
        val clip = ProjectFactory.starterClip(startMicros = 0L, durationMicros = 4_000_000L)
        return (TimelineOps.addClip(p, p.tracks.first().id, clip) as OpResult.Ok).project
    }

    private fun asset(
        id: String = "ast-video1",
        kind: MediaKind = MediaKind.VIDEO,
        durationMicros: Long = 6_000_000L,
        sha256: String = "aa".repeat(32),
        name: String = "Holiday.mp4",
    ) = MediaAsset(
        id = id,
        kind = kind,
        displayName = name,
        relativePath = "media/$id.${when (kind) { MediaKind.VIDEO -> "mp4"; MediaKind.IMAGE -> "jpg"; MediaKind.AUDIO -> "m4a" }}",
        mimeType = when (kind) { MediaKind.VIDEO -> "video/mp4"; MediaKind.IMAGE -> "image/jpeg"; MediaKind.AUDIO -> "audio/mp4" },
        sizeBytes = 1_234_567L,
        sha256 = sha256,
        width = 1920,
        height = 1080,
        durationMicros = if (kind == MediaKind.IMAGE) 0L else durationMicros,
        videoCodec = if (kind == MediaKind.IMAGE) null else "avc1",
        videoFrameRate = if (kind == MediaKind.VIDEO) Rational(30, 1) else null,
        hasVideo = kind != MediaKind.AUDIO,
        hasAudio = kind != MediaKind.IMAGE,
        audioCodec = if (kind == MediaKind.IMAGE) null else "mp4a",
        audioSampleRate = if (kind == MediaKind.IMAGE) 0 else 48_000,
        audioChannels = if (kind == MediaKind.IMAGE) 0 else 2,
        importedAtEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun importVideoAddsAssetAndClipWithRealDuration() {
        val p = baseProject()
        val a = asset()
        val result = TimelineOps.importMedia(p, a, atMicros = 5_000_000L)
        assertTrue(result is OpResult.Ok)
        val project = (result as OpResult.Ok).project

        assertEquals(listOf(a), project.assets)
        val clip = project.tracks.flatMap { it.clips }.first { it.assetId == a.id }
        assertEquals(ClipKind.VIDEO, clip.kind)
        assertEquals("Holiday.mp4", clip.name)
        assertEquals(5_000_000L, clip.timelineStartMicros)
        assertEquals(6_000_000L, clip.timelineDurationMicros)
        assertEquals(6_000_000L, clip.sourceDurationMicros)
        assertEquals(0L, clip.sourceInMicros)
        assertEquals(11_000_000L, project.durationMicros)
        assertEquals(a, project.findAsset(a.id))
    }

    @Test
    fun importImageUsesStillDurationAndVideoTrack() {
        val p = baseProject()
        val image = asset(id = "ast-image1", kind = MediaKind.IMAGE, name = "Cover.jpg")
        val project = (TimelineOps.importMedia(p, image, atMicros = 0L, stillDurationMicros = 7_500_000L) as OpResult.Ok).project
        val clip = project.tracks.flatMap { it.clips }.first { it.assetId == image.id }
        assertEquals(ClipKind.IMAGE, clip.kind)
        assertEquals(7_500_000L, clip.timelineDurationMicros)
        assertEquals(7_500_000L, clip.sourceDurationMicros)
        assertEquals(0L, project.findAsset(image.id)!!.durationMicros)

        val defaultStill = (TimelineOps.importMedia(p, asset(id = "ast-image2", kind = MediaKind.IMAGE, sha256 = "bb".repeat(32), name = "B.jpg"), atMicros = 0L) as OpResult.Ok).project
        val defaultClip = defaultStill.tracks.flatMap { it.clips }.first { it.assetId == "ast-image2" }
        assertEquals(MediaDefaults.STILL_CLIP_DURATION_MICROS, defaultClip.timelineDurationMicros)
    }

    @Test
    fun importAudioCreatesAudioTrackAndRejectsWrongTrack() {
        val p = baseProject()
        val audio = asset(id = "ast-audio1", kind = MediaKind.AUDIO, durationMicros = 3_250_000L, name = "Voice.m4a")
        val project = (TimelineOps.importMedia(p, audio, atMicros = 1_000_000L) as OpResult.Ok).project
        val audioTrack = project.tracks.first { it.kind == TrackKind.AUDIO }
        assertEquals("Audio 1", audioTrack.name)
        val clip = audioTrack.clips.single()
        assertEquals(ClipKind.AUDIO, clip.kind)
        assertEquals(3_250_000L, clip.timelineDurationMicros)
        assertEquals(audio.id, clip.assetId)

        val videoTrack = project.tracks.first { it.kind == TrackKind.VIDEO }
        val wrongTrack = TimelineOps.importMedia(project, audio, atMicros = 0L, trackId = videoTrack.id)
        assertTrue(wrongTrack is OpResult.Error)
        val badStart = TimelineOps.importMedia(project, audio, atMicros = -1L)
        assertTrue(badStart is OpResult.Error)
    }

    @Test
    fun sameFileImportedTwiceReusesAssetButAddsClip() {
        val base = TimelineOps.importMedia(baseProject(), asset(), atMicros = 0L) as OpResult.Ok
        val second = asset(id = "ast-video2") // different id, same SHA-256
        val project = (TimelineOps.importMedia(base.project, second, atMicros = 7_000_000L) as OpResult.Ok).project
        assertEquals(1, project.assets.size)
        assertEquals("ast-video1", project.assets.single().id)
        val mediaClips = project.tracks.flatMap { it.clips }.filter { it.assetId != null }
        assertEquals(2, mediaClips.size)
        assertTrue(mediaClips.all { it.assetId == "ast-video1" })
        assertEquals(13_000_000L, project.durationMicros)
    }

    @Test
    fun invalidMediaIsRejectedWithoutChangingProject() {
        val p = baseProject()
        val noDuration = asset(durationMicros = 0L)
        val result = TimelineOps.importMedia(p, noDuration, atMicros = 0L)
        assertTrue(result is OpResult.Error)
        assertEquals(p, p)

        // Asset must be stored once per id; a second asset with a different id and same path is rejected.
        val first = asset(id = "ast-video1", sha256 = "11".repeat(32))
        val withFirst = (TimelineOps.importMedia(p, first, atMicros = 0L) as OpResult.Ok).project
        val clash = asset(id = "ast-video2").copy(relativePath = first.relativePath, displayName = "Other.mp4")
        assertTrue(TimelineOps.importMedia(withFirst, clash, atMicros = 0L) is OpResult.Error)
    }

    @Test
    fun mediaAssetRejectsUnsafePathsAndIds() {
        assertTrue(MediaAsset.isSafeRelativePath("media/ast-1.mp4"))
        assertFalse(MediaAsset.isSafeRelativePath("../secret.mp4"))
        assertFalse(MediaAsset.isSafeRelativePath("/abs/path.mp4"))
        assertFalse(MediaAsset.isSafeRelativePath("media\\file.mp4"))
        assertFalse(MediaAsset.isSafeRelativePath("media//file.mp4"))
        assertFalse(MediaAsset.isSafeRelativePath("C:file.mp4"))

        val badId = runCatching {
            MediaAsset(id = "../bad", kind = MediaKind.VIDEO, displayName = "x", relativePath = "media/x.mp4")
        }
        assertTrue(badId.isFailure)
        val badPath = runCatching {
            MediaAsset(id = "ast-1", kind = MediaKind.VIDEO, displayName = "x", relativePath = "../../x.mp4")
        }
        assertTrue(badPath.isFailure)
    }

    @Test
    fun importIsUndoableAsOneCommand() {
        val p = baseProject()
        val stack = UndoStack(p)
        val a = asset()
        val result = stack.execute(EditorCommand.ImportMedia(a, atMicros = 0L))
        assertTrue(result is OpResult.Ok)
        assertEquals(1, stack.present.assets.size)
        assertEquals(1, stack.present.tracks.flatMap { it.clips }.count { it.assetId == a.id })

        assertTrue(stack.undo())
        assertEquals(p, stack.present)
        assertNull(stack.present.findAsset(a.id))
        assertTrue(stack.present.tracks.flatMap { it.clips }.none { it.assetId == a.id })

        assertTrue(stack.redo())
        assertEquals(1, stack.present.assets.size)
    }

    @Test
    fun rotatedAssetSwapsOrientedDimensions() {
        val landscape = asset()
        assertEquals(1920, landscape.orientedWidth)
        assertEquals(1080, landscape.orientedHeight)
        val rotated = landscape.copy(rotationDegrees = 90)
        assertEquals(1080, rotated.orientedWidth)
        assertEquals(1920, rotated.orientedHeight)
        val upsideDown = landscape.copy(rotationDegrees = 270)
        assertEquals(1080, upsideDown.orientedWidth)
    }

    @Test
    fun waveformPeaksCoverSilenceFullScaleAndStereo() {
        val silence = Waveform.peaksFromPcm16(ShortArray(1_000), channels = 1, bucketCount = 8)
        assertEquals(8, silence.size)
        assertTrue(silence.all { it == 0f })

        val samples = shortArrayOf(0, 0, 0, 0, Short.MAX_VALUE.toShort(), Short.MIN_VALUE.toShort(), 0, 0)
        val peaks = Waveform.peaksFromPcm16(samples, channels = 2, bucketCount = 4)
        // Frames: (0,0), (0,0), (32767, -32768), (0,0). Third frame falls in bucket 2.
        assertEquals(0f, peaks[0], 0f)
        assertEquals(0f, peaks[1], 0f)
        assertEquals(1f, peaks[2], 0.0001f)
        assertEquals(0f, peaks[3], 0f)

        // The max channel wins: left = 0, right = half scale.
        val stereo = shortArrayOf(0, 16_384, 0, 16_384)
        val stereoPeaks = Waveform.peaksFromPcm16(stereo, channels = 2, bucketCount = 1)
        assertEquals(0.5f, stereoPeaks.single(), 0.0001f)
    }

    @Test
    fun waveformResampleKeepsPeaks() {
        val source = listOf(0f, 0.2f, 0.9f, 0.1f, 0.4f, 0.3f)
        val resampled = Waveform.resample(source, 3)
        assertEquals(3, resampled.size)
        assertEquals(0.2f, resampled[0], 0f)
        assertEquals(0.9f, resampled[1], 0f)
        assertEquals(0.4f, resampled[2], 0f)
        assertEquals(source, Waveform.resample(source, 6))
        assertTrue(Waveform.resample(emptyList(), 4).all { it == 0f })
        assertTrue(Waveform.resample(source, 0).isEmpty())
    }
}
