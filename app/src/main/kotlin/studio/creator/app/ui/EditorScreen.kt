package studio.creator.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.core.model.Clip
import studio.creator.core.model.ClipKind
import studio.creator.core.model.Micros
import studio.creator.core.model.TextFont
import studio.creator.core.model.TextStyleSpec
import studio.creator.core.model.TimeMaps
import studio.creator.core.model.formatClock
import studio.creator.core.model.formatTimecode

private val WIDE_EDITOR_MIN_WIDTH = 840.dp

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
                            TimelineArea(state, viewModel, onPickVisual, onPickAudio, Modifier.fillMaxWidth())
                            ContextDock(state, viewModel, onPickVisual, onPickAudio)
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
                        TimelineArea(state, viewModel, onPickVisual, onPickAudio, Modifier.fillMaxWidth())
                        if (state.panel != EditorPanel.NONE) {
                            PanelCard(state, viewModel, Modifier.fillMaxWidth().heightIn(max = 245.dp))
                        }
                        ContextDock(state, viewModel, onPickVisual, onPickAudio)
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
            "Tap a clip on the timeline. Its tools appear below the timeline. Drag the white handles on a selected clip to trim it, or drag the clip to move it.",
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
                "No clip selected. Tap a clip on the timeline to show its tools.",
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
                        AnnotatedString("Tap ＋ Media on the timeline to add videos or photos"),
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

/**
 * Context tool dock, built like the reference editor:
 *  - with no clip selected it shows the main tools (Media, Audio, Text, Color, Ratio, Export)
 *  - with a clip selected it shows only the tools that work on that kind of clip
 *    (video tools for video, audio tools for audio, text tools for text)
 */
