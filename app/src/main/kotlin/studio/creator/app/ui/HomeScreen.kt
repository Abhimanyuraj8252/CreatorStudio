package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.creator.core.model.Canvas
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.Rational
import studio.creator.core.project.ProjectSummary
import java.text.DateFormat
import java.util.Date

data class StarterOption(
    val title: String,
    val subtitle: String,
    val kind: ProjectKind,
    val canvas: Canvas,
    val swatch: Color,
)

val starterOptions = listOf(
    StarterOption("Vertical video", "9:16 · 1080 × 1920 · 30 fps", ProjectKind.VIDEO, Canvas(1080, 1920, Rational(30, 1)), Color(0xFF3D7BFF)),
    StarterOption("Widescreen video", "16:9 · 1920 × 1080 · 30 fps", ProjectKind.VIDEO, Canvas(1920, 1080, Rational(30, 1)), Color(0xFF19B5A5)),
    StarterOption("Square post", "1:1 · 1080 × 1080 · 30 fps", ProjectKind.VIDEO, Canvas(1080, 1080, Rational(30, 1)), Color(0xFFFF9F43)),
    StarterOption("Portrait post", "4:5 · 1080 × 1350 · 30 fps", ProjectKind.VIDEO, Canvas(1080, 1350, Rational(30, 1)), Color(0xFFE85D75)),
    StarterOption("Motion graphics", "1:1 · 1080 × 1080 · 60 fps", ProjectKind.MOTION, Canvas(1080, 1080, Rational(60, 1)), Color(0xFF8B6CF6)),
)

fun formatModified(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    projects: List<ProjectSummary>,
    onCreate: (ProjectKind, String, Canvas) -> Unit,
    onOpen: (String) -> Unit,
    onShowProjects: () -> Unit,
    onSettings: () -> Unit,
    onAiScript: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var showFormats by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Creator Studio", fontWeight = FontWeight.SemiBold) },
                actions = { TextButton(onClick = onSettings) { Text("Settings") } },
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
            NewProjectHero(onClick = { showFormats = true })
            Spacer(Modifier.height(20.dp))

            SectionTitle("Tools")
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolTile(
                    title = "Photo editor",
                    subtitle = "Photos · 1080 × 1080",
                    swatch = Color(0xFF19B5A5),
                    onClick = {
                        val index = projects.count { it.kind == ProjectKind.PHOTO } + 1
                        onCreate(ProjectKind.PHOTO, "Photo edit $index", Canvas(1080, 1080, Rational(30, 1)))
                    },
                )
                ToolTile(
                    title = "Audio studio",
                    subtitle = "Audio · 1080 × 1080",
                    swatch = Color(0xFF8B6CF6),
                    onClick = {
                        val index = projects.count { it.kind == ProjectKind.AUDIO } + 1
                        onCreate(ProjectKind.AUDIO, "Audio project $index", Canvas(1080, 1080, Rational(30, 1)))
                    },
                )
                ToolTile(
                    title = "Motion graphics",
                    subtitle = "1:1 · 60 fps",
                    swatch = Color(0xFFFFC857),
                    onClick = {
                        val index = projects.count { it.kind == ProjectKind.MOTION } + 1
                        onCreate(ProjectKind.MOTION, "Motion graphics $index", Canvas(1080, 1080, Rational(60, 1)))
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolTile(
                    title = "AI script",
                    subtitle = "Script from a topic",
                    swatch = Color(0xFF3D7BFF),
                    onClick = onAiScript,
                )
                PlannedTile("Templates", "Ready-made layouts")
                PlannedTile("Auto edit", "Beat-synced cuts")
            }
            Spacer(Modifier.height(22.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Recent projects", modifier = Modifier.weight(1f))
                TextButton(onClick = onShowProjects) { Text("All projects (${projects.size})") }
            }
            if (projects.isEmpty()) {
                Text(
                    "No projects yet. Tap New project to pick a size and start.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                projects.take(4).forEach { summary ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProjectCard(
                            summary = summary,
                            onClick = { onOpen(summary.id) },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { deleteTarget = summary }) { Text("Delete") }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Build 0.8.0: project storage, timeline editing, exact speed and time mapping, keyframes, media import, GPU preview with audio, volume and fades, colour looks, MP4 export, AI provider setup (saved keys per provider, live model list with search, model per tool, automatic next-key retry), and the AI script tool that writes a script from a topic with your chosen provider and model. Projects stay on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showFormats) {
        AlertDialog(
            onDismissRequest = { showFormats = false },
            title = { Text("New project") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Pick a canvas size and frame rate. You can import photos, video and audio right after.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    starterOptions.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val index = projects.count { it.kind == option.kind } + 1
                                    showFormats = false
                                    onCreate(option.kind, "${option.title} $index", option.canvas)
                                }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(width = 34.dp, height = 22.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(option.swatch),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(option.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    option.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFormats = false }) { Text("Cancel") } },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Move to trash?") },
            text = { Text("\"${target.name}\" will move to Trash. You can restore it from All projects → Trash.") },
            confirmButton = {
                TextButton(onClick = {
                    // Deletion moves the project to the repository trash folder; it can be restored there.
                    onDelete(target.id)
                    deleteTarget = null
                }) { Text("Move to trash") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier)
}

@Composable
private fun NewProjectHero(onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(listOf(Color(0xFF2E5BFF), Color(0xFF7A4DFF), Color(0xFF19B5A5)))
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Column {
                Text(
                    "New project",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pick a canvas size and frame rate, then import photos, video and audio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE8EEFF),
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = onClick) { Text("Start a project") }
            }
        }
    }
}

@Composable
private fun ToolTile(title: String, subtitle: String, swatch: Color, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .width(150.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Box(
                Modifier
                    .size(width = 36.dp, height = 22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(swatch),
            )
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlannedTile(title: String, subtitle: String) {
    Card(
        modifier = Modifier.width(150.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Text(
                "SOON",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ProjectCard(summary: ProjectSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(width = 48.dp, height = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(summary.accentArgb)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(summary.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${summary.kind.name.lowercase().replaceFirstChar { it.uppercase() }} · ${summary.clipCount} clips · ${formatModified(summary.modifiedAtEpochMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
