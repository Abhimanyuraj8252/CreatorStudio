package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.creator.core.model.ai.AiEditPlan
import studio.creator.core.model.ai.AiToolPrompts
import studio.creator.core.model.ai.AutoEditOps
import studio.creator.core.model.ai.CaptionCue
import studio.creator.core.model.ai.CaptionPlanner
import studio.creator.core.model.ai.CaptionText
import studio.creator.core.model.ai.EditPlanStep

class AiToolsTest {

    private fun project(durationMicros: Long = 10_000_000L): Project {
        val p = ProjectFactory.create("Test", ProjectKind.VIDEO, Canvas(1080, 1920, Rational(30, 1)), nowEpochMs = 1L)
        val videoTrack = p.tracks.first()
        val video = ProjectFactory.starterClip(0L, durationMicros).copy(kind = ClipKind.VIDEO, name = "Video")
        return (TimelineOps.addClip(p, videoTrack.id, video) as OpResult.Ok).project
    }

    @Test
    fun captionPromptLimitsLineLengthAndKeepsText() {
        val prompt = AiToolPrompts.captions("  Hello world. This is a test.  ", maxCharsPerLine = 30)
        assertTrue(prompt.user.contains("at most 30 characters"))
        assertTrue(prompt.user.contains("Hello world. This is a test."))
        assertTrue(prompt.system.contains("one caption per line"))
        assertTrue(AiToolPrompts.captions("x", maxCharsPerLine = 2).user.contains("at most 16 characters"))
        assertTrue(AiToolPrompts.captions("x", maxCharsPerLine = 500).user.contains("at most 80 characters"))
    }

    @Test
    fun autoEditPromptHasBriefAndLength() {
        val prompt = AiToolPrompts.autoEdit("  My travel clips  ", 45)
        assertTrue(prompt.user.contains("Video length: 45 seconds"))
        assertTrue(prompt.user.contains("Brief: My travel clips"))
        assertTrue(prompt.system.contains("start-end | on-screen text"))
        assertTrue(AiToolPrompts.autoEdit("x", 1).user.contains("Video length: 5 seconds"))
        assertTrue(AiToolPrompts.autoEdit("x", 9999).user.contains("Video length: 600 seconds"))
    }

    @Test
    fun captionLineParserCleansNumberingBulletsAndQuotes() {
        val reply = """
            1. First caption
            - Second caption
            * **Third caption**
            "Fourth caption"
            Line 5: Fifth caption
            **
            
            Plain one
        """.trimIndent()
        assertEquals(
            listOf("First caption", "Second caption", "Third caption", "Fourth caption", "Fifth caption", "Plain one"),
            CaptionText.parseLines(reply),
        )
    }

    @Test
    fun captionLineParserCanStripVisualDirections() {
        val reply = "1. Start strong [wide shot]\n2. Keep it short [cut to hands]"
        assertEquals(listOf("Start strong", "Keep it short"), CaptionText.parseLines(reply, stripBrackets = true))
        assertEquals(2, CaptionText.parseLines(reply).size)
    }

    @Test
    fun captionLineParserHandlesEmptyAndHugeReplies() {
        assertTrue(CaptionText.parseLines("   \n\n  ").isEmpty())
        val longLine = "a".repeat(500)
        assertEquals(listOf("a".repeat(200)), CaptionText.parseLines(longLine))
        val many = (1..400).joinToString("\n") { "line $it" }
        assertEquals(300, CaptionPlanner.cues(CaptionText.parseLines(many), 300_000_000L).size)
    }

    @Test
    fun captionPlannerDistributesTimeByLengthAndCoversTotal() {
        val cues = CaptionPlanner.cues(listOf("short", "much longer caption line"), 9_000_000L)
        assertEquals(2, cues.size)
        assertEquals(0L, cues[0].startMicros)
        assertEquals(9_000_000L, cues.last().endMicros)
        assertEquals(cues[0].endMicros, cues[1].startMicros)
        assertTrue(cues[1].durationMicros > cues[0].durationMicros)

        // Single cue covers the whole span.
        val single = CaptionPlanner.cues(listOf("only"), 5_000_000L)
        assertEquals(listOf(CaptionCue("only", 0L, 5_000_000L)), single)

        // No lines or too tiny span give no cues.
        assertTrue(CaptionPlanner.cues(emptyList(), 5_000_000L).isEmpty())
        assertTrue(CaptionPlanner.cues(listOf("a"), 1_000L).isEmpty())
        assertTrue(CaptionPlanner.cues(listOf(" ", ""), 5_000_000L).isEmpty())
    }

    @Test
    fun editPlanParsesTolerantLinesAndClampsToVideoLength() {
        val reply = """
            0-3 | Why most edits feel slow
            4-5 | Second beat
            bad line without range
            6-12 | Runs past the end
            -2-4 | Negative start
            9-9 | Empty range
            8-7 | Reversed
        """.trimIndent()
        val steps = AiEditPlan.parse(reply, 10_000_000L)
        assertEquals(3, steps.size)
        assertEquals(EditPlanStep(0L, 3_000_000L, "Why most edits feel slow"), steps[0])
        assertEquals(EditPlanStep(4_000_000L, 5_000_000L, "Second beat"), steps[1])
        assertEquals(6_000_000L, steps[2].startMicros)
        assertEquals(10_000_000L, steps[2].endMicros)
        assertEquals("Runs past the end", steps[2].text)

        assertTrue(AiEditPlan.parse(reply, 1_000L).isEmpty())
        assertTrue(AiEditPlan.parse("", 10_000_000L).isEmpty())
        assertTrue(AiEditPlan.parse("no ranges here", 10_000_000L).isEmpty())
    }

