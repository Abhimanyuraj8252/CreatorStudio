package studio.creator.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiProviderPick

private val aiToolModes = listOf(AiFeature.SCRIPT, AiFeature.CAPTIONS, AiFeature.AUTO_EDIT)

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiToolsScreen(
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    onSettings: () -> Unit,
) {
    val tool by viewModel.aiTool.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val pick = AiProviderPick.pick(aiSettings, tool.mode)
    val clipboard = LocalClipboardManager.current
    val selectedProjectId = tool.targetProjectId ?: projects.firstOrNull()?.id

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI tools", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                aiToolModes.forEach { mode ->
                    FilterChip(
                        selected = tool.mode == mode,
                        onClick = { viewModel.setAiToolMode(mode) },
                        label = { Text(mode.label) },
                        enabled = !tool.busy && !tool.applying,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (pick == null) "No model is ready for ${tool.mode.label}"
                        else "Using ${pick.provider.name} · ${pick.model}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (pick == null) "Add an AI provider and pick a model for ${tool.mode.label} in Settings → AI providers."
                        else if (pick.explicit) "Model assigned to the ${tool.mode.label} tool in Settings."
                        else "Using the provider's default model. You can assign a ${tool.mode.label} model in Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (pick == null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onSettings) { Text("Open Settings") }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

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
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = tool.durationInput,
                onValueChange = viewModel::updateAiToolDuration,
                label = { Text(durationLabel(tool.mode)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !tool.busy,
            )
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = viewModel::generateAiTool,
                    enabled = !tool.busy && pick != null && tool.input.isNotBlank(),
                ) { Text(actionLabel(tool.mode, tool.busy, tool.result != null)) }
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

            tool.result?.let { text ->
                Spacer(Modifier.height(14.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${tool.mode.label} result",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Copy") }
                        }
                        if (tool.parsedLabel.isNotBlank()) {
                            Text(
                                tool.parsedLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        SelectionContainer {
                            Text(text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            if (tool.result != null) {
                Spacer(Modifier.height(14.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Apply to a project", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (tool.mode == AiFeature.AUTO_EDIT) "Cuts video clips at the beat boundaries and adds text clips. Save a copy first if you want to keep the old cut."
                            else "Adds each line as a timed text clip on a text track. An existing project is not changed until you tap the button.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (projects.isEmpty()) {
                            Text(
                                "No projects yet. Create a project on the home screen first.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                projects.take(8).forEach { summary ->
                                    FilterChip(
                                        selected = summary.id == selectedProjectId,
                                        onClick = { viewModel.selectAiToolProject(summary.id) },
                                        label = { Text(summary.name.take(18)) },
                                        enabled = !tool.applying,
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = viewModel::applyAiToolResult,
                                enabled = !tool.applying && selectedProjectId != null && tool.parsedCount > 0,
                            ) { Text(if (tool.applying) "Applying…" else applyLabel(tool.mode)) }
                        }
                        tool.applyMessage?.let { message ->
                            Spacer(Modifier.height(8.dp))
                            Text(message, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                "Your input goes to the provider you picked. Check facts, captions and wording before you publish.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
