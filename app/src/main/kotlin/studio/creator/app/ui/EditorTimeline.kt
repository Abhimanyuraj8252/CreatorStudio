package studio.creator.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.app.ui.theme.StudioPalette
import studio.creator.core.model.Clip
import studio.creator.core.model.ClipKind
import studio.creator.core.model.Micros
import studio.creator.core.model.SpeedSpec
import studio.creator.core.model.Track
import studio.creator.core.model.TrackKind
import studio.creator.core.model.formatClock
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Zoom limits in dp per second. 0.1 fits a long video in a few screens; 300 shows single seconds. */
private const val MIN_PPS = 0.1f
private const val MAX_PPS = 300f
private const val RULER_HEIGHT_DP = 26f
private const val TRACK_HEIGHT_DP = 46f
private const val TRACK_HEADER_WIDTH_DP = 72f
private const val TIMELINE_MAX_HEIGHT_DP = 208f
private const val MIN_CLIP_MICROS = 100_000L
private const val MIN_VISUAL_CLIP_DP = 8f
private const val HANDLE_SLOP_DP = 20f
private const val SNAP_DISTANCE_DP = 10f

private enum class DragMode { MOVE, TRIM_LEFT, TRIM_RIGHT }

private data class DragPreview(val clipId: String, val mode: DragMode, val deltaMicros: Long)

private fun timeAtX(xPx: Float, ppsPx: Float, scrollPx: Float): Long =
    (((xPx + scrollPx) / ppsPx) * 1_000_000f).toLong().coerceAtLeast(0L)

private fun clipLeftPx(clip: Clip, ppsPx: Float, scrollPx: Float): Float =
    clip.timelineStartMicros / 1_000_000f * ppsPx - scrollPx

private fun clipWidthPx(clip: Clip, ppsPx: Float, minWidthPx: Float): Float =
    (clip.timelineDurationMicros / 1_000_000f * ppsPx).coerceAtLeast(minWidthPx)

private fun clipAtX(track: Track, xPx: Float, ppsPx: Float, scrollPx: Float, minWidthPx: Float): Clip? =
    track.clips.lastOrNull { clip ->
        val left = clipLeftPx(clip, ppsPx, scrollPx)
        val right = left + clipWidthPx(clip, ppsPx, minWidthPx)
        xPx >= left - 2f && xPx <= right + 2f
    }

private fun rulerLabel(seconds: Double, step: Double): String {
    if (step < 1.0) {
        val tenths = (seconds * 10.0).roundToInt().toLong()
        return "${tenths / 10}.${abs(tenths % 10)}s"
    }
    val total = seconds.roundToInt().toLong()
    return if (total >= 60) "${total / 60}:${(total % 60).toString().padStart(2, '0')}" else "${total}s"
}

/**
 * Timeline with free zoom for any length.
 *
 * The timeline is not laid out at its full width. Only the visible part is drawn in a viewport
 * sized canvas, and the scroll position is one number in pixels. That is why a 35 minute video
 * can be zoomed to any scale (minutes or single seconds) without hitting the Compose size limit
 * that closed the app in 0.13.0.
 *
 * Gestures:
 *  - drag on the ruler: move the playhead
 *  - drag a clip: move it in time (snaps to edges and to 0)
 *  - drag the white handles of the selected clip: trim its left or right edge
 *  - drag an empty lane: pan the timeline; tap an empty lane: move the playhead
 *  - pinch with two fingers, the zoom slider, the -/+ buttons or Fit: change the scale
 */
