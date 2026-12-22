package studio.creator.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.core.model.Micros
import studio.creator.core.model.formatClock
import studio.creator.core.project.ProjectSummary

private enum class ProjectsTab { ACTIVE, TRASH }

@Composable
fun ProjectsScreen(
    projects: List<ProjectSummary>,
    trash: List<ProjectSummary>,
    viewModel: StudioViewModel,
    onNavigate: (MainTab) -> Unit,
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
            StudioTopBar(
                title = "Projects",
                subtitle = "${projects.size} active · ${trash.size} in trash",
                navigation = {
                    Box(Modifier.padding(start = 12.dp)) {
                        IconBadge("▤", StudioAccents.Teal, size = 34.dp, glyphSize = 15)
                    }
                },
                actions = { Spacer(Modifier.width(8.dp)) },
            )
        },
        bottomBar = { StudioBottomBar(MainTab.PROJECTS, onNavigate) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            AdaptivePage(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StudioPill("Active (${projects.size})", selected = tab == ProjectsTab.ACTIVE, onClick = { tab = ProjectsTab.ACTIVE })
                        StudioPill("Trash (${trash.size})", selected = tab == ProjectsTab.TRASH, onClick = { tab = ProjectsTab.TRASH })
                        Spacer(Modifier.weight(1f))
                        if (tab == ProjectsTab.TRASH && trash.isNotEmpty()) {
                            TextButton(onClick = { viewModel.emptyTrash() }) { Text("Empty trash") }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search projects") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                    StudioCard(modifier = Modifier.padding(top = 16.dp)) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            IconBadge(
                                if (tab == ProjectsTab.ACTIVE) "▤" else "✕",
                                StudioAccents.Teal,
                                size = 46.dp,
                                glyphSize = 20,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                when {
                                    query.isNotBlank() -> "No project matches \"${query.trim()}\"."
                                    tab == ProjectsTab.ACTIVE -> "No projects yet"
                                    else -> "Trash is empty"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (tab == ProjectsTab.ACTIVE) "Create a project from Home. It shows up here with its clips and size."
                                else "Deleted projects show up here until you empty the trash.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 270.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filtered, key = { it.id }) { summary ->
                        ProjectGridCard(
                            summary = summary,
                            inTrash = tab == ProjectsTab.TRASH,
                            onOpen = { onOpen(summary.id) },
                            onRestore = { viewModel.restoreProject(summary.id) },
                            onRename = {
                                renameTarget = summary
                                renameText = summary.name
                            },
                            onDuplicate = { viewModel.duplicateProject(summary.id) },
                            onDelete = { deleteTarget = summary },
                        )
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

@Composable
private fun ProjectGridCard(
    summary: ProjectSummary,
    inTrash: Boolean,
    onOpen: () -> Unit,
    onRestore: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    StudioCard(onClick = if (inTrash) null else onOpen, contentPadding = PaddingValues(10.dp)) {
        ProjectThumb(summary)
        Spacer(Modifier.height(8.dp))
        Text(
            summary.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "${summary.clipCount} clips · ${formatClock(Micros(summary.durationMicros))} · ${summary.sizeBytes / 1024} KB · modified ${formatModified(summary.modifiedAtEpochMs)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        if (inTrash) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradientButton(
                    text = "Restore",
                    glyph = "↺",
                    onClick = onRestore,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GradientButton("Open", onClick = onOpen, compact = true, glyph = "▶")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onRename, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Rename", fontSize = 12.sp)
                }
                TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Delete", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDuplicate, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Duplicate", fontSize = 12.sp)
                }
            }
        }
    }
}
