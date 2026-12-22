package studio.creator.core.model

/** Result of a timeline operation: either a new project or a human-readable error. */
sealed interface OpResult {
    data class Ok(val project: Project) : OpResult
    data class Error(val message: String) : OpResult
}

object TimelineOps {

    private fun Project.mapTrack(trackId: String, transform: (Track) -> Track): Project? {
        if (tracks.none { it.id == trackId }) return null
        return copy(tracks = tracks.map { if (it.id == trackId) transform(it) else it }, modifiedAtEpochMs = System.currentTimeMillis())
    }

    private fun mapClip(project: Project, clipId: String, transform: (Clip) -> Clip): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        return OpResult.Ok(
            project.mapTrack(found.first.id) { track ->
                track.copy(clips = track.clips.map { if (it.id == clipId) transform(it) else it })
            }!!
        )
    }

    fun addClip(project: Project, trackId: String, clip: Clip): OpResult {
        val updated = project.mapTrack(trackId) { it.copy(clips = it.clips + clip) }
            ?: return OpResult.Error("Track not found.")
        return OpResult.Ok(updated)
    }

    fun addTrack(project: Project, kind: TrackKind, name: String): OpResult {
        var index = project.tracks.count { it.kind == kind } + 1
        var candidate = name.ifBlank { defaultTrackName(kind, index) }
        val existing = project.tracks.map { it.name }.toSet()
        while (candidate in existing) {
            index++
            candidate = defaultTrackName(kind, index)
        }
        val track = Track(id = Ids.newId("trk"), kind = kind, name = candidate)
        return OpResult.Ok(project.copy(tracks = project.tracks + track, modifiedAtEpochMs = System.currentTimeMillis()))
    }

    private fun defaultTrackName(kind: TrackKind, index: Int): String = when (kind) {
        TrackKind.VIDEO -> "Video $index"
        TrackKind.AUDIO -> "Audio $index"
        TrackKind.TEXT -> "Text $index"
        TrackKind.OVERLAY -> "Overlay $index"
    }

    fun removeClip(project: Project, clipId: String): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val updated = project.mapTrack(found.first.id) { it.copy(clips = it.clips.filterNot { c -> c.id == clipId }) }!!
        return OpResult.Ok(updated)
    }

    fun moveClip(project: Project, clipId: String, newStartMicros: Long): OpResult {
        if (newStartMicros < 0) return OpResult.Error("Start time cannot be negative.")
        return mapClip(project, clipId) { it.copy(timelineStartMicros = newStartMicros) }
    }

    fun trimClip(project: Project, clipId: String, newStartMicros: Long, newDurationMicros: Long): OpResult {
        if (newStartMicros < 0) return OpResult.Error("Start time cannot be negative.")
        if (newDurationMicros <= 0) return OpResult.Error("Duration must be greater than zero.")
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val clip = found.second
        return when (val speed = clip.speed) {
            is SpeedSpec.Constant, is SpeedSpec.Reverse -> {
                val rate = when (speed) {
                    is SpeedSpec.Constant -> speed.rate
                    is SpeedSpec.Reverse -> speed.rate
                    else -> Rational.ONE
                }
                val usedSource = Rational.scaleMicros(newDurationMicros, rate)
                val remainingSource = clip.sourceInMicros + clip.sourceDurationMicros
                val requestedStart = clip.timelineStartMicros
                val sourceStart = if (newStartMicros != requestedStart) {
                    // Trimming the head: move source in by the timeline shift.
                    val shift = Rational.scaleMicros((newStartMicros - clip.timelineStartMicros), rate)
                    if (speed is SpeedSpec.Reverse) clip.sourceInMicros + clip.sourceDurationMicros - usedSource
                    else clip.sourceInMicros + shift
                } else clip.sourceInMicros
                if (speed is SpeedSpec.Constant && sourceStart < 0) return OpResult.Error("Trim goes before the start of the source.")
                if (speed is SpeedSpec.Constant && sourceStart + usedSource > remainingSource) {
                    // Allow trimming shorter only; extending is a separate explicit action.
                    val maxSource = remainingSource - sourceStart
                    if (maxSource <= 0) return OpResult.Error("No source media left for this trim.")
                    val clamped = TimelineOps.applyTrimToClip(clip, newStartMicros, sourceStart.coerceAtLeast(0), maxSource, rate, speed is SpeedSpec.Reverse)
                    return OpResult.Ok(replaceClip(project, found.first.id, clamped))
                }
                val updated = clip.copy(
                    timelineStartMicros = newStartMicros,
                    timelineDurationMicros = newDurationMicros,
                    sourceInMicros = sourceStart.coerceAtLeast(0),
                    sourceDurationMicros = if (usedSource > 0) usedSource else clip.sourceDurationMicros,
                )
                OpResult.Ok(replaceClip(project, found.first.id, updated))
            }
            else -> mapClip(project, clipId) { it.copy(timelineStartMicros = newStartMicros, timelineDurationMicros = newDurationMicros) }
        }
    }

    private fun applyTrimToClip(clip: Clip, newStart: Long, sourceStart: Long, maxSource: Long, rate: Rational, reverse: Boolean): Clip {
        val timelineDuration = TimelineOps.timelineDurationForSource(maxSource, rate)
        return if (reverse) {
            clip.copy(
                timelineStartMicros = newStart,
                timelineDurationMicros = timelineDuration,
                sourceInMicros = clip.sourceInMicros,
                sourceDurationMicros = maxSource,
            )
        } else {
            clip.copy(
                timelineStartMicros = newStart,
                timelineDurationMicros = timelineDuration,
                sourceInMicros = sourceStart,
                sourceDurationMicros = maxSource,
            )
        }
    }

    fun timelineDurationForSource(sourceMicros: Long, rate: Rational): Long =
        TimeMaps.timelineDurationForConstant(sourceMicros, rate)

    private fun replaceClip(project: Project, trackId: String, clip: Clip): Project =
        project.mapTrack(trackId) { track -> track.copy(clips = track.clips.map { if (it.id == clip.id) clip else it }) }!!

    /**
     * Splits a clip at an exact project timestamp. The cut keeps identical source windows on
     * both sides so that playback before and after the cut is seamless.
     */
    fun splitClip(project: Project, clipId: String, atTimelineMicros: Long): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val clip = found.second
        val offset = atTimelineMicros - clip.timelineStartMicros
        if (offset <= 0) return OpResult.Error("Move the playhead inside the clip to split.")
        if (offset >= clip.timelineDurationMicros) return OpResult.Error("Move the playhead inside the clip to split.")
        if (clip.timelineDurationMicros - offset < 1_000L) return OpResult.Error("The right part would be shorter than 1 ms.")
        if (offset < 1_000L) return OpResult.Error("The left part would be shorter than 1 ms.")

        val left: Clip
        val right: Clip
        when (val speed = clip.speed) {
            is SpeedSpec.Constant -> {
                val deltaSource = TimeMaps.sourceDelta(offset, speed)
                right = clip.copy(
                    id = Ids.newId("clp"),
                    timelineStartMicros = atTimelineMicros,
                    timelineDurationMicros = clip.timelineDurationMicros - offset,
                    sourceInMicros = clip.sourceInMicros + deltaSource,
                    sourceDurationMicros = (clip.sourceDurationMicros - deltaSource).coerceAtLeast(1L),
                )
                left = clip.copy(timelineDurationMicros = offset, sourceDurationMicros = deltaSource.coerceAtLeast(1L))
            }
            is SpeedSpec.Reverse -> {
                val deltaSource = TimeMaps.sourceDelta(offset, speed)
                right = clip.copy(
                    id = Ids.newId("clp"),
                    timelineStartMicros = atTimelineMicros,
                    timelineDurationMicros = clip.timelineDurationMicros - offset,
                    sourceInMicros = clip.sourceInMicros,
                    sourceDurationMicros = (clip.sourceDurationMicros - deltaSource).coerceAtLeast(1L),
                )
                left = clip.copy(
                    timelineDurationMicros = offset,
                    sourceInMicros = clip.sourceInMicros + deltaSource,
                    sourceDurationMicros = deltaSource.coerceAtLeast(1L),
                )
            }
            is SpeedSpec.Hold -> {
                left = clip.copy(timelineDurationMicros = offset)
                right = clip.copy(id = Ids.newId("clp"), timelineStartMicros = atTimelineMicros, timelineDurationMicros = clip.timelineDurationMicros - offset)
            }
            is SpeedSpec.Ramp -> {
                val rateAtCut = TimeMaps.rampRateAt(speed, offset)
                val leftNodes = speed.nodes.filter { it.offsetMicros < offset } + RampNode(offset, rateAtCut)
                val rightNodes = (speed.nodes.filter { it.offsetMicros > offset }.map { RampNode(it.offsetMicros - offset, it.rate) } + RampNode(0L, rateAtCut))
                    .distinctBy { it.offsetMicros }
                    .sortedBy { it.offsetMicros }
                val deltaSource = TimeMaps.sourceDelta(offset, speed)
                left = clip.copy(
                    timelineDurationMicros = offset,
                    speed = SpeedSpec.Ramp(leftNodes, offset),
                    sourceDurationMicros = deltaSource.coerceAtLeast(1L),
                )
                right = clip.copy(
                    id = Ids.newId("clp"),
                    timelineStartMicros = atTimelineMicros,
                    timelineDurationMicros = clip.timelineDurationMicros - offset,
                    speed = SpeedSpec.Ramp(rightNodes, clip.timelineDurationMicros - offset),
                    sourceInMicros = clip.sourceInMicros + deltaSource,
                    sourceDurationMicros = (clip.sourceDurationMicros - deltaSource).coerceAtLeast(1L),
                )
            }
        }
        // Fades belong to the outer ends of the clip: the left part keeps the fade-in, the
        // right part keeps the fade-out, and both are clamped to their own length.
        val leftClip = left.copy(fadeInMicros = left.fadeInMicros.coerceAtMost(left.timelineDurationMicros), fadeOutMicros = 0L)
        val rightClip = right.copy(fadeInMicros = 0L, fadeOutMicros = right.fadeOutMicros.coerceAtMost(right.timelineDurationMicros))
        val updatedTrack = found.first.copy(clips = found.first.clips.filterNot { it.id == clipId } + leftClip + rightClip)
        return OpResult.Ok(
            project.copy(
                tracks = project.tracks.map { if (it.id == found.first.id) updatedTrack else it },
                modifiedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    /**
     * Applies an exact speed to a clip. The source window stays the same; the timeline duration
     * is recalculated (constant/reverse) or kept (hold/ramp).
     */
    fun setSpeed(project: Project, clipId: String, speed: SpeedSpec, explicitDurationMicros: Long? = null): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val clip = found.second
        val duration = when (speed) {
            is SpeedSpec.Constant -> TimeMaps.timelineDurationForConstant(clip.sourceDurationMicros, speed.rate)
            is SpeedSpec.Reverse -> TimeMaps.timelineDurationForConstant(clip.sourceDurationMicros, speed.rate)
            is SpeedSpec.Hold -> (explicitDurationMicros ?: clip.timelineDurationMicros).coerceAtLeast(1_000L)
            is SpeedSpec.Ramp -> (explicitDurationMicros ?: speed.timelineDurationMicros).coerceAtLeast(1_000L)
        }
        if (duration <= 0) return OpResult.Error("Speed produces a clip shorter than one microsecond.")
        if (duration > 24L * 60 * 60 * 1_000_000L) return OpResult.Error("Speed produces a clip longer than 24 hours. Use a higher rate.")
        val normalizedSpeed = if (speed is SpeedSpec.Ramp) speed.copy(timelineDurationMicros = duration) else speed
        return mapClip(project, clipId) { it.copy(speed = normalizedSpeed, timelineDurationMicros = duration) }
    }

    /** Stretch mode: keeps the source window and changes the rate so the clip fills the target duration. */
    fun stretchToDuration(project: Project, clipId: String, targetTimelineMicros: Long): OpResult {
        if (targetTimelineMicros <= 0) return OpResult.Error("Target duration must be greater than zero.")
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val clip = found.second
        val rate = TimeMaps.rateToFit(clip.sourceDurationMicros, targetTimelineMicros)
        val newSpeed = if (clip.speed is SpeedSpec.Reverse) SpeedSpec.Reverse(rate) else SpeedSpec.Constant(rate)
        return mapClip(project, clipId) { it.copy(speed = newSpeed, timelineDurationMicros = targetTimelineMicros) }
    }

    fun duplicateClip(project: Project, clipId: String, startOffsetMicros: Long? = null): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val clip = found.second
        val copy = clip.copy(
            id = Ids.newId("clp"),
            timelineStartMicros = startOffsetMicros ?: clip.timelineEndMicros,
        )
        return addClip(project, found.first.id, copy)
    }

    fun renameProject(project: Project, newName: String): OpResult {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return OpResult.Error("Project name cannot be empty.")
        if (trimmed.length > 80) return OpResult.Error("Project name is too long (max 80 characters).")
        return OpResult.Ok(project.copy(name = trimmed, modifiedAtEpochMs = System.currentTimeMillis()))
    }

    fun addTextClip(
        project: Project,
        atMicros: Long,
        text: String,
        durationMicros: Long = 3_000_000L,
        style: TextStyleSpec = TextStyleSpec.DEFAULT,
    ): OpResult {
        if (!style.isValid()) return OpResult.Error("Text style is out of range.")
        if (text.isBlank()) return OpResult.Error("Text cannot be empty.")
        if (text.length > MAX_TEXT_LENGTH) return OpResult.Error("Text is too long (max $MAX_TEXT_LENGTH characters).")
        if (durationMicros <= 0L) return OpResult.Error("Text duration must be greater than zero.")
        val targetTrack = project.tracks.firstOrNull { it.kind == TrackKind.TEXT }
            ?: return addTrack(project, TrackKind.TEXT, "Text 1").let { result ->
                val withTrack = (result as OpResult.Ok).project
                addTextClip(withTrack, atMicros, text, durationMicros, style)
            }
        val clip = Clip(
            id = Ids.newId("clp"),
            kind = ClipKind.TEXT,
            name = text.lineSequence().first().trim().take(18).ifBlank { "Text" },
            timelineStartMicros = atMicros.coerceAtLeast(0L),
            timelineDurationMicros = durationMicros,
            sourceInMicros = 0L,
            sourceDurationMicros = durationMicros,
            colorArgb = 0xFF8B6CF6,
            text = text,
            textStyle = style,
        )
        return addClip(project, targetTrack.id, clip)
    }

    /**
     * Changes the text, style and (optionally) the length of a text clip in one validated edit.
     * The text clip stays where it is on the timeline.
     */
    fun setTextStyle(
        project: Project,
        clipId: String,
        style: TextStyleSpec,
        text: String? = null,
        durationMicros: Long? = null,
    ): OpResult {
        if (!style.isValid()) {
            return OpResult.Error(
                "Text style is out of range: size ${TextStyleSpec.MIN_SCALE} to ${TextStyleSpec.MAX_SCALE}, " +
                    "outline 0 to ${TextStyleSpec.MAX_STROKE}, position 0 to 1."
            )
        }
        val clip = project.findClip(clipId)?.second ?: return OpResult.Error("Clip not found.")
        if (clip.kind != ClipKind.TEXT) return OpResult.Error("Text styles apply to text clips.")
        val nextText = (text ?: clip.text).orEmpty()
        if (nextText.isBlank()) return OpResult.Error("Text cannot be empty.")
        if (nextText.length > MAX_TEXT_LENGTH) return OpResult.Error("Text is too long (max $MAX_TEXT_LENGTH characters).")
        val nextDuration = durationMicros ?: clip.timelineDurationMicros
        if (nextDuration < 100_000L) return OpResult.Error("Text duration must be at least 0.1 seconds.")
        val updated = clip.copy(
            text = nextText,
            textStyle = style,
            name = nextText.lineSequence().first().trim().take(18).ifBlank { "Text" },
            timelineDurationMicros = nextDuration,
            sourceDurationMicros = maxOf(nextDuration, clip.sourceDurationMicros),
        )
        return mapClip(project, clipId) { updated }
    }

    /** Switches the sound of an audio or video clip on or off without deleting the clip. */
    fun setClipMuted(project: Project, clipId: String, muted: Boolean): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        if (found.second.kind != ClipKind.AUDIO && found.second.kind != ClipKind.VIDEO) {
            return OpResult.Error("Only audio and video clips have sound.")
        }
        return mapClip(project, clipId) { it.copy(muted = muted) }
    }

    /**
     * Moves the sound of a video clip onto its own audio clip that starts and ends with the video,
     * and mutes the video clip so the sound is not played twice. The new audio clip can be edited
     * (volume, fades, speed, split, move, delete) like any other audio clip.
     */
    fun extractAudio(project: Project, clipId: String): OpResult {
        val found = project.findClip(clipId) ?: return OpResult.Error("Clip not found.")
        val clip = found.second
        if (clip.kind != ClipKind.VIDEO) return OpResult.Error("Audio can be extracted from a video clip.")
        val asset = clip.assetId?.let { project.findAsset(it) } ?: return OpResult.Error("The video file is missing.")
        if (!asset.hasAudio) return OpResult.Error("${clip.name} has no audio track.")
        if (clip.muted) return OpResult.Error("${clip.name} audio is already muted or extracted.")
        val alreadyOnAudioTrack = project.tracks
            .filter { it.kind == TrackKind.AUDIO }
            .flatMap { it.clips }
            .any {
                it.assetId == asset.id && it.timelineStartMicros == clip.timelineStartMicros &&
                    it.timelineDurationMicros == clip.timelineDurationMicros
            }
        if (alreadyOnAudioTrack) return OpResult.Error("The audio of this clip is already on an audio track.")
        var working = project
        val audioTrack = working.tracks.firstOrNull { it.kind == TrackKind.AUDIO } ?: run {
            val added = addTrack(working, TrackKind.AUDIO, "") as OpResult.Ok
            working = added.project
            working.tracks.last { it.kind == TrackKind.AUDIO }
        }
        val audioClip = Clip(
            id = Ids.newId("clp"),
            kind = ClipKind.AUDIO,
            name = (clip.name + " · audio").take(80),
            timelineStartMicros = clip.timelineStartMicros,
            timelineDurationMicros = clip.timelineDurationMicros,
            sourceInMicros = clip.sourceInMicros,
            sourceDurationMicros = clip.sourceDurationMicros,
            speed = clip.speed,
            colorArgb = 0xFF19B5A5,
            volumeDb = clip.volumeDb,
            fadeInMicros = clip.fadeInMicros,
            fadeOutMicros = clip.fadeOutMicros,
            assetId = asset.id,
        )
        val withAudio = when (val added = addClip(working, audioTrack.id, audioClip)) {
            is OpResult.Error -> return added
            is OpResult.Ok -> added.project
        }
        return setClipMuted(withAudio, clipId, true)
    }

    /** Adds a yellow marker on the ruler at [timeMicros]. Markers are saved with the project. */
    fun addMarker(project: Project, timeMicros: Long, label: String? = null): OpResult {
        if (timeMicros < 0L) return OpResult.Error("Marker time cannot be negative.")
        if (project.markers.size >= MAX_MARKERS) return OpResult.Error("A project can have at most $MAX_MARKERS markers.")
        val text = label?.trim()?.take(40)?.takeIf { it.isNotEmpty() } ?: "M${project.markers.size + 1}"
        val marker = Marker(id = Ids.newId("mrk"), timeMicros = timeMicros, label = text)
        return OpResult.Ok(project.copy(markers = project.markers + marker, modifiedAtEpochMs = System.currentTimeMillis()))
    }

    fun clearMarkers(project: Project): OpResult =
        OpResult.Ok(project.copy(markers = emptyList(), modifiedAtEpochMs = System.currentTimeMillis()))

    /**
     * Snaps a clip move to the timeline start, the playhead is not part of the project, or the
     * start/end of any other clip when an edge is within [toleranceMicros]. Returns the new start.
     */
    fun snapMoveStart(
        project: Project,
        clipId: String,
        durationMicros: Long,
        desiredStartMicros: Long,
        toleranceMicros: Long,
    ): Long {
        val clamped = desiredStartMicros.coerceAtLeast(0L)
        if (toleranceMicros <= 0L || durationMicros <= 0L) return clamped
        var best = clamped
        var bestDelta = toleranceMicros + 1
        val edges = ArrayList<Long>(2 + project.tracks.sumOf { it.clips.size } * 2)
        edges += 0L
        for (track in project.tracks) {
            for (clip in track.clips) {
                if (clip.id == clipId) continue
                edges += clip.timelineStartMicros
                edges += clip.timelineEndMicros
            }
        }
        val desiredEnd = clamped + durationMicros
        for (edge in edges) {
            val startDelta = kotlin.math.abs(edge - clamped)
            if (startDelta <= toleranceMicros && startDelta < bestDelta) {
                bestDelta = startDelta
                best = edge
            }
            val endDelta = kotlin.math.abs(edge - desiredEnd)
            if (endDelta <= toleranceMicros && endDelta < bestDelta) {
                bestDelta = endDelta
                best = edge - durationMicros
            }
        }
        return best.coerceAtLeast(0L)
    }

    const val MAX_TEXT_LENGTH = 500
    const val MAX_MARKERS = 200

    /**
     * Adds imported media as a clip on a matching track, creating the track when needed.
     * The asset is stored in the project once; importing the same file again (same SHA-256)
     * reuses the existing asset and only adds a new clip.
     */
    fun importMedia(
        project: Project,
        asset: MediaAsset,
        atMicros: Long,
        stillDurationMicros: Long = MediaDefaults.STILL_CLIP_DURATION_MICROS,
        trackId: String? = null,
    ): OpResult {
        if (atMicros < 0) return OpResult.Error("Import position cannot be negative.")
        if (stillDurationMicros <= 0) return OpResult.Error("Still image duration must be greater than zero.")

        val existingBySha = asset.sha256.takeIf { it.isNotEmpty() }?.let { sha -> project.assets.firstOrNull { it.sha256 == sha } }
        val resolved = existingBySha ?: asset
        var working = project
        if (working.assets.none { it.id == resolved.id }) {
            if (working.assets.any { it.relativePath == resolved.relativePath }) {
                return OpResult.Error("This project already has a media file at that path.")
            }
            working = working.copy(assets = working.assets + resolved, modifiedAtEpochMs = System.currentTimeMillis())
        }

        val sourceDuration = if (resolved.kind == MediaKind.IMAGE) stillDurationMicros else resolved.durationMicros
        if (sourceDuration < MediaDefaults.MIN_IMPORT_DURATION_MICROS) {
            return OpResult.Error("This media has no usable duration.")
        }
        if (sourceDuration > 24L * 60 * 60 * 1_000_000L) {
            return OpResult.Error("This media is longer than 24 hours.")
        }

        val clipKind = when (resolved.kind) {
            MediaKind.VIDEO -> ClipKind.VIDEO
            MediaKind.IMAGE -> ClipKind.IMAGE
            MediaKind.AUDIO -> ClipKind.AUDIO
        }
        val trackKind = if (resolved.kind == MediaKind.AUDIO) TrackKind.AUDIO else TrackKind.VIDEO
        val targetTrack: Track
        if (trackId != null) {
            val candidate = working.tracks.firstOrNull { it.id == trackId }
                ?: return OpResult.Error("Track not found.")
            val accepts = if (trackKind == TrackKind.AUDIO) {
                candidate.kind == TrackKind.AUDIO
            } else {
                candidate.kind == TrackKind.VIDEO || candidate.kind == TrackKind.OVERLAY
            }
            if (!accepts) {
                return OpResult.Error(
                    if (trackKind == TrackKind.AUDIO) "Audio clips need an audio track."
                    else "Video and image clips need a video or overlay track."
                )
            }
            targetTrack = candidate
        } else {
            val existing = working.tracks.firstOrNull { it.kind == trackKind }
            if (existing != null) {
                targetTrack = existing
            } else {
                val added = addTrack(working, trackKind, "") as? OpResult.Ok
                    ?: return OpResult.Error("Could not create a track for the imported media.")
                working = added.project
                targetTrack = working.tracks.last { it.kind == trackKind }
            }
        }

        val color = when (resolved.kind) {
            MediaKind.VIDEO -> 0xFF3D7BFF
            MediaKind.IMAGE -> 0xFF19B5A5
            MediaKind.AUDIO -> 0xFF8B6CF6
        }
        val clip = Clip(
            id = Ids.newId("clp"),
            kind = clipKind,
            name = resolved.displayName.take(80),
            timelineStartMicros = atMicros,
            timelineDurationMicros = sourceDuration,
            sourceInMicros = 0L,
            sourceDurationMicros = sourceDuration,
            colorArgb = color,
            assetId = resolved.id,
        )
        return addClip(working, targetTrack.id, clip)
    }

    /** Sets clip gain and fades in one validated edit. Fades are timeline microseconds. */
    fun setClipAudio(project: Project, clipId: String, volumeDb: Float, fadeInMicros: Long, fadeOutMicros: Long): OpResult {
        if (!volumeDb.isFinite() || volumeDb < AudioMath.MIN_VOLUME_DB || volumeDb > AudioMath.MAX_VOLUME_DB) {
            return OpResult.Error("Volume must be between ${AudioMath.MIN_VOLUME_DB.toInt()} dB and +${AudioMath.MAX_VOLUME_DB.toInt()} dB.")
        }
        if (fadeInMicros < 0L || fadeOutMicros < 0L) return OpResult.Error("Fade times cannot be negative.")
        val clip = project.findClip(clipId)?.second ?: return OpResult.Error("Clip not found.")
        // Written without adding the two fades, so huge values cannot overflow Long.
        if (fadeOutMicros > clip.timelineDurationMicros || fadeInMicros > clip.timelineDurationMicros - fadeOutMicros) {
            return OpResult.Error("Fade in plus fade out cannot be longer than the clip.")
        }
        return mapClip(project, clipId) {
            it.copy(volumeDb = volumeDb, fadeInMicros = fadeInMicros, fadeOutMicros = fadeOutMicros)
        }
    }

    /** Sets the colour look of a photo or video clip in one validated edit. */
    fun setClipLook(
        project: Project,
        clipId: String,
        preset: LookPreset,
        brightness: Float,
        contrast: Float,
        saturation: Float,
        warmth: Float,
    ): OpResult {
        val clip = project.findClip(clipId)?.second ?: return OpResult.Error("Clip not found.")
        if (clip.kind != ClipKind.VIDEO && clip.kind != ClipKind.IMAGE) {
            return OpResult.Error("Looks apply to photo and video clips.")
        }
        if (!ColorLooks.isValid(brightness, contrast, saturation, warmth)) {
            return OpResult.Error(
                "Look values are out of range: brightness ${ColorLooks.MIN_BRIGHTNESS} to ${ColorLooks.MAX_BRIGHTNESS}, " +
                    "contrast ${ColorLooks.MIN_CONTRAST} to ${ColorLooks.MAX_CONTRAST}, " +
                    "saturation ${ColorLooks.MIN_SATURATION} to ${ColorLooks.MAX_SATURATION}, " +
                    "warmth ${ColorLooks.MIN_WARMTH} to ${ColorLooks.MAX_WARMTH}."
            )
        }
        return mapClip(project, clipId) {
            it.copy(look = preset, brightness = brightness, contrast = contrast, saturation = saturation, warmth = warmth)
        }
    }

    /**
     * Changes the project canvas size (aspect ratio) without moving, cutting or deleting clips.
     * Width and height must be even and inside the encoder range; [fps] is kept when null.
     */
    fun setCanvas(project: Project, width: Int, height: Int, fps: Rational? = null): OpResult {
        if (width !in MIN_CANVAS_SIDE..MAX_CANVAS_SIDE || height !in MIN_CANVAS_SIDE..MAX_CANVAS_SIDE) {
            return OpResult.Error("Canvas size must be between $MIN_CANVAS_SIDE and $MAX_CANVAS_SIDE pixels.")
        }
        if (width % 2 != 0 || height % 2 != 0) {
            return OpResult.Error("Canvas width and height must be even numbers.")
        }
        val nextFps = fps ?: project.canvas.fps
        if (nextFps.numerator <= 0 || nextFps.denominator <= 0) {
            return OpResult.Error("Frame rate must be positive.")
        }
        val rate = nextFps.toDouble()
        if (rate < 1.0 || rate > 240.0) {
            return OpResult.Error("Frame rate must be between 1 and 240 fps.")
        }
        return OpResult.Ok(
            project.copy(
                canvas = project.canvas.copy(width = width, height = height, fps = nextFps),
                modifiedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    const val MIN_CANVAS_SIDE = 16
    const val MAX_CANVAS_SIDE = 8192

    fun setKeyframe(project: Project, clipId: String, property: String, keyframe: Keyframe): OpResult =
        mapClip(project, clipId) { clip ->
            val track = (clip.keyframes[property] ?: KeyframeTrack()).withKeyframe(keyframe)
            clip.copy(keyframes = clip.keyframes + (property to track))
        }
}
