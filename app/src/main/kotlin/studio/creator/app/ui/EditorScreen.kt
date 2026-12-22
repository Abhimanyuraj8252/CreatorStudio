package studio.creator.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.app.ui.theme.StudioPalette
import studio.creator.core.model.Clip
import studio.creator.core.model.ClipKind
import studio.creator.core.model.Micros
import studio.creator.core.model.TimeMaps
import studio.creator.core.model.Track
import studio.creator.core.model.Waveform
import studio.creator.core.model.formatClock
import studio.creator.core.model.formatTimecode

private val RULER_HEIGHT = 22.dp
private val TRACK_HEIGHT = 44.dp
private val TRACK_HEADER_WIDTH = 76.dp

private fun microsToX(micros: Long, pps: Float, density: Float): Float =
    (micros / 1_000_000f) * pps * density

private fun xToMicros(x: Float, pps: Float, density: Float): Long =
    (x / density / pps * 1_000_000f).toLong()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(state: EditorUiState, viewModel: StudioViewModel) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
            viewModel.dismissMessage()
        }
    }
    val visualPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        viewModel.importMedia(uris)
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.importMedia(uris)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { viewModel.closeEditor() }) { Text("← Projects") }
                Text(
                    state.project.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                TextButton(onClick = { viewModel.undo() }, enabled = state.canUndo) { Text("Undo") }
                TextButton(onClick = { viewModel.redo() }, enabled = state.canRedo) { Text("Redo") }
            }
            if (state.importing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    state.importStatus ?: "Importing…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
            PreviewArea(state, Modifier.weight(1f).fillMaxWidth())
            TransportRow(state, viewModel)
            TimelineArea(state, viewModel, Modifier.fillMaxWidth())
            if (state.panel != EditorPanel.NONE) {
                PanelCard(state, viewModel, Modifier.fillMaxWidth().heightIn(max = 270.dp))
            }
            Toolbar(
                state = state,
                viewModel = viewModel,
                onPickVisual = {
                    visualPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                onPickAudio = { audioPicker.launch(arrayOf("audio/*")) },
            )
        }
    }
}