    @Test
    fun editPlanAcceptsDecimalSecondsAndClampsNegativeStartLine() {
        val steps = AiEditPlan.parse("1.5s - 2.25s | Decimal beat\n-2-4 | Negative", 10_000_000L)
        assertEquals(1, steps.size)
        assertEquals(1_500_000L, steps[0].startMicros)
        assertEquals(2_250_000L, steps[0].endMicros)
        assertEquals("Decimal beat", steps[0].text)
    }

    @Test
    fun editPlanKeepsTextlessRangeAsCutOnlyBeat() {
        val steps = AiEditPlan.parse("0-2 |\n2-4 | Hello", 10_000_000L)
        assertEquals(2, steps.size)
        assertEquals("", steps[0].text)
        assertEquals("Hello", steps[1].text)
    }

    @Test
    fun addCaptionsCreatesTextTrackAndClipsAtTimes() {
        val base = project()
        val cues = listOf(
            CaptionCue("First", 0L, 2_000_000L),
            CaptionCue("Second", 2_000_000L, 3_000_000L),
        )
        val result = AutoEditOps.addCaptions(base, cues) as OpResult.Ok
        val textClips = result.project.tracks.filter { it.kind == TrackKind.TEXT }.flatMap { it.clips }
        assertEquals(2, textClips.size)
        assertEquals(listOf("First", "Second"), textClips.map { it.text })
        assertEquals(2_000_000L, textClips[1].timelineStartMicros)
        assertEquals(3_000_000L, textClips[1].timelineDurationMicros)
        // Original video clip is untouched.
        assertEquals(1, result.project.tracks.flatMap { it.clips }.count { it.kind == ClipKind.VIDEO })

        val none = AutoEditOps.addCaptions(base, listOf(CaptionCue(" ", 0L, 1_000_000L), CaptionCue("too short", 0L, 10L)))
        assertTrue(none is OpResult.Error)
    }

    @Test
    fun applyPlanSplitsVideoAtBoundariesAndAddsText() {
        val base = project(durationMicros = 10_000_000L)
        val steps = listOf(
            EditPlanStep(0L, 3_000_000L, "Hook"),
            EditPlanStep(3_000_000L, 6_000_000L, "Middle"),
            EditPlanStep(6_000_000L, 10_000_000L, "End"),
        )
        val result = AutoEditOps.apply(base, steps, addCuts = true) as OpResult.Ok
        val videoClips = result.project.tracks.filter { it.kind == TrackKind.VIDEO }.flatMap { it.clips }
            .filter { it.kind == ClipKind.VIDEO }
        assertEquals(3, videoClips.size)
        assertEquals(listOf(0L, 3_000_000L, 6_000_000L), videoClips.map { it.timelineStartMicros }.sorted())
        assertEquals(10_000_000L, videoClips.maxOf { it.timelineEndMicros })
        assertEquals(10_000_000L, result.project.durationMicros)

        val textClips = result.project.tracks.filter { it.kind == TrackKind.TEXT }.flatMap { it.clips }
        assertEquals(3, textClips.size)
        assertEquals(listOf("Hook", "Middle", "End"), textClips.map { it.text })
    }

    @Test
    fun applyPlanWithoutCutsKeepsVideoWhole() {
        val base = project()
        val steps = listOf(EditPlanStep(0L, 2_000_000L, "One"), EditPlanStep(2_000_000L, 4_000_000L, "Two"))
        val result = AutoEditOps.apply(base, steps, addCuts = false) as OpResult.Ok
        val videoClips = result.project.tracks.flatMap { it.clips }.filter { it.kind == ClipKind.VIDEO }
        assertEquals(1, videoClips.size)
        assertEquals(2, result.project.tracks.filter { it.kind == TrackKind.TEXT }.flatMap { it.clips }.size)
    }

    @Test
    fun applyPlanHandlesBadStepsAndCutOnlyPlans() {
        val base = project()
        assertTrue(AutoEditOps.apply(base, emptyList(), addCuts = true) is OpResult.Error)
        assertTrue(AutoEditOps.apply(base, listOf(EditPlanStep(0L, 10L, "tiny")), addCuts = true) is OpResult.Error)

        // Textless plan with cuts is allowed: cuts still apply.
        val cutOnly = AutoEditOps.apply(base, listOf(EditPlanStep(2_000_000L, 4_000_000L, "")), addCuts = true)
        assertTrue(cutOnly is OpResult.Ok)
        val videoClips = (cutOnly as OpResult.Ok).project.tracks.flatMap { it.clips }.filter { it.kind == ClipKind.VIDEO }
        assertEquals(3, videoClips.size)

        // Textless plan without cuts does nothing, so it reports an error.
        val noCuts = AutoEditOps.apply(base, listOf(EditPlanStep(2_000_000L, 4_000_000L, "")), addCuts = false)
        assertTrue(noCuts is OpResult.Error)
    }

    @Test
    fun applyPlanDoesNotSplitAtClipEdgesOrOnEmptyProject() {
        val base = project(durationMicros = 5_000_000L)
        val steps = listOf(EditPlanStep(0L, 5_000_000L, "Whole"))
        val result = AutoEditOps.apply(base, steps, addCuts = true) as OpResult.Ok
        val videoClips = result.project.tracks.flatMap { it.clips }.filter { it.kind == ClipKind.VIDEO }
        assertEquals(1, videoClips.size)

        val empty = ProjectFactory.create("Empty", ProjectKind.VIDEO, Canvas(1080, 1920, Rational(30, 1)), nowEpochMs = 1L)
        val added = AutoEditOps.apply(empty, listOf(EditPlanStep(0L, 2_000_000L, "Text")), addCuts = true) as OpResult.Ok
        assertEquals(1, added.project.tracks.filter { it.kind == TrackKind.TEXT }.flatMap { it.clips }.size)
    }
}
