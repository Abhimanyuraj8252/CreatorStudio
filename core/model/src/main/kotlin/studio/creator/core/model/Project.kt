package studio.creator.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

object Ids {
    fun newId(prefix: String): String = "$prefix-${UUID.randomUUID().toString().take(8)}"
}

enum class ProjectKind { VIDEO, MOTION, PHOTO, AUDIO }

enum class TrackKind { VIDEO, AUDIO, TEXT, OVERLAY }

enum class ClipKind { VIDEO, IMAGE, AUDIO, TEXT, COLOR }

@Serializable
data class Canvas(
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Rational = Rational(30, 1),
    val backgroundArgb: Long = 0xFF101014,
) {
    init {
        require(width > 0 && height > 0) { "canvas size must be positive" }
        require(fps.numerator > 0) { "frame rate must be positive" }
    }

    val aspectRatio: Float get() = width.toFloat() / height.toFloat()
}

@Serializable
data class Clip(
    val id: String,
    val kind: ClipKind,
    val name: String,
    val timelineStartMicros: Long,
    val timelineDurationMicros: Long,
    val sourceInMicros: Long = 0L,
    val sourceDurationMicros: Long = timelineDurationMicros,
    val speed: SpeedSpec = SpeedSpec.Constant(Rational.ONE),
    val linkGroup: String? = null,
    val colorArgb: Long = 0xFF5B8DEF,
    val volumeDb: Float = 0f,
    /** Fade-in length at the start of the clip in timeline microseconds. Zero means no fade. */
    val fadeInMicros: Long = 0L,
    /** Fade-out length at the end of the clip in timeline microseconds. Zero means no fade. */
    val fadeOutMicros: Long = 0L,
    val opacity: Float = 1f,
    /** Colour look for photo and video clips. Applied by the GPU compositor in preview and export. */
    val look: LookPreset = LookPreset.NONE,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val warmth: Float = 0f,
    val text: String? = null,
    /** Font, colour, outline, box and position of a text clip. */
    val textStyle: TextStyleSpec = TextStyleSpec(),
    /** True when the sound of an audio or video clip is switched off. */
    val muted: Boolean = false,
    val keyframes: Map<String, KeyframeTrack> = emptyMap(),
    val enabled: Boolean = true,
    val assetId: String? = null,
) {
    init {
        require(timelineStartMicros >= 0) { "clip start must be >= 0" }
        require(timelineDurationMicros > 0) { "clip duration must be > 0" }
        require(sourceDurationMicros > 0) { "source duration must be > 0" }
        require(sourceInMicros >= 0) { "source in must be >= 0" }
        require(fadeInMicros >= 0L) { "fade in must be >= 0" }
        require(fadeOutMicros >= 0L) { "fade out must be >= 0" }
    }

    val timelineEndMicros: Long get() = timelineStartMicros + timelineDurationMicros

    /** Resolved colour grade for this clip; audio and text clips always resolve to identity. */
    val resolvedLook: ResolvedLook
        get() = if (kind == ClipKind.VIDEO || kind == ClipKind.IMAGE) {
            ColorLooks.resolve(look, brightness, contrast, saturation, warmth)
        } else ResolvedLook.IDENTITY

    fun containsTimelineTime(timeMicros: Long): Boolean =
        timeMicros >= timelineStartMicros && timeMicros < timelineEndMicros

    /** Evaluates an animated property: keyframed value when present, otherwise the static value. */
    fun animatedValue(property: String, timelineTimeMicros: Long, staticDefault: Float): Float {
        val track = keyframes[property] ?: return staticDefault
        val local = timelineTimeMicros - timelineStartMicros
        return track.valueAt(local) ?: staticDefault
    }
}

@Serializable
data class Track(
    val id: String,
    val kind: TrackKind,
    val name: String,
    val locked: Boolean = false,
    val hidden: Boolean = false,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val clips: List<Clip> = emptyList(),
) {
    val sortedClips: List<Clip> get() = clips.sortedWith(compareBy({ it.timelineStartMicros }, { it.id }))
}

@Serializable
data class Marker(val id: String, val timeMicros: Long, val label: String, val colorArgb: Long = 0xFFFFC857)

@Serializable
data class Project(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val id: String,
    val name: String,
    val kind: ProjectKind,
    val createdAtEpochMs: Long,
    val modifiedAtEpochMs: Long,
    val canvas: Canvas,
    val tracks: List<Track> = emptyList(),
    val markers: List<Marker> = emptyList(),
    val assets: List<MediaAsset> = emptyList(),
) {
    val durationMicros: Long
        get() = tracks.flatMap { it.clips }.maxOfOrNull { it.timelineEndMicros } ?: 0L

    fun findAsset(assetId: String): MediaAsset? = assets.firstOrNull { it.id == assetId }

    fun findClip(clipId: String): Pair<Track, Clip>? {
        for (track in tracks) {
            val clip = track.clips.firstOrNull { it.id == clipId } ?: continue
            return track to clip
        }
        return null
    }

    /** Clips that should be rendered at [timeMicros], in bottom-to-top track order. */
    fun visibleClipsAt(timeMicros: Long): List<Clip> =
        tracks.filter { !it.hidden }.flatMap { track -> track.clips.filter { it.enabled && it.containsTimelineTime(timeMicros) } }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object ProjectFactory {
    fun create(
        name: String,
        kind: ProjectKind,
        canvas: Canvas,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Project {
        val trackKind = when (kind) {
            ProjectKind.AUDIO -> TrackKind.AUDIO
            ProjectKind.MOTION -> TrackKind.VIDEO
            else -> TrackKind.VIDEO
        }
        val track = Track(id = Ids.newId("trk"), kind = trackKind, name = if (trackKind == TrackKind.AUDIO) "Audio 1" else "Video 1")
        return Project(
            id = Ids.newId("prj"),
            name = name,
            kind = kind,
            createdAtEpochMs = nowEpochMs,
            modifiedAtEpochMs = nowEpochMs,
            canvas = canvas,
            tracks = listOf(track),
        )
    }

    /** Starter color clip so a new project is immediately playable. */
    fun starterClip(startMicros: Long = 0L, durationMicros: Long = 5_000_000L): Clip {
        val palette = longArrayOf(0xFF3D7BFF, 0xFF19B5A5, 0xFFFF9F43, 0xFFE85D75, 0xFF8B6CF6, 0xFF2EC4B6)
        val color = palette[((startMicros / 1_000_000L).toInt()) % palette.size]
        return Clip(
            id = Ids.newId("clp"),
            kind = ClipKind.COLOR,
            name = "Color clip",
            timelineStartMicros = startMicros,
            timelineDurationMicros = durationMicros,
            sourceInMicros = 0L,
            sourceDurationMicros = durationMicros,
            colorArgb = color,
        )
    }
}
