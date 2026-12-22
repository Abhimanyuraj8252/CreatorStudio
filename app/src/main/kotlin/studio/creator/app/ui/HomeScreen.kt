package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Creator Studio") }) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("Start a project", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Everything is stored on this device. New projects start with one color clip that you can split, retime and stretch.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            starterOptions.chunked(2).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { option ->
                        StarterCard(
                            option = option,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val index = projects.count { it.kind == option.kind } + 1
                                onCreate(option.kind, "${option.title} $index", option.canvas)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent projects", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onShowProjects) { Text("All projects (${projects.size})") }
            }
            if (projects.isEmpty()) {
                Text(
                    "No projects yet. Pick a format above to create your first project.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                projects.take(3).forEach { summary ->
                    ProjectCard(summary = summary, onClick = { onOpen(summary.id) })
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Build 0.5.0: project storage, timeline editing, exact speed and time mapping, keyframes, media import with probing, waveforms and thumbnails, GPU preview compositing with audio playback, clip volume and fades, colour looks for photos and videos, and MP4 export with H.264/H.265 and AAC audio. Trimming handles, transitions and more audio tools are next milestones.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StarterCard(option: StarterOption, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Box(
                Modifier
                    .size(width = 44.dp, height = 28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(option.swatch),
            )
            Spacer(Modifier.height(12.dp))
            Text(option.title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(option.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ProjectCard(summary: ProjectSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
