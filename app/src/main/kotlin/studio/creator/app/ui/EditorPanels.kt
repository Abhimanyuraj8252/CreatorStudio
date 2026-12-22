package studio.creator.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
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
            EditorPanel.TEXT -> TextPanel(state, viewModel)
            EditorPanel.EXPORT -> ExportPanel(state, viewModel)
            EditorPanel.NONE -> Unit
        }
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
            .padding(12.dp),
    ) {
        Text("Speed", style = MaterialTheme.typography.titleMedium)
        if (clip == null) {
            Text(
                "Select a clip on the timeline to change its speed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Text(describeSpeed(clip.speed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.speedInput,
                onValueChange = viewModel::updateSpeedInput,
                label = { Text("Speed (x) or fraction") },
                singleLine = true,
                isError = state.speedError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.speedReverse, onCheckedChange = viewModel::setSpeedReverse)
                Text("Reverse")
            }
        }
        state.speedError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        val prediction = speedPrediction(state.speedInput, state.speedReverse, clip)
        if (prediction != null) {
            Text(prediction, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("0.25", "0.5", "1", "1.005", "2", "2.652", "4", "10").forEach { preset ->
                OutlinedButton(
                    onClick = { viewModel.applyPresetSpeed(preset) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) { Text("${preset}x") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { viewModel.applySpeed() }) { Text("Apply speed") }
            TextButton(onClick = { viewModel.resetSpeed() }) { Text("Reset 1x") }
            TextButton(onClick = { viewModel.applyPresetSpeed("0") }) { Text("Freeze") }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Text("Stretch to duration", style = MaterialTheme.typography.labelLarge)
        Text(
            "Keeps the source range and changes the rate to fill the new length.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.stretchInput,
                onValueChange = viewModel::updateStretchInput,
                label = { Text("Target length in seconds") },
                singleLine = true,
                isError = state.stretchError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { viewModel.applyStretch() }) { Text("Stretch") }
        }
        state.stretchError?.let { error ->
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
            .padding(12.dp),
    ) {
        Text("Clip audio", style = MaterialTheme.typography.titleMedium)
        if (clip == null) {
            Text(
                "Select an audio clip, or a video clip with sound, on the timeline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        if (clip.kind != ClipKind.AUDIO && clip.kind != ClipKind.VIDEO) {
            Text(
                "${clip.name} has no sound. Select an audio clip or a video clip.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Text(
            "Volume and fades apply to preview playback and to the MP4 export. Fades are linear and measured in timeline seconds.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.volumeInput,
                onValueChange = viewModel::updateVolumeInput,
                label = { Text("Volume (dB, ${AudioMath.MIN_VOLUME_DB.toInt()} to +${AudioMath.MAX_VOLUME_DB.toInt()})") },
                singleLine = true,
                isError = state.audioError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                listOf("0", "-6", "-12").forEach { preset ->
                    TextButton(
                        onClick = { viewModel.updateVolumeInput(preset) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text("$preset dB") }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.fadeInInput,
                onValueChange = viewModel::updateFadeInInput,
                label = { Text("Fade in (s)") },
                singleLine = true,
                isError = state.audioError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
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
                modifier = Modifier.weight(1f),
            )
        }
        state.audioError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { viewModel.applyClipAudio() }) { Text("Apply audio") }
        Spacer(Modifier.height(4.dp))
        Text(
            "Stored: ${describeSpeed(clip.speed)} · clip length ${formatClock(Micros(clip.timelineDurationMicros))}",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LookPanel(state: EditorUiState, viewModel: StudioViewModel) {
    val clip = state.selectedClip
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Text("Color look and filters", style = MaterialTheme.typography.titleMedium)
        if (clip == null) {
            Text(
                "Select a photo or video clip on the timeline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        if (clip.kind != ClipKind.VIDEO && clip.kind != ClipKind.IMAGE) {
            Text(
                "${clip.name} has no picture. Select a photo or video clip.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Text(
            "Presets and adjustments change the GPU preview and the exported MP4. The original file is not modified.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LookPreset.entries.forEach { preset ->
                FilterChip(
                    selected = state.lookPreset == preset,
                    onClick = { viewModel.setLookPreset(preset) },
                    label = { Text(lookLabel(preset)) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LookSlider("Brightness", state.lookBrightness, ColorLooks.MIN_BRIGHTNESS, ColorLooks.MAX_BRIGHTNESS, viewModel::updateLookBrightness)
        LookSlider("Contrast", state.lookContrast, ColorLooks.MIN_CONTRAST, ColorLooks.MAX_CONTRAST, viewModel::updateLookContrast)
        LookSlider("Saturation", state.lookSaturation, ColorLooks.MIN_SATURATION, ColorLooks.MAX_SATURATION, viewModel::updateLookSaturation)
        LookSlider("Warmth", state.lookWarmth, ColorLooks.MIN_WARMTH, ColorLooks.MAX_WARMTH, viewModel::updateLookWarmth)
        state.lookError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { viewModel.applyClipLook() }) { Text("Apply look") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { viewModel.resetLookInputs() }) { Text("Reset sliders") }
        }
        Spacer(Modifier.height(4.dp))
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
            Text(twoDecimals(value), style = MaterialTheme.typography.bodySmall)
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
private fun TextPanel(state: EditorUiState, viewModel: StudioViewModel) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Text("Text at playhead", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = state.textInput,
            onValueChange = viewModel::updateTextInput,
            label = { Text("Text content") },
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.textDurationInput,
                onValueChange = viewModel::updateTextDurationInput,
                label = { Text("Duration (seconds)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { viewModel.addTextAtPlayhead() }) { Text("Add text") }
        }
        Text(
            "Adds an editable text clip on the Text track at ${formatClock(Micros(state.playheadMicros))}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
            .padding(12.dp),
    ) {
        Text("Export plan", style = MaterialTheme.typography.titleMedium)
        Text(
            "Timeline ${formatClock(Micros(duration))} · canvas ${project.canvas.width} × ${project.canvas.height} · ${project.canvas.fps.toDisplayString()} fps",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            resolutions.forEach { (w, h) ->
                FilterChip(
                    selected = settings.width == w && settings.height == h,
                    onClick = { viewModel.setExportResolution(w, h) },
                    label = { Text("$w × $h") },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Codec", style = MaterialTheme.typography.labelLarge)
            FilterChip(
                selected = selectedCodec == VideoCodec.H264,
                onClick = { viewModel.setExportCodec(VideoCodec.H264) },
                label = { Text("H.264") },
            )
            FilterChip(
                selected = selectedCodec == VideoCodec.HEVC,
                onClick = { viewModel.setExportCodec(VideoCodec.HEVC) },
                label = { Text("H.265") },
            )
            TextButton(onClick = { viewModel.applySmartBitrate() }) { Text("SMART bitrate") }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.exportBitrateInput,
                onValueChange = viewModel::updateExportBitrate,
                label = { Text("Video kbps") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = state.exportAudioInput,
                onValueChange = viewModel::updateExportAudio,
                label = { Text("Audio kbps") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        state.exportError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Estimated size: ${ExportPlanner.formatMegabytes(total)} (${ExportPlanner.formatMegabytes(payload)} payload + ${ExportPlanner.formatMegabytes(total - payload)} container overhead)",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            "Format: MP4 · ${settings.width} × ${settings.height} · ${settings.videoBitrateBps / 1000} kbps video + ${if (settings.includeAudio) "${settings.audioBitrateBps / 1000} kbps audio" else "no audio"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.exportTargetInput,
                onValueChange = viewModel::updateExportTarget,
                label = { Text("Target size (MB)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { viewModel.fitExportToTarget() }) { Text("Fit to target") }
        }
        Spacer(Modifier.height(6.dp))
        if (state.exporting) {
            LinearProgressIndicator(progress = { state.exportProgress }, modifier = Modifier.fillMaxWidth())
            Text(
                state.exportStatus ?: "Exporting…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.startExport() }, enabled = !state.exporting && duration > 0L) { Text("Export MP4") }
            if (state.exporting) TextButton(onClick = { viewModel.cancelExport() }) { Text("Cancel") }
        }
        state.exportResult?.let { result ->
            Text(result, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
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
