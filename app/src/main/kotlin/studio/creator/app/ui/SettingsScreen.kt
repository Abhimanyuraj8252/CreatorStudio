package studio.creator.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.creator.core.model.ai.AiConfigOps
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiProviderCatalog
import studio.creator.core.model.ai.AiProviderConfig
import studio.creator.core.model.ai.AiSettings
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

    val ai by viewModel.aiSettings.collectAsStateWithLifecycle()
    val aiBusy by viewModel.aiBusyIds.collectAsStateWithLifecycle()
    val aiMessage by viewModel.aiMessage.collectAsStateWithLifecycle()
    var creatingProvider by remember { mutableStateOf(false) }
    var editingProviderId by remember { mutableStateOf<String?>(null) }
    var modelProviderId by remember { mutableStateOf<String?>(null) }
    var deletingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }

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
            SectionLabel("AI providers")
            InfoCard {
                Text(
                    "Add one or more AI providers and save several API keys per provider. Keys stay in this app's private storage and are not encrypted. Load the model list live from the provider, search it, and pick a model for each AI tool. When loading models, a key that is rejected, rate-limited or out of quota is skipped and the next key is tried automatically. AI writing tools that call these models come in a later build.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            aiMessage?.let { message ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(message, style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth()) {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { viewModel.clearAiMessage() }) { Text("Dismiss") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (ai.providers.isEmpty()) {
                Text(
                    "No AI provider yet. Tap Add provider and pick one, for example Google Gemini, Groq or OpenRouter.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            ai.providers.forEach { provider ->
                AiProviderCard(
                    provider = provider,
                    busy = provider.id in aiBusy,
                    onModels = { modelProviderId = provider.id },
                    onEdit = { editingProviderId = provider.id },
                    onToggle = { viewModel.setAiProviderEnabled(provider.id, !provider.enabled) },
                    onDelete = { deletingProvider = provider },
                )
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(onClick = { creatingProvider = true }) { Text("Add provider") }
            Spacer(Modifier.height(18.dp))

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

            SectionLabel("About")
            InfoCard {
                InfoRow("Version", "0.7.0 (build 8)")
                InfoRow("License", "Apache-2.0")
                InfoRow("Privacy", "No account, no ads, no watermark, no upload")
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (creatingProvider || editingProviderId != null) {
        val editing = editingProviderId?.let { id -> ai.providers.firstOrNull { it.id == id } }
        AiProviderDialog(
            initial = editing,
            existing = ai,
            onDismiss = {
                creatingProvider = false
                editingProviderId = null
            },
            onSave = { provider ->
                viewModel.saveAiProvider(provider)
                creatingProvider = false
                editingProviderId = null
            },
        )
    }

    modelProviderId?.let { id ->
        val provider = ai.providers.firstOrNull { it.id == id }
        if (provider == null) {
            modelProviderId = null
        } else {
            AiModelDialog(
                provider = provider,
                busy = provider.id in aiBusy,
                onRefresh = { viewModel.refreshAiModels(provider.id) },
                onPick = { feature, model -> viewModel.assignAiModel(provider.id, feature, model) },
                onDismiss = { modelProviderId = null },
            )
        }
    }

    deletingProvider?.let { provider ->
        AlertDialog(
            onDismissRequest = { deletingProvider = null },
            title = { Text("Delete provider?") },
            text = { Text("\"${provider.name}\" and its saved API keys will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteAiProvider(provider.id)
                    deletingProvider = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletingProvider = null }) { Text("Cancel") } },
        )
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
private fun AiProviderCard(
    provider: AiProviderConfig,
    busy: Boolean,
    onModels: () -> Unit,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(
                provider.name + if (provider.enabled) "" else " (disabled)",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                provider.baseUrl.ifBlank { "No base URL" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Keys: ${provider.keys.size} (first ${provider.keyHint}) · Default model: ${provider.selectedModel.ifBlank { "none" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val perTool = AiFeature.entries.filter { it != AiFeature.DEFAULT }.mapNotNull { feature ->
                provider.featureModels[feature.name]?.takeIf { it.isNotBlank() }?.let { "${feature.label}: $it" }
            }
            if (perTool.isNotEmpty()) {
                Text(
                    perTool.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (provider.knownModels.isEmpty()) "Models: not loaded yet"
                else "Models: ${provider.knownModels.size} loaded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Button(onClick = onModels) { Text("Models") }
                Spacer(Modifier.padding(start = 4.dp))
                TextButton(onClick = onEdit) { Text("Edit") }
                TextButton(onClick = onToggle) { Text(if (provider.enabled) "Disable" else "Enable") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
            if (busy) {
                Text("Loading models…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

@Composable
private fun AiProviderDialog(
    initial: AiProviderConfig?,
    existing: AiSettings,
    onDismiss: () -> Unit,
    onSave: (AiProviderConfig) -> Unit,
) {
    val startPreset = AiProviderCatalog.preset(initial?.presetId ?: "gemini")
    var presetId by remember { mutableStateOf(initial?.presetId ?: startPreset.id) }
    var category by remember { mutableStateOf(startPreset.category) }
    var name by remember { mutableStateOf(initial?.name ?: startPreset.name) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: startPreset.baseUrl) }
    var style by remember { mutableStateOf(initial?.style ?: startPreset.style) }
    var keysText by remember { mutableStateOf(initial?.keys?.joinToString("\n").orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var showKeys by remember { mutableStateOf(initial == null || initial.keys.isEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add AI provider" else "Edit provider") },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text("Category", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AiProviderCatalog.categories.forEach { item ->
                        if (item == category) {
                            Button(onClick = { category = item }) { Text(item) }
                        } else {
                            TextButton(onClick = { category = item }) { Text(item) }
                        }
                        Spacer(Modifier.padding(start = 2.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AiProviderCatalog.presetsIn(category).forEach { preset ->
                        if (preset.id == presetId) {
                            Button(onClick = { }) { Text(preset.name) }
                        } else {
                            OutlinedButton(onClick = {
                                presetId = preset.id
                                name = preset.name
                                baseUrl = preset.baseUrl
                                style = preset.style
                                error = null
                            }) { Text(preset.name) }
                        }
                        Spacer(Modifier.padding(start = 4.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    AiProviderCatalog.preset(presetId).note + " API type: " + style.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { if (it.length <= 200) baseUrl = it.trim() },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "API keys · one per line · tried in order",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showKeys) {
                    OutlinedTextField(
                        value = keysText,
                        onValueChange = { keysText = it.take(8000) },
                        label = { Text(if (AiConfigOps.isLocalUrl(baseUrl)) "API keys (optional for local)" else "API keys") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    OutlinedButton(onClick = { showKeys = true }) { Text("Change keys (${initial?.keys?.size ?: 0} saved)") }
                }
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val keys = keysText.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                val savedKeys = if (initial != null && !showKeys) initial.keys else keys
                val base = initial ?: AiProviderConfig(id = AiConfigOps.createId(existing, name), name = name.trim())
                val config = base.copy(
                    presetId = presetId,
                    name = name.trim(),
                    baseUrl = baseUrl.trim(),
                    style = style,
                    keys = savedKeys,
                )
                val problem = AiConfigOps.validate(config)
                if (problem != null) error = problem else onSave(config)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AiModelDialog(
    provider: AiProviderConfig,
    busy: Boolean,
    onRefresh: () -> Unit,
    onPick: (AiFeature, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var feature by remember { mutableStateOf(AiFeature.DEFAULT) }
    val filtered = provider.knownModels.filter { it.contains(query.trim(), ignoreCase = true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(provider.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.heightIn(max = 480.dp)) {
                Text("Pick the tool, then pick its model", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AiFeature.entries.forEach { item ->
                        if (item == feature) {
                            Button(onClick = { feature = item }) { Text(item.label) }
                        } else {
                            OutlinedButton(onClick = { feature = item }) { Text(item.label) }
                        }
                        Spacer(Modifier.padding(start = 4.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Current ${feature.label} model: " + provider.modelFor(feature).ifBlank { "none" },
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onRefresh, enabled = !busy) {
                    Text(if (busy) "Loading models…" else "Load models from provider")
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search models") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                if (provider.knownModels.isEmpty()) {
                    Text(
                        "No models loaded yet. Tap Load models from provider. Keys are tried in order until one works.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (filtered.isEmpty()) {
                    Text("No model matches \"${query.trim()}\".", style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        filtered.forEach { model ->
                            val selected = provider.modelFor(feature) == model
                            TextButton(
                                onClick = { onPick(feature, model) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    (if (selected) "✓ " else "") + model,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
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
