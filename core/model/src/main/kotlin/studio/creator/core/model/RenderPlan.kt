package studio.creator.core.model

/** One visible layer of a rendered frame, in bottom-to-top order. */
data class FrameLayer(
    val clipId: String,
    val kind: ClipKind,
    val name: String,
    val assetId: String?,
    val colorArgb: Long,
    val text: String?,
    /** Alpha after keyframe evaluation, clamped to 0..1. */
    val alpha: Float,
    /** Exact source time mapped from the timeline, in microseconds. */
    val sourceMicros: Long,
    /** Colour grade for this layer. Identity for text, colour and audio layers. */
    val look: ResolvedLook = ResolvedLook.IDENTITY,
    /** Style of a text layer. */
    val textStyle: TextStyleSpec = TextStyleSpec.DEFAULT,
)

/** Render graph entry point shared by GPU preview and export encoding. */
object FramePlanner {
    /** Visible layers at [timelineMicros] with keyframed opacity evaluated. */
    fun layersAt(project: Project, timelineMicros: Long): List<FrameLayer> =
        project.visibleClipsAt(timelineMicros).map { clip ->
            FrameLayer(
                clipId = clip.id,
                kind = clip.kind,
                name = clip.name,
                assetId = clip.assetId,
                colorArgb = clip.colorArgb,
                text = clip.text,
                alpha = clip.animatedValue("opacity", timelineMicros, clip.opacity).coerceIn(0f, 1f),
                sourceMicros = TimeMaps.sourceAt(clip, timelineMicros - clip.timelineStartMicros),
                look = clip.resolvedLook,
                textStyle = clip.textStyle,
            )
        }
}

/** Normalized source crop rectangle: (0,0) is the top-left of the source image. */
data class UvRect(val u0: Float, val v0: Float, val u1: Float, val v1: Float)

object FrameGeometry {
    /** Source crop that fills a [destWidth] x [destHeight] canvas with centre-crop. */
    fun centerCropUv(sourceWidth: Int, sourceHeight: Int, destWidth: Int, destHeight: Int): UvRect {
        require(sourceWidth > 0 && sourceHeight > 0) { "source size must be positive" }
        require(destWidth > 0 && destHeight > 0) { "destination size must be positive" }
        val srcAspect = sourceWidth.toFloat() / sourceHeight
        val dstAspect = destWidth.toFloat() / destHeight
        return if (srcAspect > dstAspect) {
            val visible = dstAspect / srcAspect
            val u0 = (1f - visible) / 2f
            UvRect(u0, 0f, 1f - u0, 1f)
        } else {
            val visible = srcAspect / dstAspect
            val v0 = (1f - visible) / 2f
            UvRect(0f, v0, 1f, 1f - v0)
        }
    }
}

/** Audio clips that produce sound at render time. */
data class AudioMixClip(val clip: Clip, val asset: MediaAsset)

object AudioPlanner {
    /**
     * Clips that contribute audio, in a stable order: audio clips plus video clips whose asset
     * has an audio track. Muted tracks and muted clips are skipped. When any track is soloed,
     * only solo tracks play.
     */
    fun mixClips(project: Project): List<AudioMixClip> {
        val anySolo = project.tracks.any { it.solo }
        return project.tracks
            .filter { !it.muted && (!anySolo || it.solo) }
            .flatMap { track ->
                track.clips.asSequence()
                    .filter { it.enabled && !it.muted && it.assetId != null }
                    .mapNotNull { clip -> project.findAsset(clip.assetId!!)?.takeIf { it.hasAudio }?.let { AudioMixClip(clip, it) } }
                    .toList()
            }
    }
}
