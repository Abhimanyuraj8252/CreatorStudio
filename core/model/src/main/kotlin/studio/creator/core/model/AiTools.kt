package studio.creator.core.model.ai

import java.math.BigDecimal
import java.math.RoundingMode
import studio.creator.core.model.ClipKind
import studio.creator.core.model.OpResult
import studio.creator.core.model.Project
import studio.creator.core.model.TimelineOps
import studio.creator.core.model.TrackKind

/** Prompt builders for the captions and auto-edit tools. Pure string builders. */
object AiToolPrompts {

    const val CAPTIONS_SYSTEM =
        "You write short captions for a video. Split the text into short lines that are easy to read on a phone screen. " +
            "Reply with one caption per line only. Do not use numbering, bullets, quotes, brackets or markdown. " +
            "Keep the same language as the text. Do not change the meaning."

    fun captions(sourceText: String, maxCharsPerLine: Int = 42): AiPrompt {
        val limit = maxCharsPerLine.coerceIn(16, 80)
        val user = buildString {
            append("Split this text into video captions. Keep each line at most ").append(limit).append(" characters.\n\n")
            append(sourceText.trim())
        }
        return AiPrompt(CAPTIONS_SYSTEM, user)
    }

    const val AUTO_EDIT_SYSTEM =
        "You are a video editor. Build a simple edit plan for a short video. " +
            "Reply with one line per beat only, in this exact format: start-end | on-screen text. " +
            "start and end are seconds from the start of the video, for example 0-3 | Why most edits feel slow. " +
            "Use the time range 0 to the given video length. Lines must not overlap. " +
            "Keep on-screen text short, at most 60 characters. Do not use numbering, bullets, quotes or markdown. " +
            "Write in the same language as the brief."

    fun autoEdit(brief: String, durationSeconds: Int): AiPrompt {
        val seconds = durationSeconds.coerceIn(5, 600)
        val user = buildString {
            append("Video length: ").append(seconds).append(" seconds.\n")
            append("Brief: ").append(brief.trim()).append('\n')
            append("Give 4 to 8 beats that cover the video from 0 to ").append(seconds).append(" seconds.")
        }
        return AiPrompt(AUTO_EDIT_SYSTEM, user)
    }
}

/** One timed caption line on the timeline. */
data class CaptionCue(val text: String, val startMicros: Long, val durationMicros: Long) {
    val endMicros: Long get() = startMicros + durationMicros
}

/** One beat of an auto-edit plan. Text may be blank for a cut-only beat. */
data class EditPlanStep(val startMicros: Long, val endMicros: Long, val text: String) {
    val durationMicros: Long get() = endMicros - startMicros
}

/** Turns a model reply into clean caption lines. Unknown or messy lines are cleaned or skipped. */
object CaptionText {

    private val numberPrefix = Regex("^\\d+\\s*[.)]\\s*")
    private val labelPrefix = Regex("^(?:line|shot|caption)\\s*\\d+\\s*[:.)-]\\s*", RegexOption.IGNORE_CASE)
    private val bulletPrefix = Regex("^[\\s>*\\-•]+")

    fun parseLines(reply: String, stripBrackets: Boolean = false, maxLineChars: Int = 200): List<String> {
        val lines = ArrayList<String>()
        for (raw in reply.lines()) {
            var line = raw.trim()
            if (line.isEmpty()) continue
            line = line.replace(bulletPrefix, "").trim()
            line = line.replace(numberPrefix, "").trim()
            line = line.replace(labelPrefix, "").trim()
            if (stripBrackets) line = line.replace(Regex("\\[[^\\]]*]"), " ").replace(Regex("\\s+"), " ").trim()
            line = stripWrappingMarks(line).trim()
            if (line.isEmpty()) continue
            lines += line.take(maxLineChars)
        }
        return lines
    }

    /** Removes markdown bold, quotes and a final period-only noise around a caption line. */
    private fun stripWrappingMarks(text: String): String {
        var value = text.trim()
        value = value.removePrefix("**").removeSuffix("**")
        val quotes = charArrayOf('"', '\'', '“', '”', '‘', '’')
        while (value.length >= 2 && value.first() in quotes && value.last() in quotes) {
            value = value.substring(1, value.length - 1).trim()
        }
        return value
    }
}

/** Gives each caption line a share of the total duration, weighted by its length. */
object CaptionPlanner {

    fun cues(lines: List<String>, totalDurationMicros: Long, maxCues: Int = 300): List<CaptionCue> {
        val clean = lines.map { it.trim() }.filter { it.isNotEmpty() }.take(maxCues.coerceAtLeast(1))
        if (clean.isEmpty() || totalDurationMicros < 2_000L) return emptyList()
        val weights = clean.map { it.length.coerceAtLeast(1).toLong() }
        val totalWeight = weights.sum().coerceAtLeast(1L)
        val cues = ArrayList<CaptionCue>()
        var cumulative = 0L
        var previousEnd = 0L
        for ((index, text) in clean.withIndex()) {
            cumulative += weights[index]
            val end = if (index == clean.lastIndex) totalDurationMicros
            else (totalDurationMicros * cumulative) / totalWeight
            val start = previousEnd
            val duration = end - start
            if (duration >= 1_000L) cues += CaptionCue(text, start, duration)
            previousEnd = end
        }
        return cues
    }
}

