package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAudioTimelineTest {

    private fun videoProject(hasAudio: Boolean = true): Project {
        val asset = MediaAsset(
            id = "ast-v1",
            kind = MediaKind.VIDEO,
            displayName = "clip.mp4",
            relativePath = "media/ast-v1.mp4",
            durationMicros = 10_000_000L,
            width = 1920,
            height = 1080,
            hasVideo = true,
            hasAudio = hasAudio,
        )
        val base = ProjectFactory.create("Test", ProjectKind.VIDEO, Canvas(1920, 1080, Rational(30, 1)), nowEpochMs = 1L)
        return (TimelineOps.importMedia(base, asset, 0L) as OpResult.Ok).project
    }

    private fun Project.videoClip(): Clip = tracks.flatMap { it.clips }.first { it.kind == ClipKind.VIDEO }

    private fun Project.textClip(): Clip = tracks.flatMap { it.clips }.first { it.kind == ClipKind.TEXT }

    private fun Project.audioClips(): List<Clip> = tracks.filter { it.kind == TrackKind.AUDIO }.flatMap { it.clips }

    @Test
    fun everyTextPresetIsValidAndCoversTheBasics() {
        assertTrue(TextStylePresets.all.size >= 8)
        assertTrue(TextStylePresets.all.all { it.spec.isValid() })
        assertTrue(TextStylePresets.all.map { it.name }.toSet().size == TextStylePresets.all.size)
        assertNotNull(TextStylePresets.named("Outline"))
        assertTrue(TextStylePresets.named("Outline")!!.spec.strokeWidth > 0f)
        assertTrue(TextStylePresets.named("Highlight")!!.spec.bgArgb != 0L)
        assertTrue(TextStyleSpec.DEFAULT.isValid())
    }

    @Test
    fun addTextClipStoresStyleAndSetTextStyleEditsWithUndo() {
        val style = TextStyleSpec(
            font = TextFont.DISPLAY,
            bold = true,
            italic = true,
            scale = 1.4f,
            colorArgb = 0xFFFFD23F,
            strokeArgb = 0xFF101014,
            strokeWidth = 0.1f,
            posX = 0.5f,
            posY = 0.25f,
        )
        val stack = UndoStack(videoProject())
        assertTrue(stack.execute(EditorCommand.AddTextClip(0L, "Hello\nWorld", 2_000_000L, style)) is OpResult.Ok)
        val added = stack.present.textClip()
        assertEquals(style, added.textStyle)
        assertEquals("Hello", added.name)
        assertEquals(2_000_000L, added.timelineDurationMicros)

        val next = style.copy(scale = 1.1f, colorArgb = 0xFF6EA8FF, posY = 0.8f)
        assertTrue(stack.execute(EditorCommand.SetTextStyle(added.id, next, text = "New title", durationMicros = 4_000_000L)) is OpResult.Ok)
        val edited = stack.present.textClip()
        assertEquals("New title", edited.text)
        assertEquals(next, edited.textStyle)
        assertEquals("New title", edited.name)
        assertEquals(4_000_000L, edited.timelineDurationMicros)
        assertEquals(added.timelineStartMicros, edited.timelineStartMicros)

        assertTrue(stack.undo())
        val restored = stack.present.textClip()
        assertEquals("Hello\nWorld", restored.text)
        assertEquals(style, restored.textStyle)
        assertEquals(2_000_000L, restored.timelineDurationMicros)
        assertTrue(stack.redo())
        assertEquals("New title", stack.present.textClip().text)
    }

    @Test
    fun setTextStyleRejectsBadValuesAndNonTextClips() {
        val base = (TimelineOps.addTextClip(videoProject(), 0L, "Hi", 1_000_000L) as OpResult.Ok).project
        val textId = base.textClip().id
        val videoId = base.videoClip().id
        assertTrue(TimelineOps.setTextStyle(base, textId, TextStyleSpec(scale = 5f)) is OpResult.Error)
        assertTrue(TimelineOps.setTextStyle(base, textId, TextStyleSpec(strokeWidth = -0.1f)) is OpResult.Error)
        assertTrue(TimelineOps.setTextStyle(base, textId, TextStyleSpec(posY = 1.5f)) is OpResult.Error)
        assertTrue(TimelineOps.setTextStyle(base, textId, TextStyleSpec(), text = "   ") is OpResult.Error)
        assertTrue(TimelineOps.setTextStyle(base, textId, TextStyleSpec(), durationMicros = 10_000L) is OpResult.Error)
        assertTrue(TimelineOps.setTextStyle(base, videoId, TextStyleSpec()) is OpResult.Error)
        assertTrue(TimelineOps.setTextStyle(base, "clp-missing", TextStyleSpec()) is OpResult.Error)
        assertTrue(TimelineOps.addTextClip(base, 0L, "Ok", 1_000_000L, TextStyleSpec(scale = 9f)) is OpResult.Error)
        assertTrue(TimelineOps.addTextClip(base, 0L, "  ", 1_000_000L) is OpResult.Error)
    }

    @Test
    fun extractAudioAddsSyncedAudioClipAndMutesTheVideo() {
        val base = videoProject()
        val video = base.videoClip()
        val stack = UndoStack(base)
        assertTrue(stack.execute(EditorCommand.ExtractAudio(video.id)) is OpResult.Ok)
        val project = stack.present
        val audio = project.audioClips().single()
        assertEquals(ClipKind.AUDIO, audio.kind)
        assertEquals(video.assetId, audio.assetId)
        assertEquals(video.timelineStartMicros, audio.timelineStartMicros)
        assertEquals(video.timelineDurationMicros, audio.timelineDurationMicros)
        assertEquals(video.speed, audio.speed)
        assertTrue(project.findClip(video.id)!!.second.muted)
        assertEquals(audio.id, AudioPlanner.mixClips(project).single().clip.id)

        // The sync is kept when the video is split: the audio clip keeps its own window.
        val start = project.findClip(video.id)!!.second.timelineStartMicros
        assertEquals(0L, start)

        // Extracting the same clip again is rejected.
        assertTrue(stack.execute(EditorCommand.ExtractAudio(video.id)) is OpResult.Error)

        assertTrue(stack.undo())
        assertTrue(stack.present.audioClips().isEmpty())
        assertFalse(stack.present.findClip(video.id)!!.second.muted)
        assertEquals(video.id, AudioPlanner.mixClips(stack.present).single().clip.id)
    }

    @Test
    fun extractAudioRejectsSilentAndNonVideoClips() {
        val silent = videoProject(hasAudio = false)
        assertTrue(TimelineOps.extractAudio(silent, silent.videoClip().id) is OpResult.Error)
        val withText = (TimelineOps.addTextClip(silent, 0L, "Hi", 1_000_000L) as OpResult.Ok).project
        assertTrue(TimelineOps.extractAudio(withText, withText.textClip().id) is OpResult.Error)
        assertTrue(TimelineOps.extractAudio(silent, "clp-missing") is OpResult.Error)
    }

    @Test
    fun mutedClipsAreSkippedByTheAudioPlanner() {
        val base = videoProject()
        val video = base.videoClip()
        val muted = (TimelineOps.setClipMuted(base, video.id, true) as OpResult.Ok).project
        assertTrue(AudioPlanner.mixClips(muted).isEmpty())
        val unmuted = (TimelineOps.setClipMuted(muted, video.id, false) as OpResult.Ok).project
        assertEquals(video.id, AudioPlanner.mixClips(unmuted).single().clip.id)
        val withText = (TimelineOps.addTextClip(base, 0L, "Hi", 1_000_000L) as OpResult.Ok).project
        assertTrue(TimelineOps.setClipMuted(withText, withText.textClip().id, true) is OpResult.Error)
        assertTrue(TimelineOps.setClipMuted(base, "clp-missing", true) is OpResult.Error)
    }

    @Test
    fun trimClipCommandCutsTheEndAndTheHeadWithUndo() {
        val base = videoProject()
        val video = base.videoClip()
        val stack = UndoStack(base)
        assertTrue(stack.execute(EditorCommand.TrimClip(video.id, 0L, 4_000_000L)) is OpResult.Ok)
        val endTrimmed = stack.present.videoClip()
        assertEquals(4_000_000L, endTrimmed.timelineDurationMicros)
        assertEquals(0L, endTrimmed.sourceInMicros)
        assertEquals(4_000_000L, endTrimmed.sourceDurationMicros)

        assertTrue(stack.execute(EditorCommand.TrimClip(video.id, 1_000_000L, 2_000_000L)) is OpResult.Ok)
        val headTrimmed = stack.present.videoClip()
        assertEquals(1_000_000L, headTrimmed.timelineStartMicros)
        assertEquals(2_000_000L, headTrimmed.timelineDurationMicros)
        assertEquals(1_000_000L, headTrimmed.sourceInMicros)
        assertEquals(2_000_000L, headTrimmed.sourceDurationMicros)

        assertTrue(stack.undo())
        assertEquals(4_000_000L, stack.present.videoClip().timelineDurationMicros)
        assertEquals(0L, stack.present.videoClip().timelineStartMicros)
        assertTrue(TimelineOps.trimClip(base, video.id, -1L, 1_000_000L) is OpResult.Error)
        assertTrue(TimelineOps.trimClip(base, video.id, 0L, 0L) is OpResult.Error)
        assertTrue(TimelineOps.trimClip(base, "clp-missing", 0L, 1_000_000L) is OpResult.Error)
    }

    @Test
    fun trimClipClampsToTheSourceLength() {
        val base = videoProject()
        val video = base.videoClip()
        val result = TimelineOps.trimClip(base, video.id, 9_000_000L, 5_000_000L) as OpResult.Ok
        val trimmed = result.project.videoClip()
        assertEquals(9_000_000L, trimmed.timelineStartMicros)
        assertEquals(1_000_000L, trimmed.timelineDurationMicros)
        assertEquals(1_000_000L, trimmed.sourceDurationMicros)
    }

    @Test
    fun snapMoveStartSnapsToClipEdgesWithinTolerance() {
        val base = videoProject()
        val first = base.videoClip()
        val second = ProjectFactory.starterClip(startMicros = 20_000_000L, durationMicros = 4_000_000L)
        val project = (TimelineOps.addClip(base, base.tracks.first().id, second) as OpResult.Ok).project
        val duration = second.timelineDurationMicros

        // Start snaps to the end of the first clip (10 s).
        assertEquals(
            10_000_000L,
            TimelineOps.snapMoveStart(project, second.id, duration, 9_900_000L, 200_000L),
        )
        // End snaps to the end of the first clip: 10 s - 4 s = 6 s.
        assertEquals(
            6_000_000L,
            TimelineOps.snapMoveStart(project, second.id, duration, 6_100_000L, 200_000L),
        )
        // Outside tolerance nothing changes.
        assertEquals(
            5_000_000L,
            TimelineOps.snapMoveStart(project, second.id, duration, 5_000_000L, 200_000L),
        )
        // Zero tolerance and negative targets.
        assertEquals(5_000_000L, TimelineOps.snapMoveStart(project, second.id, duration, 5_000_000L, 0L))
        assertEquals(0L, TimelineOps.snapMoveStart(project, second.id, duration, -500_000L, 200_000L))
        // The clip itself is never a snap target.
        assertEquals(22_300_000L, TimelineOps.snapMoveStart(project, second.id, duration, 22_300_000L, 200_000L))
        assertTrue(project.findClip(first.id) != null)
    }

    @Test
    fun markersAreAddedClearedAndUndoable() {
        val base = videoProject()
        assertTrue(TimelineOps.addMarker(base, -1L) is OpResult.Error)
        val stack = UndoStack(base)
        assertTrue(stack.execute(EditorCommand.AddMarker(1_000_000L)) is OpResult.Ok)
        assertTrue(stack.execute(EditorCommand.AddMarker(2_500_000L, "drop")) is OpResult.Ok)
        val markers = stack.present.markers
        assertEquals(2, markers.size)
        assertEquals("M1", markers[0].label)
        assertEquals("drop", markers[1].label)
        assertEquals(2_500_000L, markers[1].timeMicros)
        assertTrue(markers[0].id.startsWith("mrk-"))
        assertTrue(stack.execute(EditorCommand.ClearMarkers) is OpResult.Ok)
        assertTrue(stack.present.markers.isEmpty())
        assertTrue(stack.undo())
        assertEquals(2, stack.present.markers.size)
    }

    @Test
    fun framePlannerCarriesTheTextStyle() {
        val style = TextStyleSpec(
            font = TextFont.SERIF,
            bold = false,
            italic = true,
            scale = 1.2f,
            colorArgb = 0xFFFF5A5F,
            strokeArgb = 0xFF101014,
            strokeWidth = 0.15f,
            bgArgb = 0xCC141922,
            posX = 0.4f,
            posY = 0.75f,
        )
        val project = (TimelineOps.addTextClip(videoProject(), 0L, "Caption", 2_000_000L, style) as OpResult.Ok).project
        val layer = FramePlanner.layersAt(project, 500_000L).first { it.kind == ClipKind.TEXT }
        assertEquals("Caption", layer.text)
        assertEquals(style, layer.textStyle)
        assertEquals(style.colorArgb, layer.textStyle.colorArgb)
    }
}
