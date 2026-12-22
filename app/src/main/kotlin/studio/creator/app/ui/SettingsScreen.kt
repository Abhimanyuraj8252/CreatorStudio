package studio.creator.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import studio.creator.core.project.ProjectSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    projects: List<ProjectSummary>,
    trash: List<ProjectSummary>,
    viewModel: StudioViewModel,
    onBack: () -> Unit,
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    val projectBytes = (projects.sumOf { it.sizeBytes } + trash.sumOf { it.sizeBytes }) / 1024

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Home") } },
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
            SectionLabel("Storage")
            InfoCard {
                InfoRow("Projects folder", "App private storage · studio/projects")
                InfoRow("Exports", "Movies/Creator Studio (Android 10+) or the app Movies folder")
                InfoRow("Projects", "${projects.size} active · ${trash.size} in trash")
                InfoRow("Project files", "$projectBytes KB")
            }
            if (trash.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirmEmptyTrash = true }) { Text("Empty trash (${trash.size})") }
            }
            Spacer(Modifier.height(18.dp))

            SectionLabel("Editor")
            InfoCard {
                InfoRow("Autosave", "About 0.6 s after each edit, and when the app goes to the background")
                InfoRow("History", "Undo and redo up to 100 steps per project")
                InfoRow("Theme", "Follows the device dark / light setting")
                InfoRow("Warnings", "Projects leave the app only when you export or share the MP4")
            }
            Spacer(Modifier.height(18.dp))

            SectionLabel("AI tools (planned)")
            InfoCard {
                Text(
                    "Not built yet. Planned: several saved AI providers (Gemini, Groq, OpenAI, OpenRouter and any OpenAI-compatible endpoint), API keys stored on the device, the model list downloaded live from each provider with search, a model chosen per tool, and automatic fallback to the next key when one key stops working or reaches its limit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(18.dp))

            SectionLabel("About")
            InfoCard {
                InfoRow("Version", "0.6.0 (build 7)")
                InfoRow("License", "Apache-2.0")
                InfoRow("Privacy", "No account, no ads, no watermark, no upload")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text("Empty trash?") },
            text = { Text("This permanently deletes ${trash.size} project(s) and their private media copies. It cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.emptyTrash()
                    confirmEmptyTrash = false
                }) { Text("Empty trash") }
            },
            dismissButton = { TextButton(onClick = { confirmEmptyTrash = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) { content() }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