@Composable
private fun PreviewArea(state: EditorUiState, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val playhead = state.playheadMicros
    val project = state.project
    val active = project.visibleClipsAt(playhead)
    val primary = active.firstOrNull { it.kind != ClipKind.TEXT }
    val primaryAsset = primary?.assetId?.let { project.findAsset(it) }

    Box(modifier.background(Color(0xFF05070A)).padding(8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val aspect = project.canvas.aspectRatio
            val canvasWidth = minOf(maxWidth, maxHeight * aspect)
            val canvasHeight = canvasWidth / aspect
            Canvas(
                Modifier
                    .size(canvasWidth, canvasHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(project.canvas.backgroundArgb)),
            ) {
                val composite = state.renderedFrame
                if (composite != null && composite.width > 0 && composite.height > 0) {
                    drawImage(
                        image = composite,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(composite.width, composite.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.Low,
                    )
                } else active.forEach { clip ->
                    val alpha = clip.animatedValue("opacity", playhead, clip.opacity).coerceIn(0f, 1f)
                    when (clip.kind) {
                        ClipKind.TEXT -> {
                            val layout = measurer.measure(
                                AnnotatedString(clip.text.orEmpty()),
                                style = TextStyle(color = Color(clip.colorArgb), fontSize = 24.sp, fontWeight = FontWeight.Bold),
                            )
                            drawText(
                                layout,
                                topLeft = Offset((size.width - layout.size.width) / 2f, (size.height - layout.size.height) / 2f),
                                alpha = alpha,
                            )
                        }
                        ClipKind.COLOR -> drawRect(color = Color(clip.colorArgb).copy(alpha = alpha))
                        ClipKind.VIDEO, ClipKind.IMAGE -> {
                            val frame = if (state.previewFrameClipId == clip.id) state.previewFrame else null
                            if (frame != null && frame.width > 0 && frame.height > 0) {
                                // Center-crop the decoded frame to fill the project canvas.
                                val scale = maxOf(size.width / frame.width, size.height / frame.height)
                                val srcWidth = (size.width / scale).toInt().coerceIn(1, frame.width)
                                val srcHeight = (size.height / scale).toInt().coerceIn(1, frame.height)
                                drawImage(
                                    image = frame,
                                    srcOffset = IntOffset((frame.width - srcWidth) / 2, (frame.height - srcHeight) / 2),
                                    srcSize = IntSize(srcWidth, srcHeight),
                                    dstOffset = IntOffset.Zero,
                                    dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                                    alpha = alpha,
                                    filterQuality = FilterQuality.Low,
                                )
                            } else {
                                // The frame is still decoding, or decoding failed; show a neutral block.
                                drawRect(color = Color(clip.colorArgb).copy(alpha = alpha * 0.3f))
                            }
                        }
                        ClipKind.AUDIO -> Unit
                    }
                }
                if (active.isEmpty()) {
                    val layout = measurer.measure(
                        AnnotatedString("Empty frame"),
                        style = TextStyle(color = Color(0xFF6B7280), fontSize = 14.sp),
                    )
                    drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, (size.height - layout.size.height) / 2f))
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "${project.canvas.width} × ${project.canvas.height} · ${project.canvas.fps.toDisplayString()} fps · ${formatTimecode(Micros(playhead), project.canvas.fps)}",
                    color = Color(0xFFD6DCE8),
                    fontSize = 11.sp,
                )
                if (primary != null) {
                    val sourceTime = TimeMaps.sourceAt(primary, playhead - primary.timelineStartMicros)
                    val assetInfo = primaryAsset?.let { asset ->
                        if (asset.width > 0 && asset.height > 0) " · ${asset.orientedWidth}×${asset.orientedHeight}" else ""
                    }.orEmpty()
                    Text(
                        "${primary.name}: source ${formatClock(Micros(sourceTime))}$assetInfo",
                        color = Color(0xFF9AA6BA),
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportRow(state: EditorUiState, viewModel: StudioViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(onClick = { viewModel.stepFrame(-1) }) { Text("◀ Frame") }
        FilledTonalButton(onClick = { viewModel.togglePlay() }) { Text(if (state.playing) "Pause" else "Play") }
        TextButton(onClick = { viewModel.stepFrame(1) }) { Text("Frame ▶") }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 6.dp)) {
            Text(formatClock(Micros(state.playheadMicros)), style = MaterialTheme.typography.titleMedium)
            Text(
                "of ${formatClock(Micros(state.durationMicros))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TimelineArea(state: EditorUiState, viewModel: StudioViewModel, modifier: Modifier) {
    var pixelsPerSecond by rememberSaveable { mutableFloatStateOf(70f) }
    val scroll = rememberScrollState()
    val project = state.project
    val totalSeconds = maxOf(project.durationMicros / 1_000_000f, 8f) + 2f
    val contentWidth: Dp = (totalSeconds * pixelsPerSecond).dp
    val laneHeight = RULER_HEIGHT + TRACK_HEIGHT * project.tracks.size.coerceAtLeast(1)

    Column(modifier.padding(top = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Timeline", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { viewModel.addTrack(studio.creator.core.model.TrackKind.VIDEO) }) { Text("+ Track") }
            TextButton(onClick = { pixelsPerSecond = (pixelsPerSecond - 15f).coerceAtLeast(20f) }) { Text("−") }
            TextButton(onClick = { pixelsPerSecond = (pixelsPerSecond + 15f).coerceAtMost(320f) }) { Text("+") }
            TextButton(onClick = { viewModel.setPlayhead(0L) }) { Text("Start") }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(laneHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(Modifier.width(TRACK_HEADER_WIDTH).fillMaxHeight()) {
                Spacer(Modifier.height(RULER_HEIGHT))
                project.tracks.forEach { track ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(TRACK_HEIGHT)
                            .padding(2.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            track.name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(scroll),
            ) {
                Column(Modifier.width(contentWidth)) {
                    Ruler(state, pixelsPerSecond, Modifier.fillMaxWidth().height(RULER_HEIGHT), viewModel)
                    project.tracks.forEach { track ->
                        TrackLane(
                            track = track,
                            state = state,
                            viewModel = viewModel,
                            pixelsPerSecond = pixelsPerSecond,
                            modifier = Modifier.fillMaxWidth().height(TRACK_HEIGHT),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Ruler(state: EditorUiState, pixelsPerSecond: Float, modifier: Modifier, viewModel: StudioViewModel) {
    val density = LocalDensity.current.density
    val measurer = rememberTextMeasurer()
    val tickColor = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val playheadColor = StudioPalette.playhead
    val playhead = state.playheadMicros
    val project = state.project

    Canvas(
        modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .pointerInput(pixelsPerSecond, project.durationMicros) {
                detectTapGestures { position ->
                    viewModel.setPlayhead(xToMicros(position.x, pixelsPerSecond, density))
                }
            }
            .pointerInput(pixelsPerSecond, project.durationMicros) {
                detectDragGestures { change, _ ->
                    change.consume()
                    viewModel.setPlayhead(xToMicros(change.position.x, pixelsPerSecond, density))
                }
            },
    ) {
        val secondPx = pixelsPerSecond * density
        val maxSeconds = (size.width / secondPx).toInt()
        var second = 0
        while (second <= maxSeconds) {
            val x = second * secondPx
            val major = second % 5 == 0
            drawLine(
                color = tickColor,
                start = Offset(x, if (major) size.height * 0.35f else size.height * 0.65f),
                end = Offset(x, size.height),
                strokeWidth = if (major) 2f else 1f,
            )
            if (pixelsPerSecond >= 45f || major) {
                val label = if (second % 60 == 0 && second > 0) "${second / 60}:00" else "${second}s"
                val layout = measurer.measure(AnnotatedString(label), style = TextStyle(color = textColor, fontSize = 9.sp))
                if (x + layout.size.width < size.width) {
                    drawText(layout, topLeft = Offset(x + 3f, 2f))
                }
            }
            second += if (major) 5 else 1
        }
        val px = microsToX(playhead, pixelsPerSecond, density)
        drawLine(playheadColor, Offset(px, 0f), Offset(px, size.height), strokeWidth = 3f)
        drawCircle(playheadColor, radius = 4.5f, center = Offset(px, 5f))
    }
}

@Composable
private fun TrackLane(
    track: Track,
    state: EditorUiState,
    viewModel: StudioViewModel,
    pixelsPerSecond: Float,
    modifier: Modifier,
) {
    val density = LocalDensity.current.density
    val measurer = rememberTextMeasurer()
    val laneBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    val divider = MaterialTheme.colorScheme.outlineVariant
    val selectedId = state.selectedClipId
    val playhead = state.playheadMicros
    val playheadColor = StudioPalette.playhead
    var dragClipId by remember { mutableStateOf<String?>(null) }
    var dragDeltaDp by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier
            .background(laneBg)
            .pointerInput(track.id, track.clips, pixelsPerSecond) {
                detectTapGestures { position ->
                    val time = xToMicros(position.x, pixelsPerSecond, density)
                    val hit = track.clips.firstOrNull { time >= it.timelineStartMicros && time < it.timelineEndMicros }
                    viewModel.selectClip(hit?.id)
                    if (hit == null) viewModel.setPlayhead(time.coerceAtLeast(0L))
                }
            }
            .pointerInput(track.id, track.clips, pixelsPerSecond) {
                detectDragGestures(
                    onDragStart = { position ->
                        val time = xToMicros(position.x, pixelsPerSecond, density)
                        val hit = track.clips.firstOrNull { time >= it.timelineStartMicros && time < it.timelineEndMicros }
                        dragClipId = hit?.id
                        dragDeltaDp = 0f
                        if (hit != null) viewModel.selectClip(hit.id)
                    },
                    onDrag = { change, amount ->
                        if (dragClipId != null) {
                            change.consume()
                            dragDeltaDp += amount.x / density
                        }
                    },
                    onDragEnd = {
                        val id = dragClipId
                        val clip = id?.let { clipId -> track.clips.firstOrNull { it.id == clipId } }
                        if (clip != null) {
                            val newStart = clip.timelineStartMicros + (dragDeltaDp / pixelsPerSecond * 1_000_000f).toLong()
                            if (newStart != clip.timelineStartMicros) viewModel.moveClip(clip.id, newStart.coerceAtLeast(0L))
                        }
                        dragClipId = null
                        dragDeltaDp = 0f
                    },
                    onDragCancel = {
                        dragClipId = null
                        dragDeltaDp = 0f
                    },
                )
            },
    ) {
        drawLine(divider, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        track.clips.forEach { clip ->
            val shiftDp = if (clip.id == dragClipId) dragDeltaDp else 0f
            val x = microsToX(clip.timelineStartMicros, pixelsPerSecond, density) + shiftDp * density
            val width = (clip.timelineDurationMicros / 1_000_000f * pixelsPerSecond * density).coerceAtLeast(6f)
            val selected = clip.id == selectedId
            val color = Color(clip.colorArgb)
            drawRoundRect(
                color = color.copy(alpha = if (selected) 0.92f else 0.62f),
                topLeft = Offset(x, 5f),
                size = Size(width, size.height - 10f),
                cornerRadius = CornerRadius(8f, 8f),
            )
            if (selected) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(x, 5f),
                    size = Size(width, size.height - 10f),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 2.5f),
                )
            }
            // Real waveform peaks from the decoded audio track, resampled to the clip width.
            val peaks = clip.assetId?.let { state.waveforms[it] }
            if (peaks != null && peaks.isNotEmpty() && width > 28f) {
                val bars = (width / (3.2f * density)).toInt().coerceIn(8, 240)
                val resampled = Waveform.resample(peaks, bars)
                val padX = 4f * density
                val usable = (width - padX * 2f).coerceAtLeast(1f)
                val step = usable / bars
                val barWidth = (step * 0.62f).coerceAtLeast(1f)
                val top = 8f
                val bottom = size.height - 8f
                val middle = (top + bottom) / 2f
                val maxAmp = ((bottom - top) / 2f).coerceAtLeast(1f)
                val barColor = Color.White.copy(alpha = 0.55f)
                resampled.forEachIndexed { index, peak ->
                    val half = ((peak.coerceIn(0f, 1f)) * maxAmp).coerceAtLeast(0.6f)
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x + padX + index * step, middle - half),
                        size = Size(barWidth, half * 2f),
                        cornerRadius = CornerRadius(1f, 1f),
                    )
                }
            }
            if (width > 46f && peaks == null) {
                drawText(
                    textMeasurer = measurer,
                    text = clipLabel(clip),
                    topLeft = Offset(x + 6f, 12f),
                    style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    size = Size((width - 10f).coerceAtLeast(1f), size.height - 12f),
                )
            }
        }
        val playheadX = microsToX(playhead, pixelsPerSecond, density)
        drawLine(playheadColor, Offset(playheadX, 0f), Offset(playheadX, size.height), strokeWidth = 2.5f)
    }
}

private fun clipLabel(clip: Clip): String {
    val name = clip.name
    return when (val speed = clip.speed) {
        is studio.creator.core.model.SpeedSpec.Constant -> "$name · ${speed.rate.toDisplayString()}x"
        is studio.creator.core.model.SpeedSpec.Reverse -> "$name · reverse ${speed.rate.toDisplayString()}x"
        is studio.creator.core.model.SpeedSpec.Hold -> "$name · hold"
        is studio.creator.core.model.SpeedSpec.Ramp -> "$name · ramp"
    }
}

@Composable
private fun Toolbar(
    state: EditorUiState,
    viewModel: StudioViewModel,
    onPickVisual: () -> Unit,
    onPickAudio: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolbarButton(
            if (state.importing) "Importing…" else "Import photo/video",
            enabled = !state.importing,
            onClick = onPickVisual,
        )
        ToolbarButton("Import audio", enabled = !state.importing, onClick = onPickAudio)
        ToolbarButton("Split", onClick = { viewModel.splitAtPlayhead() })
        ToolbarButton("Speed", selected = state.panel == EditorPanel.SPEED, onClick = { viewModel.setPanel(EditorPanel.SPEED) })
        ToolbarButton("Audio", selected = state.panel == EditorPanel.AUDIO, onClick = { viewModel.setPanel(EditorPanel.AUDIO) })
        ToolbarButton("Look", selected = state.panel == EditorPanel.LOOK, onClick = { viewModel.setPanel(EditorPanel.LOOK) })
        ToolbarButton("Text", selected = state.panel == EditorPanel.TEXT, onClick = { viewModel.setPanel(EditorPanel.TEXT) })
        ToolbarButton("+ Color clip", onClick = { viewModel.addColorClip() })
        ToolbarButton("Duplicate", enabled = state.selectedClip != null, onClick = { viewModel.duplicateSelected() })
        ToolbarButton("Delete", enabled = state.selectedClip != null, onClick = { viewModel.deleteSelected() })
        ToolbarButton("Export plan", selected = state.panel == EditorPanel.EXPORT, onClick = { viewModel.setPanel(EditorPanel.EXPORT) })
    }
}

@Composable
private fun ToolbarButton(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
    if (selected) {
        Button(onClick = onClick, enabled = enabled, contentPadding = padding) { Text(label) }
    } else {
        FilledTonalButton(onClick = onClick, enabled = enabled, contentPadding = padding) { Text(label) }
    }
}