@Composable
fun TimelineArea(
    state: EditorUiState,
    viewModel: StudioViewModel,
    onPickVisual: () -> Unit,
    onPickAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var pps by rememberSaveable { mutableFloatStateOf(60f) }
    var scrollPx by rememberSaveable { mutableFloatStateOf(0f) }
    var viewportW by remember { mutableFloatStateOf(0f) }
    var dragPreview by remember { mutableStateOf<DragPreview?>(null) }
    val latestState = rememberUpdatedState(state)
    val latestViewModel = rememberUpdatedState(viewModel)
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme

    val project = state.project
    val contentSeconds = max(project.durationMicros / 1_000_000f, 8f) + 2f
    val laneHeight = (RULER_HEIGHT_DP + TRACK_HEIGHT_DP * project.tracks.size.coerceAtLeast(1)).dp

    fun maxScrollFor(ppsPx: Float, vw: Float = viewportW): Float =
        (contentSeconds * ppsPx - vw).coerceAtLeast(0f)

    fun setZoom(target: Float) {
        val newPps = target.coerceIn(MIN_PPS, MAX_PPS)
        if (newPps == pps) return
        val oldPpsPx = pps * density
        val newPpsPx = newPps * density
        val vw = viewportW
        val playheadPx = state.playheadMicros / 1_000_000f * oldPpsPx
        val anchorX = if (vw > 0f && playheadPx >= scrollPx && playheadPx <= scrollPx + vw) playheadPx else scrollPx + vw / 2f
        val anchorSeconds = (anchorX + scrollPx) / oldPpsPx
        pps = newPps
        scrollPx = (anchorSeconds * newPpsPx - anchorX).coerceIn(0f, maxScrollFor(newPpsPx))
    }

    fun fitToView() {
        val vw = viewportW
        if (vw <= 0f) return
        val target = ((vw / density - 16f) / contentSeconds).coerceIn(MIN_PPS, MAX_PPS)
        pps = target
        scrollPx = 0f
    }

    // Keep the playhead in view when playback runs or the playhead jumps.
    LaunchedEffect(state.playheadMicros, pps, viewportW, state.durationMicros) {
        if (viewportW <= 0f) return@LaunchedEffect
        val ppsPx = pps * density
        val px = state.playheadMicros / 1_000_000f * ppsPx
        val margin = 40f * density
        var target = scrollPx
        if (px < target + margin) target = px - margin
        else if (px > target + viewportW - margin) target = px - viewportW + margin
        scrollPx = target.coerceIn(0f, maxScrollFor(ppsPx))
    }

    Column(modifier.padding(top = 2.dp)) {
        // Row 1: add media, tracks, markers and quick jump.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Timeline",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 6.dp),
            )
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TextButton(
                    onClick = onPickVisual,
                    enabled = !state.importing,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("＋ Media", fontSize = 12.sp) }
                TextButton(
                    onClick = onPickAudio,
                    enabled = !state.importing,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("♪ Audio", fontSize = 12.sp) }
                TextButton(
                    onClick = { viewModel.addTrack(TrackKind.VIDEO) },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("＋ Track", fontSize = 12.sp) }
                TextButton(
                    onClick = { viewModel.addMarkerAtPlayhead() },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(
                        "⚑ Marker",
                        fontSize = 12.sp,
                        color = if (project.markers.isEmpty()) scheme.onSurfaceVariant else Color(0xFFFFC857),
                    )
                }
                TextButton(
                    onClick = { viewModel.setPlayhead(0L) },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text("⇤ Start", fontSize = 12.sp) }
            }
            Text(
                formatClock(Micros(project.durationMicros)),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp),
            )
        }

        // Row 2: zoom scale. "1s = 60 dp" shows the current scale in plain words.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphButton("−", onClick = { setZoom(pps / 1.6f) }, size = 30.dp, glyphSize = 16)
            val zoomFraction = (ln(pps / MIN_PPS) / ln(MAX_PPS / MIN_PPS)).toFloat().coerceIn(0f, 1f)
            Slider(
                value = zoomFraction,
                onValueChange = { fraction ->
                    setZoom(MIN_PPS * (MAX_PPS / MIN_PPS).toDouble().pow(fraction.toDouble()).toFloat())
                },
                modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
            )
            GlyphButton("＋", onClick = { setZoom(pps * 1.6f) }, size = 30.dp, glyphSize = 16)
            TextButton(
                onClick = { fitToView() },
                contentPadding = PaddingValues(horizontal = 6.dp),
            ) { Text("Fit", fontSize = 12.sp) }
            Text(
                "1s = ${pps.roundToInt()} dp",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }

        // Lanes: fixed track headers on the left, viewport canvas on the right.
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(max = TIMELINE_MAX_HEIGHT_DP.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.width(TRACK_HEADER_WIDTH_DP.dp).height(laneHeight)) {
                Spacer(Modifier.height(RULER_HEIGHT_DP.dp))
                project.tracks.forEach { track ->
                    TrackHeader(track, Modifier.fillMaxWidth().height(TRACK_HEIGHT_DP.dp))
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(laneHeight)
                    .background(scheme.surface.copy(alpha = 0.35f))
                    .onSizeChanged { viewportW = it.width.toFloat() },
            ) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val st0 = latestState.value
                                val vm = latestViewModel.value
                                val d = density
                                val ppsPx0 = pps * d
                                val scroll0 = scrollPx
                                val rulerPx = RULER_HEIGHT_DP * d
                                val trackPx = TRACK_HEIGHT_DP * d
                                val handleSlop = HANDLE_SLOP_DP * d
                                val minClipPx = MIN_VISUAL_CLIP_DP * d
                                val x0 = down.position.x
                                val y0 = down.position.y

                                var scrub = false
                                var panning = false
                                var activeClip: Clip? = null
                                var mode: DragMode? = null

                                if (y0 < rulerPx) {
                                    scrub = true
                                    vm.setPlayhead(timeAtX(x0, ppsPx0, scroll0))
                                } else {
                                    val trackIndex = ((y0 - rulerPx) / trackPx).toInt()
                                    val track = st0.project.tracks.getOrNull(trackIndex)
                                    if (track != null) {
                                        val hit = clipAtX(track, x0, ppsPx0, scroll0, minClipPx)
                                        if (hit != null) {
                                            activeClip = hit
                                            val left = clipLeftPx(hit, ppsPx0, scroll0)
                                            val right = left + clipWidthPx(hit, ppsPx0, minClipPx)
                                            val selected = hit.id == st0.selectedClipId
                                            mode = when {
                                                selected && abs(x0 - left) <= handleSlop -> DragMode.TRIM_LEFT
                                                selected && abs(x0 - right) <= handleSlop -> DragMode.TRIM_RIGHT
                                                else -> DragMode.MOVE
                                            }
                                            if (!selected) vm.selectClip(hit.id)
                                        } else {
                                            panning = true
                                        }
                                    } else {
                                        panning = true
                                    }
                                }

                                var pinchMode = false
                                var letVerticalScroll = false
                                var totalDx = 0f
                                var totalDy = 0f
                                val slop = 4f * d

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (event.changes.size >= 2) {
                                        // Two fingers: pinch to zoom and move the view.
                                        pinchMode = true
                                        dragPreview = null
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroidX = event.calculateCentroid(useCurrent = true).x
                                        if (zoom != 1f) {
                                            val newPps = (pps * zoom).coerceIn(MIN_PPS, MAX_PPS)
                                            if (newPps != pps) {
                                                val timeAtCentroid = (centroidX + scrollPx) / (pps * d)
                                                pps = newPps
                                                scrollPx = (timeAtCentroid * newPps * d - centroidX).coerceAtLeast(0f)
                                            }
                                        }
                                        if (pan.x != 0f) {
                                            scrollPx = (scrollPx - pan.x).coerceIn(
                                                0f,
                                                maxScrollFor(pps * d, viewportW),
                                            )
                                        }
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }
                                    if (pinchMode) {
                                        pressed.first().consume()
                                        continue
                                    }
                                    val change = pressed.first()
                                    if (change.id != down.id) continue
                                    totalDx = change.position.x - x0
                                    totalDy = change.position.y - y0
                                    val ppsPx = pps * d
                                    when {
                                        scrub -> {
                                            change.consume()
                                            vm.setPlayhead(timeAtX(change.position.x, ppsPx, scrollPx))
                                        }
                                        mode != null && activeClip != null -> {
                                            change.consume()
                                            dragPreview = DragPreview(
                                                activeClip!!.id,
                                                mode!!,
                                                (totalDx / ppsPx * 1_000_000f).toLong(),
                                            )
                                        }
                                        panning -> {
                                            // A mostly vertical drag belongs to the track list scroll.
                                            if (abs(totalDy) > abs(totalDx) && abs(totalDy) > slop * 2f) {
                                                letVerticalScroll = true
                                                break
                                            }
                                            if (abs(totalDx) > slop) {
                                                change.consume()
                                                scrollPx = (scrollPx - (change.position.x - change.previousPosition.x))
                                                    .coerceIn(0f, maxScrollFor(pps * d, viewportW))
                                            }
                                        }
                                    }
                                }
                                if (pinchMode || letVerticalScroll) return@awaitEachGesture

                                val preview = dragPreview
                                dragPreview = null
                                val stNow = latestState.value
                                val finalMode = mode
                                val finalClip = activeClip
                                when {
                                    scrub -> Unit
                                    finalMode != null && finalClip != null -> {
                                        if (preview != null && abs(totalDx) > 2f * d) {
                                            val clip = stNow.project.findClip(finalClip.id)?.second ?: return@awaitEachGesture
                                            when (finalMode) {
                                                DragMode.MOVE -> {
                                                    val desired = clip.timelineStartMicros + preview.deltaMicros
                                                    val tolerance = (SNAP_DISTANCE_DP / pps * 1_000_000f).toLong()
                                                    vm.moveClip(clip.id, desired, tolerance)
                                                }
                                                DragMode.TRIM_LEFT -> {
                                                    val maxDelta = (clip.timelineDurationMicros - MIN_CLIP_MICROS).coerceAtLeast(0L)
                                                    val delta = preview.deltaMicros.coerceAtMost(maxDelta)
                                                    val newStart = (clip.timelineStartMicros + delta).coerceAtLeast(0L)
                                                    if (newStart != clip.timelineStartMicros) {
                                                        vm.trimClipTo(clip.id, newStart, clip.timelineEndMicros)
                                                    }
                                                }
                                                DragMode.TRIM_RIGHT -> {
                                                    val newEnd = (clip.timelineEndMicros + preview.deltaMicros)
                                                        .coerceAtLeast(clip.timelineStartMicros + MIN_CLIP_MICROS)
                                                    if (newEnd != clip.timelineEndMicros) {
                                                        vm.trimClipTo(clip.id, clip.timelineStartMicros, newEnd)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    panning -> {
                                        // Tap on an empty lane: deselect and move the playhead.
                                        if (abs(totalDx) <= slop && abs(totalDy) <= slop) {
                                            vm.selectClip(null)
                                            vm.setPlayhead(timeAtX(x0, pps * d, scrollPx))
                                        }
                                    }
                                }
                            }
                        },
                ) {
                    val d = density
                    val ppsPx = pps * d
                    val rulerPx = RULER_HEIGHT_DP * d
                    val trackPx = TRACK_HEIGHT_DP * d
                    val minClipPx = MIN_VISUAL_CLIP_DP * d
                    val tracks = project.tracks
                    val laneBg = scheme.surfaceVariant.copy(alpha = 0.28f)
                    val laneAlt = scheme.surfaceVariant.copy(alpha = 0.14f)
                    val divider = scheme.outlineVariant
                    val rulerBg = scheme.surfaceVariant.copy(alpha = 0.55f)

                    drawRect(rulerBg, Offset(0f, 0f), Size(size.width, rulerPx))
                    drawRect(laneBg, Offset(0f, rulerPx), Size(size.width, (size.height - rulerPx).coerceAtLeast(0f)))
                    tracks.forEachIndexed { index, _ ->
                        val y = rulerPx + index * trackPx
                        if (index % 2 == 1) drawRect(laneAlt, Offset(0f, y), Size(size.width, trackPx))
                        drawLine(divider, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    drawLine(divider, Offset(0f, rulerPx), Offset(size.width, rulerPx), strokeWidth = 1f)

                    // Ruler ticks and labels: only the visible time range is drawn.
                    if (ppsPx > 0f) {
                        val startSec = scrollPx / ppsPx
                        val endSec = (scrollPx + size.width) / ppsPx
                        val steps = doubleArrayOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 60.0, 120.0, 300.0, 600.0, 1200.0, 1800.0, 3600.0)
                        val majorStep = steps.firstOrNull { it * pps >= 56.0 } ?: 3600.0
                        val minorCandidate = steps.firstOrNull { it * pps >= 7.0 } ?: majorStep
                        val minorStep = if (((majorStep / minorCandidate) % 1.0) == 0.0) minorCandidate else majorStep
                        val minorPerMajor = (majorStep / minorStep).roundToInt().coerceAtLeast(1)
                        val labelEvery = ceil(70.0 / (majorStep * pps)).toInt().coerceAtLeast(1)
                        val firstIndex = floor(startSec / minorStep).toLong()
                        val lastIndex = ceil(endSec / minorStep).toLong()
                        var index = firstIndex
                        var guard = 0
                        while (index <= lastIndex && guard < 400) {
                            val sec = index * minorStep
                            val x = (sec * ppsPx - scrollPx).toFloat()
                            if (x >= -2f && x <= size.width + 2f) {
                                val major = index % minorPerMajor == 0L
                                drawLine(
                                    color = scheme.outline,
                                    start = Offset(x, if (major) rulerPx * 0.35f else rulerPx * 0.62f),
                                    end = Offset(x, rulerPx),
                                    strokeWidth = if (major) 2f else 1f,
                                )
                                if (major && (index / minorPerMajor) % labelEvery == 0L) {
                                    val label = rulerLabel(sec, minorStep)
                                    val layout = measurer.measure(
                                        AnnotatedString(label),
                                        style = TextStyle(color = scheme.onSurfaceVariant, fontSize = 9.sp),
                                    )
                                    if (x + layout.size.width < size.width) {
                                        drawText(layout, topLeft = Offset(x + 3f, 2f))
                                    }
                                }
                            }
                            index++
                            guard++
                        }

                        // Markers.
                        project.markers.forEach { marker ->
                            val mx = (marker.timeMicros / 1_000_000f * ppsPx - scrollPx).toFloat()
                            if (mx >= -12f && mx <= size.width + 12f) {
                                val flag = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(mx, 0f)
                                    lineTo(mx + 10f * d, 0f)
                                    lineTo(mx + 5f * d, 9f * d)
                                    close()
                                }
                                drawPath(flag, Color(0xFFFFC857))
                                drawLine(Color(0xFFFFC857), Offset(mx + 5f * d, 9f * d), Offset(mx + 5f * d, rulerPx), strokeWidth = 1.5f)
                            }
                        }
                    }

                    // Clips, track by track. The dragged clip is drawn last so it stays on top.
                    tracks.forEachIndexed { trackIndex, track ->
                        val top = rulerPx + trackIndex * trackPx + 5f * d
                        val boxHeight = (trackPx - 10f * d).coerceAtLeast(1f)
                        track.clips.forEach { clip ->
                            if (clip.id == dragPreview?.clipId) return@forEach
                            val left = clipLeftPx(clip, ppsPx, scrollPx)
                            val width = clipWidthPx(clip, ppsPx, minClipPx)
                            if (left + width < -4f || left > size.width + 4f) return@forEach
                            drawTimelineClip(
                                clip = clip,
                                left = left,
                                width = width,
                                top = top,
                                boxHeight = boxHeight,
                                selected = clip.id == state.selectedClipId,
                                dragging = false,
                                thumbnails = state.thumbnails,
                                waveforms = state.waveforms,
                                measurer = measurer,
                                density = d,
                            )
                        }
                    }

                    // Dragged clip with live preview and a time chip.
                    dragPreview?.let { preview ->
                        val located = project.findClip(preview.clipId)
                        val clip = located?.second
                        val trackIndex = located?.let { project.tracks.indexOfFirst { t -> t.clips.any { c -> c.id == preview.clipId } } } ?: -1
                        if (clip != null && trackIndex >= 0) {
                            val top = rulerPx + trackIndex * trackPx + 5f * d
                            val boxHeight = (trackPx - 10f * d).coerceAtLeast(1f)
                            var left = clipLeftPx(clip, ppsPx, scrollPx)
                            var width = clipWidthPx(clip, ppsPx, minClipPx)
                            val deltaPx = preview.deltaMicros / 1_000_000f * ppsPx
                            when (preview.mode) {
                                DragMode.MOVE -> left += deltaPx
                                DragMode.TRIM_LEFT -> {
                                    val right = left + width
                                    left = (left + deltaPx).coerceAtMost(right - minClipPx)
                                    width = right - left
                                }
                                DragMode.TRIM_RIGHT -> width = (width + deltaPx).coerceAtLeast(minClipPx)
                            }
                            drawTimelineClip(
                                clip = clip,
                                left = left,
                                width = width,
                                top = top,
                                boxHeight = boxHeight,
                                selected = true,
                                dragging = true,
                                thumbnails = state.thumbnails,
                                waveforms = state.waveforms,
                                measurer = measurer,
                                density = d,
                            )
                            val startMicros = when (preview.mode) {
                                DragMode.TRIM_LEFT -> clip.timelineStartMicros + preview.deltaMicros
                                else -> clip.timelineStartMicros + preview.deltaMicros
                            }.coerceAtLeast(0L)
                            val durationMicros = when (preview.mode) {
                                DragMode.TRIM_LEFT -> (clip.timelineEndMicros - startMicros).coerceAtLeast(MIN_CLIP_MICROS)
                                DragMode.TRIM_RIGHT -> (clip.timelineDurationMicros + preview.deltaMicros).coerceAtLeast(MIN_CLIP_MICROS)
                                DragMode.MOVE -> clip.timelineDurationMicros
                            }
                            val chip = "${formatClock(Micros(startMicros))} – ${formatClock(Micros(startMicros + durationMicros))}"
                            val layout = measurer.measure(
                                AnnotatedString(chip),
                                style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            )
                            val chipX = left.coerceIn(4f, (size.width - layout.size.width - 14f).coerceAtLeast(4f))
                            val chipY = (top - layout.size.height - 8f).coerceAtLeast(rulerPx + 2f)
                            drawRoundRect(
                                color = Color(0xFF10151F),
                                topLeft = Offset(chipX, chipY),
                                size = Size(layout.size.width + 12f, layout.size.height + 6f),
                                cornerRadius = CornerRadius(6f, 6f),
                            )
                            drawText(layout, topLeft = Offset(chipX + 6f, chipY + 3f))
                        }
                    }

                    if (tracks.isEmpty()) {
                        val layout = measurer.measure(
                            AnnotatedString("Tap ＋ Media to add a video, photo or audio clip"),
                            style = TextStyle(color = scheme.onSurfaceVariant, fontSize = 12.sp),
                        )
                        drawText(
                            layout,
                            topLeft = Offset((size.width - layout.size.width) / 2f, rulerPx + (size.height - rulerPx - layout.size.height) / 2f),
                        )
                    }

                    // Playhead across the ruler and all lanes.
                    val playheadX = (playheadMicros(project, state) / 1_000_000f * ppsPx - scrollPx).toFloat()
                    if (playheadX >= -8f && playheadX <= size.width + 8f) {
                        drawLine(StudioPalette.playhead, Offset(playheadX, 0f), Offset(playheadX, size.height), strokeWidth = 2.5f)
                        val head = androidx.compose.ui.graphics.Path().apply {
                            moveTo(playheadX - 6f * d, 0f)
                            lineTo(playheadX + 6f * d, 0f)
                            lineTo(playheadX, 9f * d)
                            close()
                        }
                        drawPath(head, StudioPalette.playhead)
                    }
                }
            }
        }
    }
}