object AiEditPlan {

    private val rangeRegex = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:s|sec|secs|seconds)?\\s*[-–—]\\s*(\\d+(?:\\.\\d+)?)")

    /**
     * Parses reply lines in the form "start-end | text" (seconds). Lines without a valid range
     * or text after the range limit are skipped. A blank text is kept as a cut-only step.
     */
    fun parse(reply: String, totalDurationMicros: Long, maxSteps: Int = 100): List<EditPlanStep> {
        if (totalDurationMicros < 2_000L) return emptyList()
        val steps = ArrayList<EditPlanStep>()
        for (raw in reply.lines()) {
            if (steps.size >= maxSteps) break
            // Strip list bullets, but keep a leading minus sign so a negative start is rejected.
            val line = raw.replace(Regex("^(?:[\\s>*•]+|-\\s+)"), "").trim()
            if (line.isEmpty()) continue
            val separator = line.indexOf('|')
            val head: String
            val tail: String
            if (separator >= 0) {
                head = line.substring(0, separator)
                tail = line.substring(separator + 1)
            } else {
                head = line
                tail = ""
            }
            // A line that starts with a minus sign is a negative start, not a range.
            if (head.trimStart().startsWith("-") || head.trimStart().startsWith("–")) continue
            val match = rangeRegex.find(head) ?: continue
            val startSec = match.groupValues[1].toBigDecimalOrNull() ?: continue
            val endSec = match.groupValues[2].toBigDecimalOrNull() ?: continue
            if (startSec.signum() < 0 || endSec <= startSec) continue
            var startMicros = secondsToMicros(startSec)
            var endMicros = secondsToMicros(endSec)
            if (startMicros >= totalDurationMicros) continue
            if (endMicros > totalDurationMicros) endMicros = totalDurationMicros
            if (endMicros - startMicros < 1_000L) continue
            val text = tail.trim()
                .removePrefix("**").removeSuffix("**")
                .trim('"', '\'', '“', '”', ' ')
                .replace(Regex("\\s+"), " ")
                .take(200)
            steps += EditPlanStep(startMicros.coerceAtLeast(0L), endMicros, text)
        }
        return steps.sortedBy { it.startMicros }
    }

    private fun secondsToMicros(seconds: BigDecimal): Long =
        seconds.multiply(BigDecimal.valueOf(1_000_000L)).setScale(0, RoundingMode.HALF_UP).toLong()
}

/**
 * Applies an edit plan to a project: optional cuts at the beat boundaries, then text clips for
 * each beat that has text. Every step uses the validated TimelineOps functions.
 */
object AutoEditOps {

    private const val MIN_PART_MICROS = 1_000L

    fun apply(project: Project, steps: List<EditPlanStep>, addCuts: Boolean): OpResult {
        val cleanSteps = steps.filter { it.durationMicros >= MIN_PART_MICROS && it.startMicros >= 0L }
        if (cleanSteps.isEmpty()) return OpResult.Error("The edit plan has no usable beats.")

        var working = project
        if (addCuts) {
            val boundaries = cleanSteps.flatMap { listOf(it.startMicros, it.endMicros) }
                .filter { it > 0L }
                .distinct()
                .sorted()
            for (time in boundaries) {
                working = splitVideoClipsAt(working, time)
            }
        }

        var captionsAdded = 0
        for (step in cleanSteps) {
            if (step.text.isBlank()) continue
            val result = TimelineOps.addTextClip(working, step.startMicros, step.text, step.durationMicros)
            if (result is OpResult.Error) return result
            working = (result as OpResult.Ok).project
            captionsAdded++
        }
        if (captionsAdded == 0 && !addCuts) return OpResult.Error("The edit plan has no text to add.")
        return OpResult.Ok(working)
    }

    /** Splits every video clip that fully covers [timeMicros] with at least 1 ms on both sides. */
    private fun splitVideoClipsAt(project: Project, timeMicros: Long): Project {
        val targets = project.tracks
            .filter { it.kind == TrackKind.VIDEO && !it.locked }
            .flatMap { track -> track.clips.map { track to it } }
            .filter { (_, clip) ->
                clip.kind == ClipKind.VIDEO &&
                    timeMicros > clip.timelineStartMicros + MIN_PART_MICROS &&
                    timeMicros < clip.timelineEndMicros - MIN_PART_MICROS
            }
        var working = project
        for ((_, clip) in targets) {
            val result = TimelineOps.splitClip(working, clip.id, timeMicros)
            if (result is OpResult.Ok) working = result.project
        }
        return working
    }

    /** Adds timed caption cues as text clips. */
    fun addCaptions(project: Project, cues: List<CaptionCue>): OpResult {
        val clean = cues.filter { it.text.isNotBlank() && it.durationMicros >= MIN_PART_MICROS && it.startMicros >= 0L }
        if (clean.isEmpty()) return OpResult.Error("No captions to add.")
        var working = project
        var added = 0
        for (cue in clean) {
            val result = TimelineOps.addTextClip(working, cue.startMicros, cue.text, cue.durationMicros)
            if (result is OpResult.Error) return result
            working = (result as OpResult.Ok).project
            added++
        }
        return if (added > 0) OpResult.Ok(working) else OpResult.Error("No captions to add.")
    }
}
