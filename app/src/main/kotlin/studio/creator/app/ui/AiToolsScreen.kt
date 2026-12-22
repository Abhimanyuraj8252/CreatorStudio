package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiPick
import studio.creator.core.model.ai.AiProviderPick
import studio.creator.core.project.ProjectSummary

private val aiToolModes = listOf(AiFeature.SCRIPT, AiFeature.CAPTIONS, AiFeature.AUTO_EDIT)

private fun modeGlyph(mode: AiFeature): String = when (mode) {
    AiFeature.SCRIPT -> "T"
    AiFeature.CAPTIONS -> "CC"
    AiFeature.AUTO_EDIT -> "AI"
    AiFeature.DEFAULT -> "AI"
}

private fun modeAccent(mode: AiFeature): Color = when (mode) {
    AiFeature.SCRIPT -> StudioAccents.Blue
    AiFeature.CAPTIONS -> StudioAccents.Teal
    AiFeature.AUTO_EDIT -> StudioAccents.Amber
    AiFeature.DEFAULT -> StudioAccents.Violet
}

private fun modeHint(mode: AiFeature): String = when (mode) {
    AiFeature.SCRIPT -> "Hook, body and call to action"
    AiFeature.CAPTIONS -> "Text to timed caption lines"
    AiFeature.AUTO_EDIT -> "Beats, cuts and text hooks"
    AiFeature.DEFAULT -> ""
}

private fun inputLabel(mode: AiFeature): String = when (mode) {
    AiFeature.SCRIPT -> "Topic"
    AiFeature.CAPTIONS -> "Script or text"
    AiFeature.AUTO_EDIT -> "Footage or edit brief"
    AiFeature.DEFAULT -> "Input"
}

private fun inputPlaceholder(mode: AiFeature): String = when (mode) {
    AiFeature.SCRIPT -> "For example: 3 tips to edit faster on your phone"
    AiFeature.CAPTIONS -> "Paste the script or transcript you want as captions"
    AiFeature.AUTO_EDIT -> "For example: 4 travel clips, 30 seconds, energetic style with text hooks"
    AiFeature.DEFAULT -> "Input"
}

private fun durationLabel(mode: AiFeature): String = when (mode) {
    AiFeature.SCRIPT -> "Target length (seconds)"
    AiFeature.CAPTIONS -> "Video length (seconds)"
    AiFeature.AUTO_EDIT -> "Video length (seconds)"
    AiFeature.DEFAULT -> "Length (seconds)"
}

private fun actionLabel(mode: AiFeature, busy: Boolean, hasResult: Boolean): String = when (mode) {
    AiFeature.SCRIPT -> if (busy) "Writing…" else if (hasResult) "Write again" else "Write script"
    AiFeature.CAPTIONS -> if (busy) "Working…" else if (hasResult) "Make again" else "Make captions"
    AiFeature.AUTO_EDIT -> if (busy) "Planning…" else if (hasResult) "Plan again" else "Plan edit"
    AiFeature.DEFAULT -> "Run"
}

private fun applyLabel(mode: AiFeature): String = when (mode) {
    AiFeature.SCRIPT -> "Add lines to project"
    AiFeature.CAPTIONS -> "Add captions to project"
    AiFeature.AUTO_EDIT -> "Apply edit to project"
    AiFeature.DEFAULT -> "Apply"
}

