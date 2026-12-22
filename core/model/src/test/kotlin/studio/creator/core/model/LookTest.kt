package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {

    private fun projectWith(vararg clips: Clip): Project {
        val track = Track("trk-v", TrackKind.VIDEO, "Video 1", clips = clips.toList())
        return Project(
            id = "prj-look",
            name = "Look test",
            kind = ProjectKind.VIDEO,
            createdAtEpochMs = 0L,
            modifiedAtEpochMs = 0L,
            canvas = Canvas(1080, 1920, Rational(30)),
            tracks = listOf(track),
        )
    }

    private fun videoClip(id: String = "clp-v") =
        Clip(id, ClipKind.VIDEO, "Video", 0L, 2_000_000L, assetId = "ast-v")

    @Test
    fun nonePresetWithDefaultAdjustmentsIsIdentity() {
        assertTrue(ColorLooks.isIdentity(ColorLooks.resolve(LookPreset.NONE, 0f, 1f, 1f, 0f)))
        assertEquals(ResolvedLook.IDENTITY, ColorLooks.resolve(LookPreset.NONE, 0f, 1f, 1f, 0f))
    }

    @Test
    fun monoRemovesColourAndVividRaisesSaturationAndContrast() {
        assertEquals(0f, ColorLooks.resolve(LookPreset.MONO, 0f, 1f, 1.5f, 0f).saturation, 0.0001f)
        val vivid = ColorLooks.resolve(LookPreset.VIVID, 0f, 1f, 1.2f, 0f)
        assertTrue(vivid.saturation > 1.2f)
        assertTrue(vivid.contrast > 1f)
        assertTrue(vivid.saturation <= 3f)
        assertTrue(vivid.contrast <= 2.5f)
    }

    @Test
    fun warmthShiftsRedAndBlueInOppositeDirections() {
        val warm = ColorLooks.resolve(LookPreset.NONE, 0f, 1f, 1f, 0.5f)
        assertTrue(warm.gainRed > 1f && warm.gainBlue < 1f)
        val cool = ColorLooks.resolve(LookPreset.NONE, 0f, 1f, 1f, -0.5f)
        assertTrue(cool.gainRed < 1f && cool.gainBlue > 1f)
        assertEquals(1f, warm.gainGreen, 0f)
    }

    @Test
    fun resolveClampsOutOfRangeStoredValues() {
        val look = ColorLooks.resolve(LookPreset.NONE, 99f, 99f, -5f, -99f)
        assertTrue(look.brightness.isFinite() && look.brightness <= 0.75f)
        assertTrue(look.contrast.isFinite() && look.contrast <= 2.5f)
        assertEquals(0f, look.saturation, 0f)
        assertTrue(look.gainRed.isFinite() && look.gainBlue.isFinite())
    }

    @Test
    fun setClipLookValidatesAndCommitsOneEdit() {
        val stack = UndoStack(projectWith(videoClip()))
        assertTrue(TimelineOps.setClipLook(stack.present, "missing", LookPreset.WARM, 0f, 1f, 1f, 0f) is OpResult.Error)
        assertTrue(TimelineOps.setClipLook(stack.present, "clp-v", LookPreset.WARM, Float.NaN, 1f, 1f, 0f) is OpResult.Error)
        assertTrue(TimelineOps.setClipLook(stack.present, "clp-v", LookPreset.WARM, 0f, 0.1f, 1f, 0f) is OpResult.Error)
        assertTrue(TimelineOps.setClipLook(stack.present, "clp-v", LookPreset.WARM, 0f, 1f, 5f, 0f) is OpResult.Error)
        assertTrue(TimelineOps.setClipLook(stack.present, "clp-v", LookPreset.WARM, 0f, 1f, 1f, 2f) is OpResult.Error)
        assertFalse(stack.canUndo)

        val result = stack.execute(EditorCommand.SetClipLook("clp-v", LookPreset.FILM, 0.1f, 1.2f, 0.8f, 0.2f))
        assertTrue(result is OpResult.Ok)
        val stored = stack.present.findClip("clp-v")!!.second
        assertEquals(LookPreset.FILM, stored.look)
        assertEquals(0.1f, stored.brightness, 0f)
        assertEquals(1.2f, stored.contrast, 0f)
        assertEquals(0.8f, stored.saturation, 0f)
        assertEquals(0.2f, stored.warmth, 0f)
        assertFalse(ColorLooks.isIdentity(stored.resolvedLook))

        assertTrue(stack.undo())
        val restored = stack.present.findClip("clp-v")!!.second
        assertEquals(LookPreset.NONE, restored.look)
        assertEquals(1f, restored.contrast, 0f)
        assertTrue(stack.redo())
        assertEquals(LookPreset.FILM, stack.present.findClip("clp-v")!!.second.look)
    }

    @Test
    fun audioTextAndColorClipsRejectLooks() {
        val audio = Clip("clp-a", ClipKind.AUDIO, "A", 0L, 1_000_000L)
        val text = Clip("clp-t", ClipKind.TEXT, "T", 0L, 1_000_000L, text = "Hi")
        val project = projectWith(audio, text)
        assertTrue(TimelineOps.setClipLook(project, "clp-a", LookPreset.VIVID, 0f, 1f, 1f, 0f) is OpResult.Error)
        assertTrue(TimelineOps.setClipLook(project, "clp-t", LookPreset.VIVID, 0f, 1f, 1f, 0f) is OpResult.Error)
        val colorProject = projectWith(ProjectFactory.starterClip(0L, 2_000_000L))
        val colorId = colorProject.tracks.first().clips.first().id
        assertTrue(TimelineOps.setClipLook(colorProject, colorId, LookPreset.VIVID, 0f, 1f, 1f, 0f) is OpResult.Error)
    }

    @Test
    fun framePlannerCarriesResolvedLookForVisualLayersOnly() {
        val graded = videoClip("clp-graded").copy(look = LookPreset.MONO, saturation = 1f)
        val plain = ProjectFactory.starterClip(0L, 2_000_000L)
        val project = projectWith(graded, plain)
        val layers = FramePlanner.layersAt(project, 500_000L)
        val image = layers.first { it.clipId == "clp-graded" }
        val color = layers.first { it.kind == ClipKind.COLOR }
        assertEquals(0f, image.look.saturation, 0f)
        assertEquals(ResolvedLook.IDENTITY, color.look)
    }
}
