package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.core.model.AudioMath
import studio.creator.core.model.Clip
import studio.creator.core.model.ClipKind
import studio.creator.core.model.ColorLooks
import studio.creator.core.model.ExportPlanner
import studio.creator.core.model.LookPreset
import studio.creator.core.model.Micros
import studio.creator.core.model.RateParseResult
import studio.creator.core.model.SpeedSpec
import studio.creator.core.model.TextFont
import studio.creator.core.model.TextStylePreset
import studio.creator.core.model.TextStylePresets
import studio.creator.core.model.TextStyleSpec
import studio.creator.core.model.TimeMaps
import studio.creator.core.model.VideoCodec
import studio.creator.core.model.formatClock
import studio.creator.core.model.parseRate

private val FIELD_SHAPE = RoundedCornerShape(14.dp)

private data class AspectPreset(val label: String, val width: Int, val height: Int)

private val aspectPresets = listOf(
    AspectPreset("9:16", 1080, 1920),
    AspectPreset("16:9", 1920, 1080),
    AspectPreset("1:1", 1080, 1080),
    AspectPreset("4:5", 1080, 1350),
    AspectPreset("3:4", 1080, 1440),
    AspectPreset("4:3", 1440, 1080),
    AspectPreset("21:9", 2520, 1080),
    AspectPreset("9:21", 1080, 2520),
)

@Composable
fun PanelCard(state: EditorUiState, viewModel: StudioViewModel, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
    ) {
        when (state.panel) {
            EditorPanel.SPEED -> SpeedPanel(state, viewModel)
            EditorPanel.AUDIO -> AudioPanel(state, viewModel)
            EditorPanel.LOOK -> LookPanel(state, viewModel)
            EditorPanel.RATIO -> RatioPanel(state, viewModel)
            EditorPanel.TEXT -> TextPanel(state, viewModel)
            EditorPanel.CLIP -> ClipPanel(state, viewModel)
            EditorPanel.EXPORT -> ExportPanel(state, viewModel)
            EditorPanel.NONE -> Unit
        }
    }
}

