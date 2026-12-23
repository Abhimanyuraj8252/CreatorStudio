package studio.creator.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.app.ui.theme.StudioPalette
import studio.creator.core.model.Clip
import studio.creator.core.model.ClipKind
import studio.creator.core.model.Micros
import studio.creator.core.model.TextFont
import studio.creator.core.model.TextStyleSpec
import studio.creator.core.model.TimeMaps
import studio.creator.core.model.Track
import studio.creator.core.model.TrackKind
import studio.creator.core.model.Waveform
import studio.creator.core.model.formatClock
import studio.creator.core.model.formatTimecode

private val RULER_HEIGHT = 22.dp
private val TRACK_HEIGHT = 44.dp
private val TRACK_HEADER_WIDTH = 76.dp
private val TIMELINE_MAX_HEIGHT = 190.dp
private val WIDE_EDITOR_MIN_WIDTH = 840.dp
private const val SNAP_DISTANCE_DP = 10f

/** Largest timeline width in dp. Compose cannot lay out a node wider than about 262,000 px. */
private const val MAX_TIMELINE_WIDTH_DP = 24_000f

private fun microsToX(micros: Long, pps: Float, density: Float): Float =
    (micros / 1_000_000f) * pps * density

private fun xToMicros(x: Float, pps: Float, density: Float): Long =
    (x / density / pps * 1_000_000f).toLong()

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
    val onPickVisual: () -> Unit = {
        runCatching { visualPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            .onFailure { viewModel.showMessage("Could not open the gallery: ${it.message ?: "unknown error"}") }
        Unit
    }
    val onPickAudio: () -> Unit = {
        runCatching { audioPicker.launch(arrayOf("audio/*")) }
            .onFailure { viewModel.showMessage("Could not open the file picker: ${it.message ?: "unknown error"}") }
        Unit
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            EditorTopBar(state, viewModel)
            if (state.importing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    state.importStatus ?: "Importing…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val wide = maxWidth >= WIDE_EDITOR_MIN_WIDTH
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            PreviewArea(state, Modifier.weight(1f).fillMaxWidth())
                            TransportRow(state, viewModel)
                            TimelineArea(state, viewModel, Modifier.fillMaxWidth())
                            ClipActionBar(state, viewModel)
                            ToolDock(state, viewModel, onPickVisual, onPickAudio)
                        }
                        Surface(
                            modifier = Modifier.width(360.dp).fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            shadowElevation = 8.dp,
                        ) {
                            if (state.panel != EditorPanel.NONE) {
                                PanelCard(state, viewModel, Modifier.fillMaxSize())
                            } else {
                                InspectorHint(state)
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        PreviewArea(state, Modifier.weight(1f).fillMaxWidth())
                        TransportRow(state, viewModel)
                        TimelineArea(state, viewModel, Modifier.fillMaxWidth())
                        if (state.panel != EditorPanel.NONE) {
                            PanelCard(state, viewModel, Modifier.fillMaxWidth().heightIn(max = 290.dp))
                        }
                        ClipActionBar(state, viewModel)
                        ToolDock(state, viewModel, onPickVisual, onPickAudio)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorTopBar(state: EditorUiState, viewModel: StudioViewModel) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(start = 2.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphButton("‹", onClick = { viewModel.closeEditor() }, glyphSize = 28, size = 42.dp)
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { viewModel.setPanel(EditorPanel.RATIO) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    state.project.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${state.project.canvas.width}×${state.project.canvas.height} (${panelAspectLabel(state.project.canvas.width, state.project.canvas.height)}) · ${state.project.canvas.fps.toDisplayString()} fps · ${formatClock(Micros(state.playheadMicros))} / ${formatClock(Micros(state.durationMicros))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlyphButton("↶", onClick = { viewModel.undo() }, enabled = state.canUndo, glyphSize = 20)
            GlyphButton("↷", onClick = { viewModel.redo() }, enabled = state.canRedo, glyphSize = 20)
            Spacer(Modifier.width(4.dp))
            GradientButton(
                text = if (state.exporting) "Exporting" else "Export",
                glyph = "↓",
                onClick = { viewModel.setPanel(EditorPanel.EXPORT) },
                compact = true,
                enabled = !state.exporting,
            )
        }
    }
}

@Composable
private fun InspectorHint(state: EditorUiState) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        IconBadge("✎", StudioAccents.Blue, size = 40.dp, glyphSize = 17)
        Spacer(Modifier.height(10.dp))
        Text("Inspector", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            "Tap a clip on the timeline. Then pick a tool below the timeline to change speed, volume, look, text or export.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        val clip = state.selectedClip
        if (clip != null) {
            StudioCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                Text("Selected clip", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(clip.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${clip.kind.name.lowercase().replaceFirstChar { it.uppercase() }} · ${formatClock(Micros(clip.timelineDurationMicros))} on timeline · starts ${formatClock(Micros(clip.timelineStartMicros))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Text(
                "No clip selected.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Draws a text clip in the Compose fallback preview with the same font, size, colour, outline,
 * box and position as the GPU compositor and the export.
 */
private fun DrawScope.drawStyledText(text: String, spec: TextStyleSpec, alpha: Float, canvasSize: Size, measurer: TextMeasurer) {
    if (text.isBlank() || canvasSize.width <= 0f || canvasSize.height <= 0f) return
    val basePx = minOf(canvasSize.width, canvasSize.height) * 0.085f * spec.scale.coerceIn(TextStyleSpec.MIN_SCALE, TextStyleSpec.MAX_SCALE)
    val fontFamily = when (spec.font) {
        TextFont.SANS -> FontFamily.SansSerif
        TextFont.DISPLAY -> FontFamily.SansSerif
        TextFont.SERIF -> FontFamily.Serif
        TextFont.MONO -> FontFamily.Monospace
    }
    val weight = if (spec.font == TextFont.DISPLAY || spec.bold) FontWeight.Black else FontWeight.Normal
    val baseStyle = TextStyle(
        color = Color(spec.colorArgb),
        fontSize = (basePx / density).sp,
        fontWeight = weight,
        fontStyle = if (spec.italic) FontStyle.Italic else FontStyle.Normal,
        fontFamily = fontFamily,
        textAlign = TextAlign.Center,
    )
    val constraints = Constraints(maxWidth = (canvasSize.width * 0.9f).toInt().coerceAtLeast(1))
    val layout = measurer.measure(AnnotatedString(text), style = baseStyle, constraints = constraints)
    val centerX = spec.posX.coerceIn(0f, 1f) * canvasSize.width
    val centerY = spec.posY.coerceIn(0f, 1f) * canvasSize.height
    val left = (centerX - layout.size.width / 2f).coerceIn(2f, (canvasSize.width - layout.size.width - 2f).coerceAtLeast(2f))
    val top = (centerY - layout.size.height / 2f).coerceIn(2f, (canvasSize.height - layout.size.height - 2f).coerceAtLeast(2f))
    if (spec.bgArgb != 0L) {
        val pad = basePx * 0.22f
        drawRoundRect(
            color = Color(spec.bgArgb),
            topLeft = Offset(left - pad, top - pad * 0.4f),
            size = Size(layout.size.width + pad * 2f, layout.size.height + pad * 0.8f),
            cornerRadius = CornerRadius(basePx * 0.18f, basePx * 0.18f),
        )
    }
    if (spec.strokeWidth > 0f) {
        val outline = measurer.measure(
            AnnotatedString(text),
            style = baseStyle.copy(
                color = Color(spec.strokeArgb),
                drawStyle = Stroke(width = basePx * spec.strokeWidth.coerceIn(0f, TextStyleSpec.MAX_STROKE)),
            ),
            constraints = constraints,
        )
        drawText(outline, topLeft = Offset(left, top), alpha = alpha)
    }
    drawText(layout, topLeft = Offset(left, top), alpha = alpha)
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
                        ClipKind.TEXT -> drawStyledText(clip.text.orEmpty(), clip.textStyle, alpha, size, measurer)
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
                        AnnotatedString("Tap Media to add videos or photos"),
                        style = TextStyle(color = Color(0xFF8A94A6), fontSize = 14.sp),
                    )
                    drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, (size.height - layout.size.height) / 2f))
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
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
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GlyphButton("◀", onClick = { viewModel.stepFrame(-1) }, glyphSize = 14)
            GradientButton(
                text = if (state.playing) "Pause" else "Play",
                glyph = if (state.playing) null else "▶",
                onClick = { viewModel.togglePlay() },
                compact = true,
            )
            GlyphButton("▶", onClick = { viewModel.stepFrame(1) }, glyphSize = 14)
            Spacer(Modifier.weight(1f))
            Text(
                formatClock(Micros(state.playheadMicros)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "/ ${formatClock(Micros(state.durationMicros))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}

@Composable
private fun TimelineArea(state: EditorUiState, viewModel: StudioViewModel, modifier: Modifier) {
    var pixelsPerSecond by rememberSaveable { mutableFloatStateOf(70f) }
    val scroll = rememberScrollState()
    val verticalScroll = rememberScrollState()
    val project = state.project
    val totalSeconds = maxOf(project.durationMicros / 1_000_000f, 8f) + 2f
    // Long videos (for example 35 minutes) at 70 dp per second would be wider than the largest
    // size Compose can lay out, and the app closed with "Can't represent a size in Constraints".
    // The zoom is capped so the timeline always stays inside that limit.
    val maxPps = (MAX_TIMELINE_WIDTH_DP / totalSeconds).coerceAtLeast(0.05f)
    val minPps = minOf(1f, maxPps)
    val pps = pixelsPerSecond.coerceIn(minPps, maxPps)
    val contentWidth: Dp = (totalSeconds * pps).dp
    val laneHeight = RULER_HEIGHT + TRACK_HEIGHT * project.tracks.size.coerceAtLeast(1)

    Column(modifier.padding(top = 2.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Timeline", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1)
            GlyphButton(
                "⚑",
                onClick = { viewModel.addMarkerAtPlayhead() },
                tint = if (project.markers.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFFFC857),
                size = 32.dp,
                glyphSize = 15,
            )
            TextButton(
                onClick = { viewModel.addTrack(TrackKind.VIDEO) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
            ) { Text("＋ Track", fontSize = 12.sp) }
            GlyphButton("−", onClick = { pixelsPerSecond = (pps - 15f).coerceAtLeast(minPps) }, size = 32.dp, glyphSize = 18)
            GlyphButton("＋", onClick = { pixelsPerSecond = (pps + 15f).coerceAtMost(minOf(320f, maxPps)) }, size = 32.dp, glyphSize = 18)
            TextButton(
                onClick = { viewModel.setPlayhead(0L) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
            ) { Text("Start", fontSize = 12.sp) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(max = TIMELINE_MAX_HEIGHT)
                .verticalScroll(verticalScroll),
        ) {
            Column(Modifier.width(TRACK_HEADER_WIDTH).height(laneHeight)) {
                Spacer(Modifier.height(RULER_HEIGHT))
                project.tracks.forEach { track ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(TRACK_HEIGHT)
                            .padding(2.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp),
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
                    .height(laneHeight)
                    .horizontalScroll(scroll),
            ) {
                Column(Modifier.width(contentWidth)) {
                    Ruler(state, pps, scroll, Modifier.fillMaxWidth().height(RULER_HEIGHT), viewModel)
                    project.tracks.forEach { track ->
                        TrackLane(
                            track = track,
                            state = state,
                            viewModel = viewModel,
                            pixelsPerSecond = pps,
                            modifier = Modifier.fillMaxWidth().height(TRACK_HEIGHT),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Ruler(
    state: EditorUiState,
    pixelsPerSecond: Float,
    scroll: androidx.compose.foundation.ScrollState,
    modifier: Modifier,
    viewModel: StudioViewModel,
) {
    val density = LocalDensity.current.density
    val measurer = rememberTextMeasurer()
    val tickColor = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val playheadColor = StudioPalette.playhead
    val playhead = state.playheadMicros
    val project = state.project
    val viewportPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }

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
        if (secondPx <= 0f) return@Canvas
        val scrollPx = scroll.value.toFloat()
        // Tick steps follow the zoom so long timelines draw few labels and stay readable.
        val steps = intArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 1200, 1800, 3600, 7200)
        val majorStep = steps.firstOrNull { it * pixelsPerSecond >= 48f } ?: 7200
        val minorCandidate = steps.firstOrNull { it * pixelsPerSecond >= 8f } ?: majorStep
        val minorStep = if (majorStep % minorCandidate == 0) minorCandidate else majorStep
        val labelFactor = kotlin.math.ceil(80f / (majorStep * pixelsPerSecond)).toInt().coerceAtLeast(1)
        val labelStep = majorStep * labelFactor
        val firstSecond = (((scrollPx - 120f) / secondPx / minorStep).toInt().coerceAtLeast(0)) * minorStep
        val lastSecond = (((scrollPx + viewportPx + 120f) / secondPx).toInt()) + minorStep
        var second = firstSecond
        while (second <= lastSecond) {
            val x = second * secondPx
            val major = second % majorStep == 0
            if (x >= -4f && x <= size.width + 4f) {
                drawLine(
                    color = tickColor,
                    start = Offset(x, if (major) size.height * 0.35f else size.height * 0.65f),
                    end = Offset(x, size.height),
                    strokeWidth = if (major) 2f else 1f,
                )
                if (second % labelStep == 0) {
                    val label = if (second >= 60) "${second / 60}:${(second % 60).toString().padStart(2, '0')}" else "${second}s"
                    val layout = measurer.measure(AnnotatedString(label), style = TextStyle(color = textColor, fontSize = 9.sp))
                    if (x + layout.size.width < size.width) {
                        drawText(layout, topLeft = Offset(x + 3f, 2f))
                    }
                }
            }
            second += minorStep
        }
        val px = microsToX(playhead, pixelsPerSecond, density)
        drawLine(playheadColor, Offset(px, 0f), Offset(px, size.height), strokeWidth = 3f)
        drawCircle(playheadColor, radius = 4.5f, center = Offset(px, 5f))
        // Yellow marker flags saved with the project.
        state.project.markers.forEach { marker ->
            val mx = microsToX(marker.timeMicros, pixelsPerSecond, density)
            if (mx >= -12f && mx <= size.width + 12f) {
                val flag = androidx.compose.ui.graphics.Path().apply {
                    moveTo(mx, 0f)
                    lineTo(mx + 10f, 0f)
                    lineTo(mx + 5f, 9f)
                    close()
                }
                drawPath(flag, Color(0xFFFFC857))
                drawLine(Color(0xFFFFC857), Offset(mx + 5f, 9f), Offset(mx + 5f, size.height), strokeWidth = 1.5f)
            }
        }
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
                            if (newStart != clip.timelineStartMicros) {
                                // Snap to the start and to the edges of other clips within 10 dp.
                                val tolerance = (SNAP_DISTANCE_DP / pixelsPerSecond * 1_000_000f).toLong()
                                viewModel.moveClip(clip.id, newStart.coerceAtLeast(0L), tolerance)
                            }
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
            val top = 5f
            val boxHeight = (size.height - 10f).coerceAtLeast(1f)
            val thumb: ImageBitmap? = clip.assetId?.let { state.thumbnails[it] }
            val visual = clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.IMAGE
            if (thumb != null && visual && thumb.width > 0 && thumb.height > 0) {
                // Repeat the cached media thumbnail across the clip like a film strip.
                val tileWidth = (boxHeight * thumb.width / thumb.height.toFloat()).coerceAtLeast(14f)
                clipRect(left = x, top = top, right = x + width, bottom = top + boxHeight) {
                    var tileX = x
                    var tiles = 0
                    while (tileX < x + width && tiles < 48) {
                        drawImage(
                            image = thumb,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(thumb.width, thumb.height),
                            dstOffset = IntOffset(tileX.toInt(), top.toInt()),
                            dstSize = IntSize(tileWidth.toInt().coerceAtLeast(1), boxHeight.toInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.Low,
                        )
                        tileX += tileWidth
                        tiles++
                    }
                }
                drawRoundRect(
                    color = color.copy(alpha = if (selected) 0.18f else 0.34f),
                    topLeft = Offset(x, top),
                    size = Size(width, boxHeight),
                    cornerRadius = CornerRadius(8f, 8f),
                )
            } else {
                drawRoundRect(
                    color = color.copy(alpha = if (selected) 0.92f else 0.62f),
                    topLeft = Offset(x, top),
                    size = Size(width, boxHeight),
                    cornerRadius = CornerRadius(8f, 8f),
                )
            }
            if (selected) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(x, top),
                    size = Size(width, boxHeight),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 2.5f),
                )
            }
            // Real waveform peaks from the decoded audio track, resampled to the clip width.
            // Audio clips show the waveform across the lane; video clips show it under the
            // thumbnails so the sound of the video is visible on the timeline.
            val peaks = clip.assetId?.let { state.waveforms[it] }
            val audioClip = clip.kind == ClipKind.AUDIO
            val waveformClip = audioClip || clip.kind == ClipKind.VIDEO
            if (!clip.muted && waveformClip && peaks != null && peaks.isNotEmpty() && width > 28f) {
                val bars = (width / (3.2f * density)).toInt().coerceIn(8, 240)
                val resampled = Waveform.resample(peaks, bars)
                val padX = 4f * density
                val usable = (width - padX * 2f).coerceAtLeast(1f)
                val step = usable / bars
                val barWidth = (step * 0.62f).coerceAtLeast(1f)
                val barTop = if (thumb != null && clip.kind == ClipKind.VIDEO) size.height * 0.5f else 8f
                val bottom = size.height - 8f
                val middle = (barTop + bottom) / 2f
                val maxAmp = ((bottom - barTop) / 2f).coerceAtLeast(1f)
                val barColor = Color.White.copy(alpha = if (audioClip) 0.62f else 0.55f)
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
            if (width > 46f) {
                val layout = measurer.measure(
                    AnnotatedString(clipLabel(clip)),
                    style = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                val chipWidth = minOf(layout.size.width + 10f, (width - 8f).coerceAtLeast(1f))
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.5f),
                    topLeft = Offset(x + 4f, top + 4f),
                    size = Size(chipWidth, layout.size.height + 4f),
                    cornerRadius = CornerRadius(4f, 4f),
                )
                clipRect(left = x + 4f, top = top + 4f, right = x + 4f + chipWidth, bottom = top + 4f + layout.size.height) {
                    drawText(layout, topLeft = Offset(x + 6f, top + 4f))
                }
            }
        }
        val playheadX = microsToX(playhead, pixelsPerSecond, density)
        drawLine(playheadColor, Offset(playheadX, 0f), Offset(playheadX, size.height), strokeWidth = 2.5f)
    }
}

private fun clipLabel(clip: Clip): String {
    val name = clip.name
    val base = when (val speed = clip.speed) {
        is studio.creator.core.model.SpeedSpec.Constant -> "$name · ${speed.rate.toDisplayString()}x"
        is studio.creator.core.model.SpeedSpec.Reverse -> "$name · reverse ${speed.rate.toDisplayString()}x"
        is studio.creator.core.model.SpeedSpec.Hold -> "$name · hold"
        is studio.creator.core.model.SpeedSpec.Ramp -> "$name · ramp"
    }
    return if (clip.muted) "$base · muted" else base
}

/**
 * Context bar shown above the tool dock when a clip is selected. It lists every action that
 * works on the selected clip, so the clip tools are always right below the timeline.
 */
@Composable
private fun ClipActionBar(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip ?: return
    val hasSound = clip.kind == ClipKind.AUDIO || clip.kind == ClipKind.VIDEO
    val visual = clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.IMAGE
    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Selected: ${clip.name} · ${formatClock(Micros(clip.timelineDurationMicros))}" + (if (clip.muted) " · muted" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { viewModel.selectClip(null) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                ) { Text("Deselect", fontSize = 11.sp) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClipChip("✂ Split", StudioAccents.Amber) { viewModel.splitAtPlayhead() }
                ClipChip("Trim", StudioAccents.Teal) { viewModel.setPanel(EditorPanel.CLIP) }
                ClipChip("Speed", StudioAccents.Violet) { viewModel.setPanel(EditorPanel.SPEED) }
                if (hasSound) ClipChip("Volume", StudioAccents.Teal) { viewModel.setPanel(EditorPanel.AUDIO) }
                if (hasSound) ClipChip(if (clip.muted) "Unmute" else "Mute", StudioAccents.Cyan) { viewModel.toggleSelectedMute() }
                if (clip.kind == ClipKind.VIDEO) ClipChip("♪ Extract audio", StudioAccents.Teal) { viewModel.extractAudioFromSelected() }
                if (visual) ClipChip("Look", StudioAccents.Rose) { viewModel.setPanel(EditorPanel.LOOK) }
                if (clip.kind == ClipKind.TEXT) ClipChip("Edit text", StudioAccents.Blue) { viewModel.setPanel(EditorPanel.TEXT) }
                ClipChip("⧉ Duplicate", StudioAccents.Violet) { viewModel.duplicateSelected() }
                ClipChip("✕ Delete", StudioAccents.Rose) { viewModel.deleteSelected() }
            }
        }
    }
}

@Composable
private fun ClipChip(label: String, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.2f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun ToolDock(
    state: EditorUiState,
    viewModel: StudioViewModel,
    onPickVisual: () -> Unit,
    onPickAudio: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, shadowElevation = 10.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockItem("Media", "＋", selected = false, enabled = !state.importing, accent = StudioAccents.Blue, onClick = onPickVisual)
            DockItem("Audio", "♪", selected = false, enabled = !state.importing, accent = StudioAccents.Cyan, onClick = onPickAudio)
            DockItem("Split", "✂", selected = false, accent = StudioAccents.Amber, onClick = { viewModel.splitAtPlayhead() })
            DockItem("Clip", "✎", selected = state.panel == EditorPanel.CLIP, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.CLIP) })
            DockItem("Speed", "»", selected = state.panel == EditorPanel.SPEED, accent = StudioAccents.Violet, onClick = { viewModel.setPanel(EditorPanel.SPEED) })
            DockItem("Volume", "◉", selected = state.panel == EditorPanel.AUDIO, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.AUDIO) })
            DockItem("Look", "◐", selected = state.panel == EditorPanel.LOOK, accent = StudioAccents.Rose, onClick = { viewModel.setPanel(EditorPanel.LOOK) })
            DockItem("Ratio", "▭", selected = state.panel == EditorPanel.RATIO, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.RATIO) })
            DockItem("Text", "T", selected = state.panel == EditorPanel.TEXT, accent = StudioAccents.Blue, onClick = { viewModel.setPanel(EditorPanel.TEXT) })
            DockItem("Color", "■", selected = false, accent = StudioAccents.Teal, onClick = { viewModel.addColorClip() })
            DockItem("Duplicate", "⧉", selected = false, enabled = state.selectedClip != null, accent = StudioAccents.Violet, onClick = { viewModel.duplicateSelected() })
            DockItem("Delete", "✕", selected = false, enabled = state.selectedClip != null, accent = StudioAccents.Rose, onClick = { viewModel.deleteSelected() })
            DockItem("Export", "↓", selected = state.panel == EditorPanel.EXPORT, accent = StudioAccents.Blue, onClick = { viewModel.setPanel(EditorPanel.EXPORT) })
        }
    }
}

@Composable
private fun DockItem(
    label: String,
    glyph: String,
    selected: Boolean,
    enabled: Boolean = true,
    accent: Color = StudioAccents.Blue,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                RoundedCornerShape(14.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconBadge(
            glyph,
            if (enabled) accent else accent.copy(alpha = 0.4f),
            size = 32.dp,
            glyphSize = 13,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            fontSize = 10.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
