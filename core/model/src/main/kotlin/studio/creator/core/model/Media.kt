package studio.creator.core.model

import kotlinx.serialization.Serializable

/** The kind of media stored in a project asset. */
@Serializable
enum class MediaKind { VIDEO, IMAGE, AUDIO }

/**
 * A media file imported into a project. The file itself lives outside the project JSON, under
 * the project's asset directory, and is referenced by the relative [relativePath].
 */
@Serializable
data class MediaAsset(
    val id: String,
    val kind: MediaKind,
    val displayName: String,
    val relativePath: String,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val width: Int = 0,
    val height: Int = 0,
    /** Source duration in microseconds. Still images report 0 here and use a clip length instead. */
    val durationMicros: Long = 0L,
    val rotationDegrees: Int = 0,
    val videoCodec: String? = null,
    val videoFrameRate: Rational? = null,
    val hasVideo: Boolean = false,
    val hasAudio: Boolean = false,
    val audioCodec: String? = null,
    val audioSampleRate: Int = 0,
    val audioChannels: Int = 0,
    val bitrateBps: Int = 0,
    val importedAtEpochMs: Long = 0L,
) {
    init {
        require(SAFE_ASSET_ID.matches(id)) { "invalid asset id" }
        require(displayName.isNotBlank()) { "asset display name must not be blank" }
        require(isSafeRelativePath(relativePath)) { "invalid asset path" }
        require(sizeBytes >= 0L) { "asset size must be >= 0" }
        require(durationMicros >= 0L) { "asset duration must be >= 0" }
        require(width >= 0 && height >= 0) { "asset dimensions must be >= 0" }
        require(rotationDegrees in 0..359) { "rotation must be in 0..359" }
    }

    /** Width after applying the video rotation metadata. */
    val orientedWidth: Int get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    /** Height after applying the video rotation metadata. */
    val orientedHeight: Int get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height

    companion object {
        val SAFE_ASSET_ID = Regex("^[A-Za-z0-9_-]{1,64}$")

        /** True when [path] is a clean relative path that cannot escape the asset directory. */
        fun isSafeRelativePath(path: String): Boolean {
            if (path.isBlank() || path.startsWith("/") || path.contains('\\')) return false
            if (path.contains(':')) return false
            return path.split('/').none { it.isEmpty() || it == "." || it == ".." }
        }
    }
}

object MediaDefaults {
    /** Default timeline length of a still image clip. */
    const val STILL_CLIP_DURATION_MICROS = 5_000_000L
    /** Shortest usable source duration for video and audio. */
    const val MIN_IMPORT_DURATION_MICROS = 1_000L
}
