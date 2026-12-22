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

@Composable
private fun AudioPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader("Clip audio", "Volume and fades apply to preview playback and to the MP4 export.", "◉", StudioAccents.Teal)
        if (clip == null) {
            EmptySelectionHint("Select an audio clip, or a video clip with sound, on the timeline.")
            return@Column
        }
        if (clip.kind != ClipKind.AUDIO && clip.kind != ClipKind.VIDEO) {
            EmptySelectionHint("${clip.name} has no sound. Select an audio clip or a video clip.")
            return@Column
        }
        Text("Volume", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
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
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = state.volumeInput,
            onValueChange = viewModel::updateVolumeInput,
            label = { Text("Volume (dB, ${AudioMath.MIN_VOLUME_DB.toInt()} to +${AudioMath.MAX_VOLUME_DB.toInt()})") },
            singleLine = true,
            isError = state.audioError != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = FIELD_SHAPE,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.fadeInInput,
                onValueChange = viewModel::updateFadeInInput,
                label = { Text("Fade in (s)") },
                singleLine = true,
                isError = state.audioError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = state.fadeOutInput,
                onValueChange = viewModel::updateFadeOutInput,
                label = { Text("Fade out (s)") },
                singleLine = true,
                isError = state.audioError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = FIELD_SHAPE,
                modifier = Modifier.weight(1f),
            )
        }
        state.audioError?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        GradientButton(text = "Apply audio", glyph = "✓", onClick = { viewModel.applyClipAudio() }, compact = true)
        Spacer(Modifier.height(8.dp))
        Text(
            "Fades are linear and measured in timeline seconds. Clip length ${formatClock(Micros(clip.timelineDurationMicros))}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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

private fun panelAspectLabel(width: Int, height: Int): String {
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
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        PanelHeader("Add text", "Type your words, then place them on the timeline at the playhead.", "T", StudioAccents.Blue)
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
                Text("Starts at", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    formatClock(Micros(state.playheadMicros)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        GradientButton(
            text = "Add text to timeline",
            glyph = "＋",
            onClick = { viewModel.addTextAtPlayhead() },
            enabled = state.textInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "The new text clip is selected on the Text track. Move the playhead first to choose where the text starts. You can split, move, duplicate or delete the clip like any other clip.",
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