@Composable
fun AiToolsScreen(
    viewModel: StudioViewModel,
    onNavigate: (MainTab) -> Unit,
) {
    val tool by viewModel.aiTool.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val pick = AiProviderPick.pick(aiSettings, tool.mode)
    val clipboard = LocalClipboardManager.current
    val selectedProjectId = tool.targetProjectId ?: projects.firstOrNull()?.id

    Scaffold(
        topBar = {
            StudioTopBar(
                title = "AI Studio",
                subtitle = "Script · Captions · Auto edit",
                navigation = {
                    Box(Modifier.padding(start = 12.dp)) {
                        IconBadge("✦", StudioAccents.Violet, size = 34.dp, glyphSize = 15)
                    }
                },
                actions = {
                    TextButton(onClick = { onNavigate(MainTab.SETTINGS) }) { Text("Providers") }
                    Spacer(Modifier.width(4.dp))
                },
            )
        },
        bottomBar = { StudioBottomBar(MainTab.AI, onNavigate) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
            val wide = maxWidth >= 860.dp
            if (wide) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        ModeSelector(tool, viewModel)
                        Spacer(Modifier.height(12.dp))
                        ProviderCard(pick, tool, onSettings = { onNavigate(MainTab.SETTINGS) })
                        Spacer(Modifier.height(12.dp))
                        InputForm(tool, viewModel, pick)
                        Spacer(Modifier.height(20.dp))
                    }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        ResultArea(tool, viewModel, projects, selectedProjectId, clipboard)
                        Spacer(Modifier.height(20.dp))
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp, bottom = 24.dp),
                ) {
                    ModeSelector(tool, viewModel)
                    Spacer(Modifier.height(12.dp))
                    ProviderCard(pick, tool, onSettings = { onNavigate(MainTab.SETTINGS) })
                    Spacer(Modifier.height(12.dp))
                    InputForm(tool, viewModel, pick)
                    Spacer(Modifier.height(16.dp))
                    ResultArea(tool, viewModel, projects, selectedProjectId, clipboard)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Your input goes to the provider you picked. Check facts, captions and wording before you publish.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeSelector(tool: AiToolState, viewModel: StudioViewModel) {
    AdaptiveGrid(items = aiToolModes, minCellWidth = 140.dp, spacing = 10.dp, maxColumns = 3) { mode, cell ->
        val selected = tool.mode == mode
        val shape = RoundedCornerShape(18.dp)
        val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        val background = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
        else MaterialTheme.colorScheme.surface
        Column(
            cell
                .clip(shape)
                .background(background)
                .border(if (selected) 2.dp else 1.dp, borderColor, shape)
                .clickable(enabled = !tool.busy && !tool.applying) {
                    viewModel.setAiToolMode(mode)
                }
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(modeGlyph(mode), modeAccent(mode), size = 34.dp, glyphSize = 13)
                Spacer(Modifier.width(8.dp))
                Text(mode.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                modeHint(mode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProviderCard(pick: AiPick?, tool: AiToolState, onSettings: () -> Unit) {
    StudioCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge("AI", StudioAccents.Violet, size = 38.dp, glyphSize = 13)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (pick == null) "No model is ready for ${tool.mode.label}"
                    else "Using ${pick.provider.name} · ${pick.model}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (pick == null) "Add an AI provider and pick a model for ${tool.mode.label} in Settings → AI providers."
                    else if (pick.explicit) "Model assigned to the ${tool.mode.label} tool in Settings."
                    else "Using the provider's default model. You can assign a ${tool.mode.label} model in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (pick == null) {
                GradientButton("Set up", onClick = onSettings, compact = true)
            } else {
                TextButton(onClick = onSettings) { Text("Change") }
            }
        }
    }
}

@Composable
private fun InputForm(tool: AiToolState, viewModel: StudioViewModel, pick: AiPick?) {
    StudioCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(modeGlyph(tool.mode), modeAccent(tool.mode), size = 32.dp, glyphSize = 12)
            Spacer(Modifier.width(8.dp))
            Text("${tool.mode.label} brief", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = tool.input,
            onValueChange = viewModel::updateAiToolInput,
            label = { Text(inputLabel(tool.mode)) },
            placeholder = { Text(inputPlaceholder(tool.mode)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 8,
            enabled = !tool.busy,
            isError = tool.error != null && tool.input.isBlank(),
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = tool.durationInput,
            onValueChange = viewModel::updateAiToolDuration,
            label = { Text(durationLabel(tool.mode)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !tool.busy,
            shape = RoundedCornerShape(14.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GradientButton(
                text = actionLabel(tool.mode, tool.busy, tool.result != null),
                glyph = if (tool.busy) null else "✦",
                onClick = viewModel::generateAiTool,
                enabled = !tool.busy && pick != null && tool.input.isNotBlank(),
            )
            if (tool.result != null || tool.error != null) {
                OutlinedButton(onClick = viewModel::clearAiTool, enabled = !tool.busy) { Text("Clear") }
            }
        }
        tool.status?.let { status ->
            Spacer(Modifier.height(10.dp))
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        tool.error?.let { error ->
            Spacer(Modifier.height(10.dp))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ResultArea(
    tool: AiToolState,
    viewModel: StudioViewModel,
    projects: List<ProjectSummary>,
    selectedProjectId: String?,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
) {
    val text = tool.result
    if (text == null) {
        StudioCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(modeGlyph(tool.mode), modeAccent(tool.mode).copy(alpha = 0.7f), size = 44.dp, glyphSize = 18)
                Spacer(Modifier.height(10.dp))
                Text("${tool.mode.label} result", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    when (tool.mode) {
                        AiFeature.CAPTIONS -> "Captions appear here as timed lines. Then add them to a project with one tap."
                        AiFeature.AUTO_EDIT -> "Edit beats appear here as start–end ranges with text. Then apply them as cuts and text clips."
                        else -> "Your script appears here line by line. Then add the lines to a project as timed text clips."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    StudioCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(modeGlyph(tool.mode), modeAccent(tool.mode), size = 32.dp, glyphSize = 12)
            Spacer(Modifier.width(8.dp))
            Text(
                "${tool.mode.label} result",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Copy") }
        }
        if (tool.parsedLabel.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                tool.parsedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        SelectionContainer {
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }

    Spacer(Modifier.height(12.dp))

    StudioCard {
        Text("Apply to a project", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            if (tool.mode == AiFeature.AUTO_EDIT) "Cuts video clips at the beat boundaries and adds text clips. Save a copy first if you want to keep the old cut."
            else "Adds each line as a timed text clip on a text track. An existing project is not changed until you tap the button.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        if (projects.isEmpty()) {
            Text(
                "No projects yet. Create one from the Home tab first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                projects.take(8).forEach { summary ->
                    StudioPill(
                        text = summary.name.take(18),
                        selected = summary.id == selectedProjectId,
                        onClick = { viewModel.selectAiToolProject(summary.id) },
                        enabled = !tool.applying,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            GradientButton(
                text = if (tool.applying) "Applying…" else applyLabel(tool.mode),
                glyph = if (tool.applying) null else "✓",
                onClick = viewModel::applyAiToolResult,
                enabled = !tool.applying && selectedProjectId != null && tool.parsedCount > 0,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        tool.applyMessage?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
