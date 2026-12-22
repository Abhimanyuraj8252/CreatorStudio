package studio.creator.app.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiProviderPick

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiScriptScreen(
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    onSettings: () -> Unit,
) {
    val script by viewModel.aiScript.collectAsStateWithLifecycle()
    val aiSettings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val pick = AiProviderPick.pick(aiSettings, AiFeature.SCRIPT)
    val clipboard = LocalClipboardManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AI script", fontWeight = FontWeight.SemiBold) },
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
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (pick == null) "No model is ready"
                        else "Using ${pick.provider.name} · ${pick.model}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (pick == null) "Add an AI provider and pick a model for Script in Settings → AI providers."
                        else if (pick.explicit) "Model assigned to the Script tool in Settings."
                        else "Using the provider's default model. You can assign a Script model in Settings.",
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
                value = script.topic,
                onValueChange = viewModel::updateAiScriptTopic,
                label = { Text("Topic") },
                placeholder = { Text("For example: 3 tips to edit faster on your phone") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                enabled = !script.busy,
                isError = script.error != null && script.topic.isBlank(),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = script.durationInput,
                onValueChange = viewModel::updateAiScriptDuration,
                label = { Text("Target length (seconds)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !script.busy,
            )
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = viewModel::generateAiScript,
                    enabled = !script.busy && pick != null && script.topic.isNotBlank(),
                ) { Text(if (script.busy) "Writing…" else if (script.result == null) "Write script" else "Write again") }
                if (script.result != null || script.error != null) {
                    OutlinedButton(onClick = viewModel::clearAiScript, enabled = !script.busy) { Text("Clear") }
                }
            }

            script.status?.let { status ->
                Spacer(Modifier.height(10.dp))
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            script.error?.let { error ->
                Spacer(Modifier.height(10.dp))
                Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }

            script.result?.let { text ->
                Spacer(Modifier.height(14.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(
                                "Script",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("Copy") }
                        }
                        SelectionContainer {
                            Text(text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "The topic and the script go to the provider you picked. Check facts and wording before you publish.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