@Composable
private fun PanelHeader(title: String, subtitle: String, glyph: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(glyph, accent, size = 34.dp, glyphSize = 14)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun EmptySelectionHint(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge("◈", StudioAccents.Blue.copy(alpha = 0.75f), size = 36.dp, glyphSize = 15)
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun describeSpeed(speed: SpeedSpec): String = when (speed) {
    is SpeedSpec.Constant -> "Stored: ${speed.rate.numerator}/${speed.rate.denominator} = ${speed.rate.toDisplayString()}x forward"
    is SpeedSpec.Reverse -> "Stored: ${speed.rate.numerator}/${speed.rate.denominator} = ${speed.rate.toDisplayString()}x reverse"
    is SpeedSpec.Hold -> "Stored: hold (freeze) at source ${formatClock(Micros(speed.sourceOffsetMicros))}"
    is SpeedSpec.Ramp -> "Stored: speed ramp with ${speed.nodes.size} nodes, ${formatClock(Micros(speed.timelineDurationMicros))} long"
}

@Composable
private fun SpeedPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader("Speed", "Slow down, speed up, reverse or freeze the selected clip.", "»", StudioAccents.Violet)
        if (clip == null) {
            EmptySelectionHint("Select a clip on the timeline to change its speed.")
            return@Column
        }
        Text(describeSpeed(clip.speed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text("Quick speeds", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("0.25", "0.5", "1", "2", "4", "10").forEach { preset ->
                StudioPill(
                    text = "${preset}x",
                    selected = state.speedInput.trim() == preset,
                    onClick = { viewModel.applyPresetSpeed(preset) },
                )
            }
            StudioPill(text = "Freeze", selected = false, onClick = { viewModel.applyPresetSpeed("0") })
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.speedInput,
                onValueChange = viewModel::updateSpeedInput,
                label = { Text("Speed (x) or fraction") },
                singleLine = true,
                isError = state.speedError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.speedReverse, onCheckedChange = viewModel::setSpeedReverse)
                Text("Reverse", style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.speedError?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        val prediction = speedPrediction(state.speedInput, state.speedReverse, clip)
        if (prediction != null) {
            Spacer(Modifier.height(4.dp))
            Text(prediction, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(text = "Apply speed", glyph = "✓", onClick = { viewModel.applySpeed() }, compact = true)
            OutlinedButton(onClick = { viewModel.resetSpeed() }, shape = FIELD_SHAPE) { Text("Reset 1x") }
        }

        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                .padding(12.dp),
        ) {
            Column {
                Text("Stretch to duration", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Keeps the source range and changes the rate to fill the new length.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = state.stretchInput,
                        onValueChange = viewModel::updateStretchInput,
                        label = { Text("Target length (s)") },
                        singleLine = true,
                        isError = state.stretchError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = FIELD_SHAPE,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    GradientButton(text = "Stretch", onClick = { viewModel.applyStretch() }, compact = true)
                }
                state.stretchError?.let { error ->
                    Spacer(Modifier.height(4.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Source range: ${formatClock(Micros(clip.sourceDurationMicros))} · timeline length: ${formatClock(Micros(clip.timelineDurationMicros))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun speedPrediction(input: String, reverse: Boolean, clip: Clip): String? = when (val parsed = parseRate(input)) {
    is RateParseResult.Invalid -> null
    RateParseResult.Zero -> "Freeze: keeps the current timeline length (${formatClock(Micros(clip.timelineDurationMicros))})."
    is RateParseResult.Positive -> {
        val duration = TimeMaps.timelineDurationForConstant(clip.sourceDurationMicros, parsed.rate)
        val direction = if (reverse) "reverse" else "forward"
        "Predicted $direction length: ${formatClock(Micros(duration))} (source ${formatClock(Micros(clip.sourceDurationMicros))})"
    }
}

private fun oneDecimal(value: Float): String = String.format(java.util.Locale.US, "%.1f", value)

@Composable
private fun AudioPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader("Volume & fades", "Drag the sliders, then tap Apply. Preview playback and export use the same sound.", "◉", StudioAccents.Teal)
        if (clip == null) {
            EmptySelectionHint("Select an audio clip, or a video clip with sound, on the timeline.")
            return@Column
        }
        if (clip.kind != ClipKind.AUDIO && clip.kind != ClipKind.VIDEO) {
            EmptySelectionHint("${clip.name} has no sound. Select an audio clip or a video clip.")
            return@Column
        }
        val asset = clip.assetId?.let { state.project.findAsset(it) }
        if (clip.muted) {
            Spacer(Modifier.height(2.dp))
            Text(
                "This clip is muted: its sound is skipped in playback and export.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioAccents.Amber,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { viewModel.toggleSelectedMute() }, shape = FIELD_SHAPE) {
                Text(if (clip.muted) "Unmute clip" else "Mute clip")
            }
            if (clip.kind == ClipKind.VIDEO) {
                GradientButton(
                    text = "Extract audio",
                    glyph = "♪",
                    onClick = { viewModel.extractAudioFromSelected() },
                    compact = true,
                    enabled = asset?.hasAudio == true,
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        val volume = state.volumeInput.trim().toFloatOrNull()
            ?.takeIf { it.isFinite() }
            ?.coerceIn(AudioMath.MIN_VOLUME_DB, AudioMath.MAX_VOLUME_DB)
            ?: clip.volumeDb.coerceIn(AudioMath.MIN_VOLUME_DB, AudioMath.MAX_VOLUME_DB)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Volume", style = MaterialTheme.typography.labelLarge)
            Text("${oneDecimal(volume)} dB", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = volume,
            onValueChange = { viewModel.updateVolumeInput(oneDecimal(it)) },
            valueRange = AudioMath.MIN_VOLUME_DB..AudioMath.MAX_VOLUME_DB,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("0", "-3", "-6", "-12", "-24").forEach { preset ->
                StudioPill(
                    text = "$preset dB",
                    selected = state.volumeInput.trim() == preset,
                    onClick = { viewModel.updateVolumeInput(preset) },
                )
            }
        }

        val maxFade = (clip.timelineDurationMicros / 1_000_000f / 2f).coerceIn(0.1f, 5f)
        val fadeIn = state.fadeInInput.trim().toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, maxFade)
            ?: (clip.fadeInMicros / 1_000_000f).toFloat().coerceIn(0f, maxFade)
        val fadeOut = state.fadeOutInput.trim().toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, maxFade)
            ?: (clip.fadeOutMicros / 1_000_000f).toFloat().coerceIn(0f, maxFade)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Fade in", style = MaterialTheme.typography.labelLarge)
            Text("${oneDecimal(fadeIn)} s", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = fadeIn,
            onValueChange = { viewModel.updateFadeInInput(oneDecimal(it)) },
            valueRange = 0f..maxFade,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Fade out", style = MaterialTheme.typography.labelLarge)
            Text("${oneDecimal(fadeOut)} s", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = fadeOut,
            onValueChange = { viewModel.updateFadeOutInput(oneDecimal(it)) },
            valueRange = 0f..maxFade,
            modifier = Modifier.fillMaxWidth(),
        )
        state.audioError?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(text = "Apply audio", glyph = "✓", onClick = { viewModel.applyClipAudio() }, compact = true)
            Text(
                "Clip length ${formatClock(Micros(clip.timelineDurationMicros))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun lookLabel(preset: LookPreset): String = when (preset) {
    LookPreset.NONE -> "None"
    LookPreset.VIVID -> "Vivid"
    LookPreset.WARM -> "Warm"
    LookPreset.COOL -> "Cool"
    LookPreset.MONO -> "Mono"
    LookPreset.FILM -> "Film"
    LookPreset.FADE -> "Fade"
}

private fun twoDecimals(value: Float): String = String.format(java.util.Locale.US, "%.2f", value)

@Composable
private fun LookPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader("Look & filters", "Presets and sliders change the GPU preview and the exported MP4. The original file is not changed.", "◐", StudioAccents.Rose)
        if (clip == null) {
            EmptySelectionHint("Select a photo or video clip on the timeline.")
            return@Column
        }
        if (clip.kind != ClipKind.VIDEO && clip.kind != ClipKind.IMAGE) {
            EmptySelectionHint("${clip.name} has no picture. Select a photo or video clip.")
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LookPreset.entries.forEach { preset ->
                StudioPill(
                    text = lookLabel(preset),
                    selected = state.lookPreset == preset,
                    onClick = { viewModel.setLookPreset(preset) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LookSlider("Brightness", state.lookBrightness, ColorLooks.MIN_BRIGHTNESS, ColorLooks.MAX_BRIGHTNESS, viewModel::updateLookBrightness)
        LookSlider("Contrast", state.lookContrast, ColorLooks.MIN_CONTRAST, ColorLooks.MAX_CONTRAST, viewModel::updateLookContrast)
        LookSlider("Saturation", state.lookSaturation, ColorLooks.MIN_SATURATION, ColorLooks.MAX_SATURATION, viewModel::updateLookSaturation)
        LookSlider("Warmth", state.lookWarmth, ColorLooks.MIN_WARMTH, ColorLooks.MAX_WARMTH, viewModel::updateLookWarmth)
        state.lookError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(text = "Apply look", glyph = "✓", onClick = { viewModel.applyClipLook() }, compact = true)
            OutlinedButton(onClick = { viewModel.resetLookInputs() }, shape = FIELD_SHAPE) { Text("Reset sliders") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Stored: ${lookLabel(clip.look)} · brightness ${twoDecimals(clip.brightness)} · contrast ${twoDecimals(clip.contrast)} · saturation ${twoDecimals(clip.saturation)} · warmth ${twoDecimals(clip.warmth)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LookSlider(label: String, value: Float, min: Float, max: Float, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(twoDecimals(value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onChange,
            valueRange = min..max,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RatioPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val canvas = state.project.canvas
    val currentRatio = canvas.width.toFloat() / canvas.height.toFloat()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader("Aspect ratio", "Change the canvas shape for the preview and the export. Clips are not cut or deleted.", "▭", StudioAccents.Teal)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge("▭", StudioAccents.Teal, size = 30.dp, glyphSize = 12)
            Spacer(Modifier.width(8.dp))
            Text(
                "Current: ${canvas.width} × ${canvas.height} · ${panelAspectLabel(canvas.width, canvas.height)} · ${canvas.fps.toDisplayString()} fps",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        val autoShape = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(autoShape)
                .background(StudioAccents.Teal.copy(alpha = 0.14f))
                .clickable { viewModel.applyCanvasFromMedia() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge("⤢", StudioAccents.Teal, size = 32.dp, glyphSize = 13)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Auto · match media", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Fit the canvas to the shape of the selected video or photo (or the first one).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        AdaptiveGrid(items = aspectPresets, minCellWidth = 84.dp, spacing = 8.dp, maxColumns = 4) { preset, cell ->
            val selected = kotlin.math.abs(currentRatio - preset.width.toFloat() / preset.height.toFloat()) < 0.01f
            val shape = RoundedCornerShape(16.dp)
            val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            val background = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            Column(
                cell
                    .clip(shape)
                    .background(background)
                    .border(if (selected) 2.dp else 1.dp, border, shape)
                    .clickable { viewModel.applyCanvasPreset(preset.width, preset.height) }
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(34.dp), contentAlignment = Alignment.Center) {
                    val ratio = preset.width.toFloat() / preset.height.toFloat()
                    val boxWidth = if (ratio >= 1f) (30f * ratio).coerceAtMost(46f).dp else 30.dp
                    val boxHeight = if (ratio >= 1f) 30.dp else (30f / ratio).coerceAtMost(46f).dp
                    Box(
                        Modifier
                            .width(boxWidth)
                            .height(boxHeight)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            ),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    preset.label,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    "${preset.width}×${preset.height}",
                    fontSize = 9.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "9:16 for Reels and Shorts · 16:9 for YouTube · 1:1 for feed posts. The export size follows the new ratio. You can undo the change with ↶.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

fun panelAspectLabel(width: Int, height: Int): String {
    val ratio = width.toFloat() / height.toFloat()
    val known = listOf(
        "9:16" to 9f / 16f, "16:9" to 16f / 9f, "1:1" to 1f, "4:5" to 4f / 5f, "5:4" to 5f / 4f,
        "4:3" to 4f / 3f, "3:4" to 3f / 4f, "21:9" to 21f / 9f, "9:21" to 9f / 21f, "3:2" to 1.5f, "2:3" to 2f / 3f,
    )
    return known.firstOrNull { (_, value) -> kotlin.math.abs(value - ratio) < 0.02f }?.first
        ?: String.format(java.util.Locale.US, "%.2f:1", ratio)
}

@Composable
private fun TextPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val selectedText = state.selectedClip?.takeIf { it.kind == ClipKind.TEXT }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader(
            if (selectedText != null) "Edit text" else "Add text",
            if (selectedText != null) "Change the words or the style of the selected text clip."
            else "Write your words, pick a style, then add them at the playhead.",
            "T",
            StudioAccents.Blue,
        )
        if (selectedText != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(FIELD_SHAPE)
                    .background(StudioAccents.Blue.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge("T", StudioAccents.Blue, size = 26.dp, glyphSize = 12)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Editing the selected text clip. Tap \"Add as new\" to make a second clip instead.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = state.textInput,
            onValueChange = viewModel::updateTextInput,
            label = { Text("Your text") },
            placeholder = { Text("For example: 3 tips to edit faster") },
            minLines = 3,
            maxLines = 6,
            shape = FIELD_SHAPE,
            modifier = Modifier.fillMaxWidth(),
        )
        state.textError?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(12.dp))
        Text("Style", style = MaterialTheme.typography.labelLarge)
        Text("Tap a preset, then fine-tune it below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        AdaptiveGrid(items = TextStylePresets.all, minCellWidth = 96.dp, spacing = 8.dp, maxColumns = 4) { preset, cell ->
            TextStylePresetCard(
                preset = preset,
                selected = state.textPresetName == preset.name,
                modifier = cell,
                onClick = { viewModel.applyTextPreset(preset.name) },
            )
        }

        Spacer(Modifier.height(12.dp))
        Text("Font", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TextFont.entries.forEach { font ->
                StudioPill(text = font.label, selected = state.textFont == font, onClick = { viewModel.setTextFont(font) })
            }
            StudioPill(text = "Bold", selected = state.textBold, onClick = { viewModel.toggleTextBold() })
            StudioPill(text = "Italic", selected = state.textItalic, onClick = { viewModel.toggleTextItalic() })
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Size", style = MaterialTheme.typography.labelLarge)
            Text("${twoDecimals(state.textScale)}×", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = state.textScale.coerceIn(TextStyleSpec.MIN_SCALE, TextStyleSpec.MAX_SCALE),
            onValueChange = viewModel::setTextScale,
            valueRange = TextStyleSpec.MIN_SCALE..TextStyleSpec.MAX_SCALE,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(4.dp))
        Text("Colour", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextStylePresets.colors.forEach { argb ->
                val selected = state.textColorArgb == argb
                val circle = RoundedCornerShape(50)
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(circle)
                        .background(Color(argb))
                        .border(
                            if (selected) 3.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            circle,
                        )
                        .clickable { viewModel.setTextColor(argb) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("Position", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioPill(text = "Top", selected = state.textPosY < 0.35f, onClick = { viewModel.setTextPosY(0.2f) })
            StudioPill(text = "Middle", selected = state.textPosY in 0.35f..0.65f, onClick = { viewModel.setTextPosY(0.5f) })
            StudioPill(text = "Bottom", selected = state.textPosY > 0.65f, onClick = { viewModel.setTextPosY(0.82f) })
        }

        Spacer(Modifier.height(10.dp))
        Text("Show on screen for", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("1", "2", "3", "5", "10").forEach { seconds ->
                StudioPill(
                    text = "$seconds sec",
                    selected = state.textDurationInput.trim() == seconds,
                    onClick = { viewModel.updateTextDurationInput(seconds) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.textDurationInput,
                onValueChange = viewModel::updateTextDurationInput,
                label = { Text("Duration (seconds)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (selectedText != null) "Clip starts at" else "Starts at",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    formatClock(Micros(selectedText?.timelineStartMicros ?: state.playheadMicros)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (selectedText != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GradientButton(
                    text = "Apply to selected clip",
                    glyph = "✓",
                    onClick = { viewModel.applyTextToSelected() },
                    enabled = state.textInput.isNotBlank() || selectedText.text?.isNotBlank() == true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { viewModel.addTextAtPlayhead() },
                    shape = FIELD_SHAPE,
                    enabled = state.textInput.isNotBlank(),
                ) { Text("Add as new") }
            }
        } else {
            GradientButton(
                text = "Add text to timeline",
                glyph = "＋",
                onClick = { viewModel.addTextAtPlayhead() },
                enabled = state.textInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (selectedText != null) {
                "Apply changes the selected text clip as one undoable edit. To edit another text clip, tap it on the timeline."
            } else {
                "The new text clip is selected and placed on the Text track at the playhead. Style, colour, outline and position are saved with the clip and used in the export."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Tap card for one built-in text style; the sample letters show the real colours and shape. */
@Composable
private fun TextStylePresetCard(
    preset: TextStylePreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val spec = preset.spec
    val family = when (spec.font) {
        TextFont.SANS -> FontFamily.SansSerif
        TextFont.DISPLAY -> FontFamily.SansSerif
        TextFont.SERIF -> FontFamily.Serif
        TextFont.MONO -> FontFamily.Monospace
    }
    val weight = if (spec.font == TextFont.DISPLAY || spec.bold) FontWeight.Black else FontWeight.Normal
    val sample = TextStyle(
        color = Color(spec.colorArgb),
        fontSize = (if (spec.scale > 1.2f) 20 else 16).sp,
        fontWeight = weight,
        fontStyle = if (spec.italic) FontStyle.Italic else FontStyle.Normal,
        fontFamily = family,
        drawStyle = if (spec.strokeWidth > 0f) Stroke(width = 1.8f) else Fill,
    )
    Column(
        modifier
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            )
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(if (spec.bgArgb != 0L) spec.bgArgb else 0xFF0B0F16)),
            contentAlignment = Alignment.Center,
        ) {
            Text("Aa", style = sample, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            preset.name,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Clip panel: trim, mute, extract audio, split, duplicate, delete and marker cleanup. */
@Composable
private fun ClipPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader(
            "Clip",
            "Trim the selected clip, mute its sound, extract the audio of a video, or split, duplicate and delete it.",
            "✎",
            StudioAccents.Teal,
        )
        if (clip == null) {
            EmptySelectionHint("Select a clip on the timeline. Its tools appear here and in the bar above the dock.")
            return@Column
        }
        val asset = clip.assetId?.let { state.project.findAsset(it) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                when (clip.kind) {
                    ClipKind.TEXT -> "T"
                    ClipKind.AUDIO -> "♪"
                    else -> "▶"
                },
                StudioAccents.Teal,
                size = 32.dp,
                glyphSize = 13,
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(clip.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${clip.kind.name.lowercase().replaceFirstChar { it.uppercase() }} · starts ${formatClock(Micros(clip.timelineStartMicros))} · ends ${formatClock(Micros(clip.timelineEndMicros))}" +
                        (if (clip.muted) " · muted" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GradientButton(text = "Split at playhead", glyph = "✂", onClick = { viewModel.splitAtPlayhead() }, compact = true)
            OutlinedButton(onClick = { viewModel.duplicateSelected() }, shape = FIELD_SHAPE) { Text("Duplicate") }
            OutlinedButton(onClick = { viewModel.deleteSelected() }, shape = FIELD_SHAPE) { Text("Delete") }
        }
        Spacer(Modifier.height(10.dp))
        Text("Trim on timeline", style = MaterialTheme.typography.labelLarge)
        Text(
            "Drag the white handles on the clip in the timeline, or type the start and end time here. The source window follows the cut; the other clips do not move.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.trimStartInput,
                onValueChange = viewModel::updateTrimStartInput,
                label = { Text("Start (s)") },
                singleLine = true,
                isError = state.trimError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = state.trimEndInput,
                onValueChange = viewModel::updateTrimEndInput,
                label = { Text("End (s)") },
                singleLine = true,
                isError = state.trimError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            GradientButton(text = "Trim", glyph = "✓", onClick = { viewModel.applyTrim() }, compact = true)
        }
        state.trimError?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(10.dp))
        val hasSound = clip.kind == ClipKind.AUDIO || clip.kind == ClipKind.VIDEO
        if (hasSound) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { viewModel.toggleSelectedMute() }, shape = FIELD_SHAPE) {
                    Text(if (clip.muted) "Unmute clip" else "Mute clip")
                }
                if (clip.kind == ClipKind.VIDEO) {
                    GradientButton(
                        text = "Extract audio",
                        glyph = "♪",
                        onClick = { viewModel.extractAudioFromSelected() },
                        compact = true,
                        enabled = asset?.hasAudio == true,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    clip.kind == ClipKind.VIDEO && asset?.hasAudio != true -> "This video has no audio track."
                    clip.kind == ClipKind.VIDEO -> "Extract audio moves the sound of this video onto its own audio clip on the Audio track, in sync with the video, and mutes the video so the sound plays once. Then edit that audio clip like any audio clip."
                    clip.muted -> "This clip is muted. Its sound is skipped in playback and export."
                    else -> "Use the Volume tool to change gain and fades of this audio clip."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.IMAGE) {
            OutlinedButton(onClick = { viewModel.applyCanvasFromMedia() }, shape = FIELD_SHAPE) { Text("Fit canvas to this clip") }
            Spacer(Modifier.height(8.dp))
        }
        if (state.project.markers.isNotEmpty()) {
            OutlinedButton(onClick = { viewModel.clearMarkers() }, shape = FIELD_SHAPE) { Text("Clear ${state.project.markers.size} markers") }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            "Every action here is one undoable edit. Use ↶ in the top bar to undo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ExportPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val project = state.project
    val settings = state.exportSettings
    val duration = project.durationMicros
    val payload = ExportPlanner.estimatePayloadBytes(duration, settings)
    val total = ExportPlanner.estimateTotalBytes(duration, settings)

    val resolutions = rememberResolutions(project.canvas.width, project.canvas.height)
    val selectedCodec = settings.videoCodec

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader(
            "Export MP4",
            "Timeline ${formatClock(Micros(duration))} · canvas ${project.canvas.width} × ${project.canvas.height} · ${project.canvas.fps.toDisplayString()} fps",
            "↓",
            StudioAccents.Blue,
        )

        Text("Resolution", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            resolutions.forEach { (w, h) ->
                StudioPill(
                    text = "$w × $h",
                    selected = settings.width == w && settings.height == h,
                    onClick = { viewModel.setExportResolution(w, h) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Codec", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StudioPill(
                text = "H.264",
                selected = selectedCodec == VideoCodec.H264,
                onClick = { viewModel.setExportCodec(VideoCodec.H264) },
            )
            StudioPill(
                text = "H.265",
                selected = selectedCodec == VideoCodec.HEVC,
                onClick = { viewModel.setExportCodec(VideoCodec.HEVC) },
            )
            TextButton(onClick = { viewModel.applySmartBitrate() }) { Text("SMART bitrate") }
        }
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.exportBitrateInput,
                onValueChange = viewModel::updateExportBitrate,
                label = { Text("Video kbps") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = state.exportAudioInput,
                onValueChange = viewModel::updateExportAudio,
                label = { Text("Audio kbps") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
        }
        state.exportError?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                .padding(12.dp),
        ) {
            Column {
                Text("Estimated size", style = MaterialTheme.typography.labelLarge)
                Text(
                    ExportPlanner.formatMegabytes(total),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "${ExportPlanner.formatMegabytes(payload)} payload + ${ExportPlanner.formatMegabytes(total - payload)} container overhead",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "MP4 · ${settings.width} × ${settings.height} · ${settings.videoBitrateBps / 1000} kbps video + ${if (settings.includeAudio) "${settings.audioBitrateBps / 1000} kbps audio" else "no audio"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.exportTargetInput,
                onValueChange = viewModel::updateExportTarget,
                label = { Text("Target size (MB)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { viewModel.fitExportToTarget() }, shape = FIELD_SHAPE) { Text("Fit to target") }
        }
        Spacer(Modifier.height(8.dp))
        if (state.exporting) {
            LinearProgressIndicator(progress = { state.exportProgress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(
                state.exportStatus ?: "Exporting…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(
                text = if (state.exporting) "Exporting…" else "Export MP4",
                glyph = if (state.exporting) null else "↓",
                onClick = { viewModel.startExport() },
                enabled = !state.exporting && duration > 0L,
            )
            if (state.exporting) TextButton(onClick = { viewModel.cancelExport() }) { Text("Cancel") }
        }
        state.exportResult?.let { result ->
            Spacer(Modifier.height(6.dp))
            Text(result, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Encodes ${settings.videoCodec.label} video with the OpenGL compositor and ${if (settings.includeAudio) "AAC-LC audio" else "no audio"} into an MP4 file. Android 10+ saves to Movies/Creator Studio.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(StudioAccents.Teal.copy(alpha = 0.12f))
                .padding(12.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge("♪", StudioAccents.Teal, size = 30.dp, glyphSize = 13)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Save audio only (M4A)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Audio-only file with no video. Uses the ${settings.audioBitrateBps / 1000} kbps audio bitrate above, so the file is much smaller than the MP4.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StudioPill(
                        text = "Whole timeline",
                        selected = !state.audioExportClipOnly,
                        onClick = { viewModel.setAudioExportClipOnly(false) },
                    )
                    StudioPill(
                        text = "Selected clip: ${state.selectedClip?.name ?: "none"}",
                        selected = state.audioExportClipOnly,
                        onClick = { viewModel.setAudioExportClipOnly(true) },
                    )
                }
                if (state.audioExporting) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { state.audioExportProgress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text(
                        state.audioExportStatus ?: "Saving audio…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton(
                        text = if (state.audioExporting) "Saving audio…" else "Save audio (.m4a)",
                        glyph = if (state.audioExporting) null else "♪",
                        onClick = { viewModel.startAudioExport() },
                        enabled = !state.audioExporting && !state.exporting && duration > 0L,
                    )
                    if (state.audioExporting) TextButton(onClick = { viewModel.cancelAudioExport() }) { Text("Cancel") }
                }
                state.audioExportError?.let { error ->
                    Spacer(Modifier.height(4.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                state.audioExportResult?.let { result ->
                    Spacer(Modifier.height(4.dp))
                    Text(result, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "A 1-minute mix at 128 kbps is about 1 MB as audio. Android 10+ saves to Music/Creator Studio.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun rememberResolutions(canvasWidth: Int, canvasHeight: Int): List<Pair<Int, Int>> {
    val shortSide = minOf(canvasWidth, canvasHeight)
    return listOf(720, 1080, 1440, 2160).map { target ->
        if (shortSide == target && maxOf(canvasWidth, canvasHeight) <= target * 2) {
            canvasWidth to canvasHeight
        } else {
            val scale = target.toDouble() / shortSide
            val w = ((canvasWidth * scale).toInt() / 2 * 2).coerceAtLeast(2)
            val h = ((canvasHeight * scale).toInt() / 2 * 2).coerceAtLeast(2)
            w to h
        }
    }.distinct()
}