@Composable
private fun ContextDock(
    state: EditorUiState,
    viewModel: StudioViewModel,
    onPickVisual: () -> Unit,
    onPickAudio: () -> Unit,
) {
    val clip = state.selectedClip
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, shadowElevation = 10.dp) {
        Column(Modifier.fillMaxWidth()) {
            if (clip != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(clipGlyph(clip.kind), clipAccent(clip.kind), size = 24.dp, glyphSize = 11)
                    Spacer(Modifier.width(7.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            clip.name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${clipKindLabel(clip.kind)} selected · ${formatClock(Micros(clip.timelineDurationMicros))}" +
                                (if (clip.muted) " · muted" else ""),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    TextButton(
                        onClick = { viewModel.selectClip(null) },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Text("Deselect", fontSize = 11.sp) }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (clip == null) {
                    DockItem("Media", "＋", selected = false, enabled = !state.importing, accent = StudioAccents.Blue, onClick = onPickVisual)
                    DockItem("Audio", "♪", selected = false, enabled = !state.importing, accent = StudioAccents.Cyan, onClick = onPickAudio)
                    DockItem("Text", "T", selected = state.panel == EditorPanel.TEXT, accent = StudioAccents.Blue, onClick = { viewModel.setPanel(EditorPanel.TEXT) })
                    DockItem("Color", "■", selected = false, accent = StudioAccents.Violet, onClick = { viewModel.addColorClip() })
                    DockItem("Ratio", "▭", selected = state.panel == EditorPanel.RATIO, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.RATIO) })
                    DockItem("Export", "↓", selected = state.panel == EditorPanel.EXPORT, accent = StudioAccents.Blue, onClick = { viewModel.setPanel(EditorPanel.EXPORT) })
                } else {
                    when (clip.kind) {
                        ClipKind.VIDEO -> {
                            val hasAudio = clip.assetId?.let { state.project.findAsset(it) }?.hasAudio == true
                            DockItem("Split", "✂", selected = false, accent = StudioAccents.Amber, onClick = { viewModel.splitAtPlayhead() })
                            DockItem("Trim", "⇔", selected = state.panel == EditorPanel.CLIP, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.CLIP) })
                            DockItem("Speed", "»", selected = state.panel == EditorPanel.SPEED, accent = StudioAccents.Violet, onClick = { viewModel.setPanel(EditorPanel.SPEED) })
                            DockItem("Volume", "◉", selected = state.panel == EditorPanel.AUDIO, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.AUDIO) })
                            DockItem("Look", "◐", selected = state.panel == EditorPanel.LOOK, accent = StudioAccents.Rose, onClick = { viewModel.setPanel(EditorPanel.LOOK) })
                            DockItem("Extract", "♪", selected = false, enabled = hasAudio, accent = StudioAccents.Cyan, onClick = { viewModel.extractAudioFromSelected() })
                            DockItem("Mute", if (clip.muted) "◌" else "◉", selected = clip.muted, accent = StudioAccents.Cyan, onClick = { viewModel.toggleSelectedMute() })
                            DockItem("Copy", "⧉", selected = false, accent = StudioAccents.Violet, onClick = { viewModel.duplicateSelected() })
                            DockItem("Delete", "✕", selected = false, accent = StudioAccents.Rose, onClick = { viewModel.deleteSelected() })
                        }
                        ClipKind.IMAGE -> {
                            DockItem("Split", "✂", selected = false, accent = StudioAccents.Amber, onClick = { viewModel.splitAtPlayhead() })
                            DockItem("Trim", "⇔", selected = state.panel == EditorPanel.CLIP, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.CLIP) })
                            DockItem("Look", "◐", selected = state.panel == EditorPanel.LOOK, accent = StudioAccents.Rose, onClick = { viewModel.setPanel(EditorPanel.LOOK) })
                            DockItem("Copy", "⧉", selected = false, accent = StudioAccents.Violet, onClick = { viewModel.duplicateSelected() })
                            DockItem("Delete", "✕", selected = false, accent = StudioAccents.Rose, onClick = { viewModel.deleteSelected() })
                        }
                        ClipKind.AUDIO -> {
                            DockItem("Split", "✂", selected = false, accent = StudioAccents.Amber, onClick = { viewModel.splitAtPlayhead() })
                            DockItem("Trim", "⇔", selected = state.panel == EditorPanel.CLIP, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.CLIP) })
                            DockItem("Speed", "»", selected = state.panel == EditorPanel.SPEED, accent = StudioAccents.Violet, onClick = { viewModel.setPanel(EditorPanel.SPEED) })
                            DockItem("Volume", "◉", selected = state.panel == EditorPanel.AUDIO, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.AUDIO) })
                            DockItem("Mute", if (clip.muted) "◌" else "◉", selected = clip.muted, accent = StudioAccents.Cyan, onClick = { viewModel.toggleSelectedMute() })
                            DockItem("Copy", "⧉", selected = false, accent = StudioAccents.Violet, onClick = { viewModel.duplicateSelected() })
                            DockItem("Delete", "✕", selected = false, accent = StudioAccents.Rose, onClick = { viewModel.deleteSelected() })
                        }
                        ClipKind.TEXT -> {
                            DockItem("Edit text", "T", selected = state.panel == EditorPanel.TEXT, accent = StudioAccents.Blue, onClick = { viewModel.setPanel(EditorPanel.TEXT) })
                            DockItem("Split", "✂", selected = false, accent = StudioAccents.Amber, onClick = { viewModel.splitAtPlayhead() })
                            DockItem("Trim", "⇔", selected = state.panel == EditorPanel.CLIP, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.CLIP) })
                            DockItem("Copy", "⧉", selected = false, accent = StudioAccents.Violet, onClick = { viewModel.duplicateSelected() })
                            DockItem("Delete", "✕", selected = false, accent = StudioAccents.Rose, onClick = { viewModel.deleteSelected() })
                        }
                        ClipKind.COLOR -> {
                            DockItem("Split", "✂", selected = false, accent = StudioAccents.Amber, onClick = { viewModel.splitAtPlayhead() })
                            DockItem("Trim", "⇔", selected = state.panel == EditorPanel.CLIP, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.CLIP) })
                            DockItem("Copy", "⧉", selected = false, accent = StudioAccents.Violet, onClick = { viewModel.duplicateSelected() })
                            DockItem("Delete", "✕", selected = false, accent = StudioAccents.Rose, onClick = { viewModel.deleteSelected() })
                        }
                    }
                    DockItem("Media", "＋", selected = false, enabled = !state.importing, accent = StudioAccents.Blue, onClick = onPickVisual)
                    DockItem("Ratio", "▭", selected = state.panel == EditorPanel.RATIO, accent = StudioAccents.Teal, onClick = { viewModel.setPanel(EditorPanel.RATIO) })
                    DockItem("Export", "↓", selected = state.panel == EditorPanel.EXPORT, accent = StudioAccents.Blue, onClick = { viewModel.setPanel(EditorPanel.EXPORT) })
                }
            }
        }
    }
}

private fun clipGlyph(kind: ClipKind): String = when (kind) {
    ClipKind.VIDEO -> "▶"
    ClipKind.IMAGE -> "▣"
    ClipKind.AUDIO -> "♪"
    ClipKind.TEXT -> "T"
    ClipKind.COLOR -> "■"
}

private fun clipAccent(kind: ClipKind): Color = when (kind) {
    ClipKind.VIDEO -> StudioAccents.Blue
    ClipKind.IMAGE -> StudioAccents.Teal
    ClipKind.AUDIO -> StudioAccents.Cyan
    ClipKind.TEXT -> StudioAccents.Violet
    ClipKind.COLOR -> StudioAccents.Amber
}

private fun clipKindLabel(kind: ClipKind): String = when (kind) {
    ClipKind.VIDEO -> "Video clip"
    ClipKind.IMAGE -> "Photo clip"
    ClipKind.AUDIO -> "Audio clip"
    ClipKind.TEXT -> "Text clip"
    ClipKind.COLOR -> "Color clip"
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