private fun playheadMicros(project: studio.creator.core.model.Project, state: EditorUiState): Long =
    state.playheadMicros.coerceIn(0L, project.durationMicros.coerceAtLeast(0L))

@Composable
private fun TrackHeader(track: Track, modifier: Modifier = Modifier) {
    val glyph = when (track.kind) {
        TrackKind.VIDEO -> "▶"
        TrackKind.AUDIO -> "♪"
        TrackKind.TEXT -> "T"
        TrackKind.OVERLAY -> "▣"
    }
    val accent = when (track.kind) {
        TrackKind.VIDEO -> StudioAccents.Blue
        TrackKind.AUDIO -> StudioAccents.Cyan
        TrackKind.TEXT -> StudioAccents.Blue
        TrackKind.OVERLAY -> StudioAccents.Violet
    }
    Box(modifier.padding(vertical = 3.dp, horizontal = 2.dp)) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ) {
            Row(
                Modifier.padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(22.dp)
                        .background(accent, RoundedCornerShape(2.dp)),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    "$glyph ${track.name}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun DrawScope.drawTimelineClip(
    clip: Clip,
    left: Float,
    width: Float,
    top: Float,
    boxHeight: Float,
    selected: Boolean,
    dragging: Boolean,
    thumbnails: Map<String, ImageBitmap>,
    waveforms: Map<String, List<Float>>,
    measurer: TextMeasurer,
    density: Float,
) {
    if (left + width < 0f || left > size.width) return
    val color = Color(clip.colorArgb)
    val visual = clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.IMAGE
    val thumb: ImageBitmap? = clip.assetId?.let { thumbnails[it] }
    val visLeft = max(left, 0f)
    val visRight = min(left + width, size.width)
    val radius = CornerRadius(8f * density, 8f * density)

    if (thumb != null && visual && thumb.width > 0 && thumb.height > 0) {
        // Repeat the cached thumbnail across the clip like a film strip; only visible tiles are drawn.
        val tileWidth = (boxHeight * thumb.width / thumb.height.toFloat()).coerceAtLeast(14f * density)
        clipRect(left = visLeft, top = top, right = visRight, bottom = top + boxHeight) {
            val firstTile = floor((visLeft - left) / tileWidth).toInt().coerceAtLeast(0)
            var tileX = left + firstTile * tileWidth
            var tiles = 0
            while (tileX < visRight && tiles < 64) {
                drawImage(
                    image = thumb,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(thumb.width, thumb.height),
                    dstOffset = IntOffset(tileX.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(tileWidth.toInt().coerceAtLeast(1), boxHeight.toInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Low,
                )
                tileX += tileWidth
                tiles++
            }
        }
        drawRoundRect(
            color = color.copy(alpha = if (selected) 0.18f else 0.32f),
            topLeft = Offset(left, top),
            size = Size(width, boxHeight),
            cornerRadius = radius,
        )
    } else {
        drawRoundRect(
            color = color.copy(alpha = if (selected) 0.94f else 0.66f),
            topLeft = Offset(left, top),
            size = Size(width, boxHeight),
            cornerRadius = radius,
        )
    }

    // Waveform from the decoded audio peaks; video clips show it under the thumbnails.
    val peaks = clip.assetId?.let { waveforms[it] }
    val waveformClip = clip.kind == ClipKind.AUDIO || clip.kind == ClipKind.VIDEO
    if (!clip.muted && waveformClip && peaks != null && peaks.isNotEmpty() && width > 24f * density) {
        val barStep = 3.2f * density
        val totalBars = (width / barStep).toInt().coerceAtLeast(1)
        val firstBar = floor((visLeft - left) / barStep).toInt().coerceAtLeast(0)
        val lastBar = ((visRight - left) / barStep).toInt().coerceAtMost(totalBars - 1)
        val barWidth = (barStep * 0.62f).coerceAtLeast(1f)
        val barTop = if (thumb != null && visual) top + boxHeight * 0.5f else top + 5f * density
        val bottom = top + boxHeight - 5f * density
        val middle = (barTop + bottom) / 2f
        val maxAmp = ((bottom - barTop) / 2f).coerceAtLeast(1f)
        val barColor = Color.White.copy(alpha = if (clip.kind == ClipKind.AUDIO) 0.62f else 0.55f)
        var bar = firstBar
        var drawn = 0
        while (bar <= lastBar && drawn < 200) {
            val fraction = ((bar + 0.5f) / totalBars).coerceIn(0f, 1f)
            val peak = peaks[(fraction * (peaks.size - 1)).toInt().coerceIn(0, peaks.size - 1)]
            val half = (peak.coerceIn(0f, 1f) * maxAmp).coerceAtLeast(0.6f)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(left + bar * barStep, middle - half),
                size = Size(barWidth, half * 2f),
                cornerRadius = CornerRadius(1f, 1f),
            )
            bar++
            drawn++
        }
    }

    if (selected) {
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(left, top),
            size = Size(width, boxHeight),
            cornerRadius = radius,
            style = Stroke(width = 2.5f * density),
        )
        if (!dragging) {
            // Two white trim handles: drag them to trim the clip directly on the timeline.
            val handleWidth = 7f * density
            val handleHeight = boxHeight.coerceAtMost(30f * density)
            val handleY = top + (boxHeight - handleHeight) / 2f
            listOf(left + 2f * density, left + width - handleWidth - 2f * density).forEach { hx ->
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(hx, handleY),
                    size = Size(handleWidth, handleHeight),
                    cornerRadius = CornerRadius(3.5f * density, 3.5f * density),
                )
                drawRoundRect(
                    color = Color(0xFF1B2230),
                    topLeft = Offset(hx + handleWidth * 0.38f, handleY + handleHeight * 0.28f),
                    size = Size(handleWidth * 0.24f, handleHeight * 0.44f),
                    cornerRadius = CornerRadius(1.5f * density, 1.5f * density),
                )
            }
        }
    }

    if (width > 44f * density && !dragging) {
        val layout = measurer.measure(
            AnnotatedString(clipLabel(clip)),
            style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        val chipWidth = min(layout.size.width + 10f, (width - 8f).coerceAtLeast(1f))
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.5f),
            topLeft = Offset(left + 4f, top + 4f),
            size = Size(chipWidth, layout.size.height + 4f),
            cornerRadius = CornerRadius(4f, 4f),
        )
        clipRect(left = left + 4f, top = top + 4f, right = left + 4f + chipWidth, bottom = top + 4f + layout.size.height) {
            drawText(layout, topLeft = Offset(left + 6f, top + 4f))
        }
    }
}

private fun clipLabel(clip: Clip): String {
    val name = clip.name
    val base = when (val speed = clip.speed) {
        is SpeedSpec.Constant -> "$name · ${speed.rate.toDisplayString()}x"
        is SpeedSpec.Reverse -> "$name · reverse ${speed.rate.toDisplayString()}x"
        is SpeedSpec.Hold -> "$name · hold"
        is SpeedSpec.Ramp -> "$name · ramp"
    }
    return if (clip.muted) "$base · muted" else base
}
