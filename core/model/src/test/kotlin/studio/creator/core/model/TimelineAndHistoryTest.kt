package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineAndHistoryTest {

    private fun baseProject(): Project {
        val p = ProjectFactory.create("Demo", ProjectKind.VIDEO, Canvas(1920, 1080, Rational(30)))
        val clip = Clip(
            id = "clip-a", kind = ClipKind.COLOR, name = "A",
            timelineStartMicros = 0L, timelineDurationMicros = 4_000_000L,
            sourceInMicros = 0L, sourceDurationMicros = 4_000_000L,
        )
        val r = TimelineOps.addClip(p, p.tracks.first().id, clip) as OpResult.Ok
        return r.project
    }

    @Test
    fun splitKeepsSeamlessSourceWindows() {
        val p = baseProject()
        val speed = SpeedSpec.Constant(parsePositive("2.0"))
        val set = (TimelineOps.setSpeed(p, "clip-a", speed) as OpResult.Ok).project
        assertEquals(2_000_000L, set.findClip("clip-a")!!.second.timelineDurationMicros)

        val split = (TimelineOps.splitClip(set, "clip-a", 500_000L) as OpResult.Ok).project
        val track = split.tracks.first()
        assertEquals(2, track.clips.size)
        val left = track.clips.first { it.timelineStartMicros == 0L }
        val right = track.clips.first { it.timelineStartMicros == 500_000L }
        assertEquals(500_000L, left.timelineDurationMicros)
        assertEquals(1_500_000L, right.timelineDurationMicros)
        assertEquals(1_000_000L, right.sourceInMicros)
        // Source keeps moving continuously across the cut.
        val before = TimeMaps.sourceAt(left, left.timelineDurationMicros)
        val after = TimeMaps.sourceAt(right, 0L)
        assertEquals(before, after)
    }

    @Test
    fun splitRejectsPlayheadOutsideClip() {
        val p = baseProject()
        assertTrue(TimelineOps.splitClip(p, "clip-a", 0L) is OpResult.Error)
        assertTrue(TimelineOps.splitClip(p, "clip-a", 4_000_000L) is OpResult.Error)
        assertTrue(TimelineOps.splitClip(p, "missing", 1_000_000L) is OpResult.Error)
    }

    @Test
    fun setSpeedRecalculatesTimelineDurationAndStretchDoesInverse() {
        val p = baseProject()
        val slow = (TimelineOps.setSpeed(p, "clip-a", SpeedSpec.Constant(parsePositive("0.5"))) as OpResult.Ok).project
        assertEquals(8_000_000L, slow.findClip("clip-a")!!.second.timelineDurationMicros)

        val stretched = (TimelineOps.stretchToDuration(slow, "clip-a", 3_000_000L) as OpResult.Ok).project
        val clip = stretched.findClip("clip-a")!!.second
        assertEquals(3_000_000L, clip.timelineDurationMicros)
        assertEquals(Rational(4, 3), (clip.speed as SpeedSpec.Constant).rate)
    }

    @Test
    fun holdKeepsExistingDuration() {
        val p = baseProject()
        val hold = (TimelineOps.setSpeed(p, "clip-a", SpeedSpec.Hold(1_000_000L)) as OpResult.Ok).project
        val clip = hold.findClip("clip-a")!!.second
        assertEquals(4_000_000L, clip.timelineDurationMicros)
        assertEquals(1_000_000L, TimeMaps.sourceAt(clip, 2_000_000L))
    }

    @Test
    fun undoRedoRestoresExactRevisions() {
        val p = baseProject()
        val stack = UndoStack(p)
        val cmd = EditorCommand.MoveClip("clip-a", 2_000_000L)
        assertTrue(stack.execute(cmd) is OpResult.Ok)
        assertEquals(2_000_000L, stack.present.findClip("clip-a")!!.second.timelineStartMicros)
        assertTrue(stack.canUndo)
        assertTrue(stack.undo())
        assertEquals(0L, stack.present.findClip("clip-a")!!.second.timelineStartMicros)
        assertTrue(stack.canRedo)
        assertTrue(stack.redo())
        assertEquals(2_000_000L, stack.present.findClip("clip-a")!!.second.timelineStartMicros)
    }

    @Test
    fun failedCommandLeavesHistoryUntouched() {
        val p = baseProject()
        val stack = UndoStack(p)
        val result = stack.execute(EditorCommand.MoveClip("clip-a", -5L))
        assertTrue(result is OpResult.Error)
        assertFalse(stack.canUndo)
        assertEquals(p, stack.present)
    }

    @Test
    fun duplicateAndRemoveClip() {
        val p = baseProject()
        val dup = (TimelineOps.duplicateClip(p, "clip-a") as OpResult.Ok).project
        val clips = dup.tracks.first().clips
        assertEquals(2, clips.size)
        // The copy is placed right after the original clip.
        assertEquals(8_000_000L, clips.maxOf { it.timelineEndMicros })
        assertNotEquals(clips[0].id, clips[1].id)

        val removed = (TimelineOps.removeClip(dup, "clip-a") as OpResult.Ok).project
        assertNull(removed.findClip("clip-a"))
        assertEquals(1, removed.tracks.first().clips.size)
    }

    @Test
    fun addTextClipCreatesTextTrackAndVisibleAtTime() {
        val p = baseProject()
        val withText = (TimelineOps.addTextClip(p, 1_000_000L, "Hello") as OpResult.Ok).project
        val textTrack = withText.tracks.first { it.kind == TrackKind.TEXT }
        assertEquals(1, textTrack.clips.size)
        val atTime = withText.visibleClipsAt(2_000_000L)
        assertTrue(atTime.any { it.text == "Hello" })
        assertTrue(atTime.any { it.id == "clip-a" })
    }

    @Test
    fun renameValidation() {
        val p = baseProject()
        assertTrue(TimelineOps.renameProject(p, "  ") is OpResult.Error)
        assertTrue(TimelineOps.renameProject(p, "x".repeat(81)) is OpResult.Error)
        assertEquals("New name", ((TimelineOps.renameProject(p, " New name ") as OpResult.Ok).project).name)
    }

    @Test
    fun setClipAudioValidatesAndCommitsOneEdit() {
        val p = baseProject()
        val stack = UndoStack(p)
        assertTrue(stack.execute(EditorCommand.SetClipAudio("clip-a", -6f, 500_000L, 1_000_000L)) is OpResult.Ok)
        val clip = stack.present.findClip("clip-a")!!.second
        assertEquals(-6f, clip.volumeDb, 0f)
        assertEquals(500_000L, clip.fadeInMicros)
        assertEquals(1_000_000L, clip.fadeOutMicros)

        // Fades cannot be longer than the clip; out-of-range or non-finite values are rejected.
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", 0f, 2_000_000L, 2_500_000L) is OpResult.Error)
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", 30f, 0L, 0L) is OpResult.Error)
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", -61f, 0L, 0L) is OpResult.Error)
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", Float.NaN, 0L, 0L) is OpResult.Error)
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", 0f, -1L, 0L) is OpResult.Error)
        // Huge fade values must not wrap around and pass the length check.
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", 0f, Long.MAX_VALUE, Long.MAX_VALUE) is OpResult.Error)
        assertTrue(TimelineOps.setClipAudio(stack.present, "clip-a", 0f, Long.MAX_VALUE, 0L) is OpResult.Error)
        assertTrue(TimelineOps.setClipAudio(stack.present, "missing", 0f, 0L, 0L) is OpResult.Error)

        // One undo step restores both gain and fades.
        assertTrue(stack.undo())
        val restored = stack.present.findClip("clip-a")!!.second
        assertEquals(0f, restored.volumeDb, 0f)
        assertEquals(0L, restored.fadeInMicros)
        assertEquals(0L, restored.fadeOutMicros)
    }

    @Test
    fun splitKeepsOnlyTheOuterFades() {
        val p = baseProject()
        val withAudio = (TimelineOps.setClipAudio(p, "clip-a", -3f, 500_000L, 800_000L) as OpResult.Ok).project
        val split = (TimelineOps.splitClip(withAudio, "clip-a", 2_000_000L) as OpResult.Ok).project
        val clips = split.tracks.first().clips
        val left = clips.first { it.timelineStartMicros == 0L }
        val right = clips.first { it.timelineStartMicros == 2_000_000L }
        assertEquals(500_000L, left.fadeInMicros)
        assertEquals(0L, left.fadeOutMicros)
        assertEquals(0L, right.fadeInMicros)
        assertEquals(800_000L, right.fadeOutMicros)
        assertEquals(-3f, right.volumeDb, 0f)
    }

    @Test
    fun setCanvasChangesAspectRatioKeepsClipsAndUndoes() {
        val p = baseProject()
        val stack = UndoStack(p)
        assertTrue(stack.execute(EditorCommand.SetCanvas(1080, 1920)) is OpResult.Ok)
        val changed = stack.present
        assertEquals(1080, changed.canvas.width)
        assertEquals(1920, changed.canvas.height)
        assertEquals(p.canvas.fps, changed.canvas.fps)
        // Clips keep their timing and content when the canvas shape changes.
        assertEquals(p.tracks, changed.tracks)
        assertEquals(p.assets, changed.assets)
        assertEquals(4_000_000L, changed.durationMicros)

        assertTrue(stack.undo())
        assertEquals(p.canvas, stack.present.canvas)
        assertTrue(stack.redo())
        assertEquals(1080, stack.present.canvas.width)
    }

    @Test
    fun setCanvasRejectsInvalidSizesAndFrameRates() {
        val p = baseProject()
        assertTrue(TimelineOps.setCanvas(p, 1081, 1920) is OpResult.Error)
        assertTrue(TimelineOps.setCanvas(p, 0, 1080) is OpResult.Error)
        assertTrue(TimelineOps.setCanvas(p, 1080, 9000) is OpResult.Error)
        assertTrue(TimelineOps.setCanvas(p, 1080, 1920, Rational(0, 1)) is OpResult.Error)
        assertTrue(TimelineOps.setCanvas(p, 1080, 1920, Rational(300, 1)) is OpResult.Error)
        val ok = TimelineOps.setCanvas(p, 1920, 1080, Rational(60, 1)) as OpResult.Ok
        assertEquals(1920, ok.project.canvas.width)
        assertEquals(Rational(60, 1), ok.project.canvas.fps)
    }

    private fun parsePositive(text: String): Rational = (parseRate(text) as RateParseResult.Positive).rate
}
