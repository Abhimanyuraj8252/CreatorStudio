package studio.creator.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.creator.core.model.formatClock
import studio.creator.core.model.Micros
import studio.creator.core.project.ProjectSummary

private enum class ProjectsTab { ACTIVE, TRASH }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    projects: List<ProjectSummary>,
    trash: List<ProjectSummary>,
    viewModel: StudioViewModel,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    var tab by remember { mutableStateOf(ProjectsTab.ACTIVE) }
    var query by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    val source = if (tab == ProjectsTab.ACTIVE) projects else trash
    val filtered = source.filter { it.name.contains(query.trim(), ignoreCase = true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Projects") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Home") } },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tab == ProjectsTab.ACTIVE) {
                    Button(onClick = { tab = ProjectsTab.ACTIVE }) { Text("Active (${projects.size})") }
                } else {
                    TextButton(onClick = { tab = ProjectsTab.ACTIVE }) { Text("Active (${projects.size})") }
                }
                if (tab == ProjectsTab.TRASH) {
                    Button(onClick = { tab = ProjectsTab.TRASH }) { Text("Trash (${trash.size})") }
                } else {
                    TextButton(onClick = { tab = ProjectsTab.TRASH }) { Text("Trash (${trash.size})") }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search projects") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))

            if (tab == ProjectsTab.TRASH && trash.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { viewModel.emptyTrash() }) { Text("Empty trash") }
                }
            }

            if (filtered.isEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text(
                    if (tab == ProjectsTab.ACTIVE) "No projects match." else "Trash is empty.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    items(filtered, key = { it.id }) { summary ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                ProjectCard(summary = summary, onClick = {
                                    if (tab == ProjectsTab.ACTIVE) onOpen(summary.id)
                                })
                                Text(
                                    "Duration ${formatClock(Micros(summary.durationMicros))} · ${summary.sizeBytes / 1024} KB · modified ${formatModified(summary.modifiedAtEpochMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (tab == ProjectsTab.ACTIVE) {
                                        TextButton(onClick = { onOpen(summary.id) }) { Text("Open") }
                                        TextButton(onClick = {
                                            renameTarget = summary
                                            renameText = summary.name
                                        }) { Text("Rename") }
                                        TextButton(onClick = { viewModel.duplicateProject(summary.id) }) { Text("Duplicate") }
                                        TextButton(onClick = { deleteTarget = summary }) { Text("Delete") }
                                    } else {
                                        TextButton(onClick = { viewModel.restoreProject(summary.id) }) { Text("Restore") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { if (it.length <= 80) renameText = it },
                    label = { Text("Project name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameProject(target.id, renameText)
                        renameTarget = null
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Move to trash?") },
            text = { Text("\"${target.name}\" will move to Trash. You can restore it from the Trash tab.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(target.id)
                    deleteTarget = null
                }) { Text("Move to trash") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}
