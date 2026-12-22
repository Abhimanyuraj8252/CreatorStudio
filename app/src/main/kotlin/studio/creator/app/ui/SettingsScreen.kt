package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.creator.core.model.ai.AiConfigOps
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiProviderCatalog
import studio.creator.core.model.ai.AiProviderConfig
import studio.creator.core.model.ai.AiSettings
import studio.creator.core.project.ProjectSummary

@Composable
fun SettingsScreen(
    projects: List<ProjectSummary>,
    trash: List<ProjectSummary>,
    viewModel: StudioViewModel,
    onNavigate: (MainTab) -> Unit,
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
            StudioTopBar(
                title = "Settings",
                subtitle = "AI providers, storage and app info",
                navigation = {
                    Box(Modifier.padding(start = 12.dp)) {
                        IconBadge("⚙", StudioAccents.Violet, size = 34.dp, glyphSize = 15)
                    }
                },
                actions = { Spacer(Modifier.width(8.dp)) },
            )
        },
        bottomBar = { StudioBottomBar(MainTab.SETTINGS, onNavigate) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        AdaptivePage(Modifier.padding(padding).fillMaxSize(), maxWidth = 860.dp) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                SettingsSection(
                    title = "AI providers & API keys",
                    subtitle = "Add providers, save keys and pick a model for each tool. Keys stay in this app's private storage and are not encrypted.",
                    glyph = "AI",
                    accent = StudioAccents.Violet,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${ai.providers.size} provider${if (ai.providers.size == 1) "" else "s"} added",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            GradientButton(
                                text = "Add provider",
                                glyph = "＋",
                                onClick = { creatingProvider = true },
                                compact = true,
                            )
                        }
                        aiMessage?.let { message ->
                            Spacer(Modifier.height(10.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(10.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { viewModel.clearAiMessage() }) { Text("Dismiss") }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (ai.providers.isEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBadge("✦", StudioAccents.Violet, size = 40.dp, glyphSize = 17)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "No AI provider yet. Tap Add provider and pick one, for example Google Gemini, Groq or OpenRouter.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        ai.providers.forEachIndexed { index, provider ->
                            if (index > 0) Spacer(Modifier.height(10.dp))
                            AiProviderCard(
                                provider = provider,
                                busy = provider.id in aiBusy,
                                onModels = { modelProviderId = provider.id },
                                onEdit = { editingProviderId = provider.id },
                                onToggle = { viewModel.setAiProviderEnabled(provider.id, !provider.enabled) },
                                onDelete = { deletingProvider = provider },
                            )
                        }
                    }
                }

                SettingsSection(
                    title = "Storage",
                    subtitle = "Where projects and exports live on this device.",
                    glyph = "▤",
                    accent = StudioAccents.Teal,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        InfoRow("Projects folder", "App private storage · studio/projects")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("Exports", "Movies/Creator Studio (Android 10+) or the app Movies folder")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("Projects", "${projects.size} active · ${trash.size} in trash · $projectBytes KB of project files")
                        if (trash.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { confirmEmptyTrash = true }) {
                                Text("Empty trash (${trash.size})")
                            }
                        }
                    }
                }

                SettingsSection(
                    title = "Editor",
                    subtitle = "How saving and history work in the editor.",
                    glyph = "✎",
                    accent = StudioAccents.Blue,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        InfoRow("Autosave", "About 0.6 s after each edit, and when the app goes to the background")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("History", "Undo and redo up to 100 steps per project")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("Theme", "Follows the device dark / light setting")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("Privacy", "Projects leave the app only when you export the MP4 or send text to an AI provider you added")
                    }
                }

                SettingsSection(
                    title = "About",
                    subtitle = "Open source. Free forever.",
                    glyph = "ⓘ",
                    accent = StudioAccents.Amber,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        InfoRow("Version", "0.10.0 (build 11)")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("License", "Apache-2.0")
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        InfoRow("Privacy", "No account, no ads, no watermark, no upload")
                    }
                }
            }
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
private fun SettingsSection(
    title: String,
    subtitle: String,
    glyph: String,
    accent: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit,
) {
    Spacer(Modifier.height(18.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(glyph, accent, size = 36.dp, glyphSize = 15)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    StudioCard(containerColor = MaterialTheme.colorScheme.surface, contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
        content()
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
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), shape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(provider.name.take(2).uppercase(), if (provider.enabled) StudioAccents.Violet else StudioAccents.Blue.copy(alpha = 0.5f), size = 38.dp, glyphSize = 13)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    provider.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    provider.baseUrl.ifBlank { "No base URL" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .background(
                        if (provider.enabled) StudioAccents.Teal.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    if (provider.enabled) "Active" else "Disabled",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (provider.enabled) StudioAccents.Teal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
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
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(onClick = onModels, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                Text("Models", fontSize = 13.sp)
            }
            TextButton(onClick = onEdit) { Text("Edit") }
            TextButton(onClick = onToggle) { Text(if (provider.enabled) "Disable" else "Enable") }
            TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
        if (busy) {
            Text("Loading models…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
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
private fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
