package studio.creator.core.model

import kotlinx.serialization.Serializable

/** A validated, replayable edit. Commands are the only way the editor changes a project. */
@Serializable
sealed interface EditorCommand {
    val label: String
    fun apply(project: Project): OpResult

    @Serializable
    data class AddClip(val trackId: String, val clip: Clip) : EditorCommand {
        override val label: String get() = "Add clip"
        override fun apply(project: Project): OpResult = TimelineOps.addClip(project, trackId, clip)
    }

    @Serializable
    data class AddTrack(val kind: TrackKind, val name: String = "") : EditorCommand {
        override val label: String get() = "Add track"
        override fun apply(project: Project): OpResult = TimelineOps.addTrack(project, kind, name)
    }

    @Serializable
    data class RemoveClip(val clipId: String) : EditorCommand {
        override val label: String get() = "Delete clip"
        override fun apply(project: Project): OpResult = TimelineOps.removeClip(project, clipId)
    }

    @Serializable
    data class MoveClip(val clipId: String, val newStartMicros: Long) : EditorCommand {
        override val label: String get() = "Move clip"
        override fun apply(project: Project): OpResult = TimelineOps.moveClip(project, clipId, newStartMicros)
    }

    @Serializable
    data class SplitClip(val clipId: String, val atTimelineMicros: Long) : EditorCommand {
        override val label: String get() = "Split clip"
        override fun apply(project: Project): OpResult = TimelineOps.splitClip(project, clipId, atTimelineMicros)
    }

    @Serializable
    data class SetSpeed(val clipId: String, val speed: SpeedSpec, val explicitDurationMicros: Long? = null) : EditorCommand {
        override val label: String get() = "Change speed"
        override fun apply(project: Project): OpResult = TimelineOps.setSpeed(project, clipId, speed, explicitDurationMicros)
    }

    @Serializable
    data class StretchToDuration(val clipId: String, val targetTimelineMicros: Long) : EditorCommand {
        override val label: String get() = "Stretch clip"
        override fun apply(project: Project): OpResult = TimelineOps.stretchToDuration(project, clipId, targetTimelineMicros)
    }

    @Serializable
    data class DuplicateClip(val clipId: String) : EditorCommand {
        override val label: String get() = "Duplicate clip"
        override fun apply(project: Project): OpResult = TimelineOps.duplicateClip(project, clipId)
    }

    @Serializable
    data class RenameProject(val newName: String) : EditorCommand {
        override val label: String get() = "Rename project"
        override fun apply(project: Project): OpResult = TimelineOps.renameProject(project, newName)
    }

    @Serializable
    data class AddTextClip(
        val atMicros: Long,
        val text: String,
        val durationMicros: Long = 3_000_000L,
        val style: TextStyleSpec = TextStyleSpec.DEFAULT,
    ) : EditorCommand {
        override val label: String get() = "Add text"
        override fun apply(project: Project): OpResult = TimelineOps.addTextClip(project, atMicros, text, durationMicros, style)
    }

    @Serializable
    data class SetTextStyle(
        val clipId: String,
        val style: TextStyleSpec,
        val text: String? = null,
        val durationMicros: Long? = null,
    ) : EditorCommand {
        override val label: String get() = "Text style"
        override fun apply(project: Project): OpResult = TimelineOps.setTextStyle(project, clipId, style, text, durationMicros)
    }

    @Serializable
    data class TrimClip(val clipId: String, val timelineStartMicros: Long, val timelineDurationMicros: Long) : EditorCommand {
        override val label: String get() = "Trim clip"
        override fun apply(project: Project): OpResult = TimelineOps.trimClip(project, clipId, timelineStartMicros, timelineDurationMicros)
    }

    @Serializable
    data class SetClipMuted(val clipId: String, val muted: Boolean) : EditorCommand {
        override val label: String get() = if (muted) "Mute clip" else "Unmute clip"
        override fun apply(project: Project): OpResult = TimelineOps.setClipMuted(project, clipId, muted)
    }

    @Serializable
    data class ExtractAudio(val clipId: String) : EditorCommand {
        override val label: String get() = "Extract audio"
        override fun apply(project: Project): OpResult = TimelineOps.extractAudio(project, clipId)
    }

    @Serializable
    data class AddMarker(val timeMicros: Long, val markerLabel: String? = null) : EditorCommand {
        override val label: String get() = "Add marker"
        override fun apply(project: Project): OpResult = TimelineOps.addMarker(project, timeMicros, markerLabel)
    }

    @Serializable
    object ClearMarkers : EditorCommand {
        override val label: String get() = "Clear markers"
        override fun apply(project: Project): OpResult = TimelineOps.clearMarkers(project)
    }

    @Serializable
    data class ImportMedia(
        val asset: MediaAsset,
        val atMicros: Long,
        val stillDurationMicros: Long = MediaDefaults.STILL_CLIP_DURATION_MICROS,
        val trackId: String? = null,
    ) : EditorCommand {
        override val label: String get() = "Import media"
        override fun apply(project: Project): OpResult =
            TimelineOps.importMedia(project, asset, atMicros, stillDurationMicros, trackId)
    }

    @Serializable
    data class SetClipAudio(
        val clipId: String,
        val volumeDb: Float,
        val fadeInMicros: Long = 0L,
        val fadeOutMicros: Long = 0L,
    ) : EditorCommand {
        override val label: String get() = "Clip audio"
        override fun apply(project: Project): OpResult =
            TimelineOps.setClipAudio(project, clipId, volumeDb, fadeInMicros, fadeOutMicros)
    }

    @Serializable
    data class SetClipLook(
        val clipId: String,
        val preset: LookPreset,
        val brightness: Float = 0f,
        val contrast: Float = 1f,
        val saturation: Float = 1f,
        val warmth: Float = 0f,
    ) : EditorCommand {
        override val label: String get() = "Clip look"
        override fun apply(project: Project): OpResult =
            TimelineOps.setClipLook(project, clipId, preset, brightness, contrast, saturation, warmth)
    }

    @Serializable
    data class SetCanvas(val width: Int, val height: Int, val fps: Rational? = null) : EditorCommand {
        override val label: String get() = "Change aspect ratio"
        override fun apply(project: Project): OpResult = TimelineOps.setCanvas(project, width, height, fps)
    }

    @Serializable
    data class SetKeyframe(val clipId: String, val property: String, val keyframe: Keyframe) : EditorCommand {
        override val label: String get() = "Set keyframe"
        override fun apply(project: Project): OpResult = TimelineOps.setKeyframe(project, clipId, property, keyframe)
    }
}

/**
 * Deterministic undo/redo history. Every entry is a full immutable project revision, so undo
 * never depends on replaying side effects.
 */
class UndoStack(initial: Project, private val limit: Int = 100) {
    private data class Entry(val label: String, val project: Project)

    private val undoStack = ArrayDeque<Entry>()
    private val redoStack = ArrayDeque<Entry>()
    var present: Project = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun execute(command: EditorCommand): OpResult {
        val result = command.apply(present)
        return when (result) {
            is OpResult.Error -> result
            is OpResult.Ok -> {
                push(Entry(command.label, present), result.project)
                OpResult.Ok(present)
            }
        }
    }

    /** Replaces the project with a new revision produced by a validated operation. */
    fun commit(label: String, newProject: Project) {
        push(Entry(label, present), newProject)
    }

    private fun push(entry: Entry, newPresent: Project) {
        undoStack.addLast(entry)
        while (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
        present = newPresent
    }

    fun undo(): Boolean {
        val entry = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(Entry(entry.label, present))
        present = entry.project
        return true
    }

    fun redo(): Boolean {
        val entry = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(Entry(entry.label, present))
        present = entry.project
        return true
    }

    fun reset(project: Project) {
        undoStack.clear()
        redoStack.clear()
        present = project
    }
}
