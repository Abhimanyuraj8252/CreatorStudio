package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.creator.core.model.Canvas
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.Rational
import studio.creator.core.model.formatClock
import studio.creator.core.model.Micros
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
    StarterOption("Vertical video", "9:16 · Reels & Shorts", ProjectKind.VIDEO, Canvas(1080, 1920, Rational(30, 1)), Color(0xFF3D7BFF)),
    StarterOption("Widescreen video", "16:9 · YouTube", ProjectKind.VIDEO, Canvas(1920, 1080, Rational(30, 1)), Color(0xFF19B5A5)),
    StarterOption("Square post", "1:1 · Feed post", ProjectKind.VIDEO, Canvas(1080, 1080, Rational(30, 1)), Color(0xFFF5A623)),
    StarterOption("Portrait post", "4:5 · Social feed", ProjectKind.VIDEO, Canvas(1080, 1350, Rational(30, 1)), Color(0xFFF0648A)),
    StarterOption("Motion graphics", "1:1 · 60 fps", ProjectKind.MOTION, Canvas(1080, 1080, Rational(60, 1)), Color(0xFF8B6CF6)),
)

fun formatModified(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

private data class QuickTool(
    val title: String,
    val subtitle: String,
    val glyph: String,
    val accent: Color,
    val soon: Boolean = false,
    val onClick: () -> Unit = {},
)

@Composable
fun HomeScreen(
    projects: List<ProjectSummary>,
    onCreate: (ProjectKind, String, Canvas) -> Unit,
    onOpen: (String) -> Unit,
    onNavigate: (MainTab) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showFormats by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    Scaffold(
        topBar = {
            StudioTopBar(
                title = "Creator Studio",
                subtitle = "Offline video, photo & audio editor",
                navigation = {
                    Box(Modifier.padding(start = 12.dp)) {
                        IconBadge("CS", StudioAccents.Blue, size = 36.dp, glyphSize = 13)
                    }
                },
                actions = {
                    GlyphButton("⚙", onClick = { onNavigate(MainTab.SETTINGS) })
                    Spacer(Modifier.width(6.dp))
                },
            )
        },
        bottomBar = { StudioBottomBar(MainTab.HOME, onNavigate) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        AdaptivePage(Modifier.padding(padding).fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                NewProjectHero(onClick = { showFormats = true })
                Spacer(Modifier.height(22.dp))

                SectionHeader("Quick tools", subtitle = "Pick a tool. It opens in the editor.")
                Spacer(Modifier.height(12.dp))
                val tools = listOf(
                    QuickTool("AI Studio", "Script · Captions · Auto edit", "✦", StudioAccents.Violet) {
                        onNavigate(MainTab.AI)
                    },
                    QuickTool("Photo editor", "Photos & posters", "▣", StudioAccents.Teal) {
                        val index = projects.count { it.kind == ProjectKind.PHOTO } + 1
                        onCreate(ProjectKind.PHOTO, "Photo edit $index", Canvas(1080, 1080, Rational(30, 1)))
                    },
                    QuickTool("Audio studio", "Voice & music", "♪", StudioAccents.Cyan) {
                        val index = projects.count { it.kind == ProjectKind.AUDIO } + 1
                        onCreate(ProjectKind.AUDIO, "Audio project $index", Canvas(1080, 1080, Rational(30, 1)))
                    },
                    QuickTool("Motion graphics", "Animated scenes · 60 fps", "◈", StudioAccents.Amber) {
                        val index = projects.count { it.kind == ProjectKind.MOTION } + 1
                        onCreate(ProjectKind.MOTION, "Motion graphics $index", Canvas(1080, 1080, Rational(60, 1)))
                    },
                    QuickTool("Widescreen video", "16:9 · YouTube", "▶", StudioAccents.Blue) {
                        val index = projects.count { it.kind == ProjectKind.VIDEO } + 1
                        onCreate(ProjectKind.VIDEO, "Widescreen video $index", Canvas(1920, 1080, Rational(30, 1)))
                    },
                    QuickTool("Templates", "Ready-made layouts", "◫", StudioAccents.Rose, soon = true),
                )
                AdaptiveGrid(items = tools, minCellWidth = 104.dp, spacing = 10.dp, maxColumns = 6) { tool, cell ->
                    QuickToolCard(tool, cell)
                }
                Spacer(Modifier.height(24.dp))

                SectionHeader(
                    title = "Recent projects",
                    subtitle = if (projects.isEmpty()) "Nothing saved yet" else "${projects.size} saved on this device",
                    trailing = {
                        TextButton(onClick = { onNavigate(MainTab.PROJECTS) }) { Text("See all") }
                    },
                )
                Spacer(Modifier.height(10.dp))
                if (projects.isEmpty()) {
                    StudioCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge("＋", StudioAccents.Blue, size = 44.dp, glyphSize = 20)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("No projects yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Tap New Project. Pick a canvas size and frame rate. Then import video, photos or audio.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    AdaptiveGrid(items = projects.take(4), minCellWidth = 240.dp, spacing = 12.dp, maxColumns = 2) { summary, cell ->
                        RecentProjectCard(
                            summary = summary,
                            onClick = { onOpen(summary.id) },
                            onDelete = { deleteTarget = summary },
                            modifier = cell,
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    "Build 0.10.0 · Projects and media stay on this device. No account, no ads, no watermark.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showFormats) {
        NewProjectDialog(
            projects = projects,
            onDismiss = { showFormats = false },
            onCreate = { kind, name, canvas ->
                showFormats = false
                onCreate(kind, name, canvas)
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Move to trash?") },
            text = { Text("\"${target.name}\" will move to Trash. You can restore it from Projects → Trash.") },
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
private fun NewProjectHero(onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(StudioAccents.heroGradient)
            .clickable(onClick = onClick),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
                    .padding(4.dp),
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("＋", color = Color(0xFF3B2BD8), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "New Project",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Tap to import video, photos and audio. Pick a canvas for Reels, Shorts or YouTube.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFE4EAFF),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.2f))
                    .padding(horizontal = 22.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Start New Project", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun QuickToolCard(tool: QuickTool, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .clip(shape)
            .background(
                if (tool.soon) MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surface,
            )
            .border(
                1.dp,
                if (tool.soon) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                shape,
            )
            .then(if (tool.soon) Modifier else Modifier.clickable(onClick = tool.onClick))
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconBadge(
            tool.glyph,
            if (tool.soon) tool.accent.copy(alpha = 0.45f) else tool.accent,
            size = 40.dp,
            glyphSize = 17,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            tool.title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (tool.soon) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            if (tool.soon) "Soon" else tool.subtitle,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecentProjectCard(
    summary: ProjectSummary,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StudioCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(10.dp),
    ) {
        ProjectThumb(summary)
        Spacer(Modifier.height(8.dp))
        Text(
            summary.name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${summary.clipCount} clips · ${formatClock(Micros(summary.durationMicros))} · ${formatModified(summary.modifiedAtEpochMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDelete,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) {
                Text("Delete", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun NewProjectDialog(
    projects: List<ProjectSummary>,
    onDismiss: () -> Unit,
    onCreate: (ProjectKind, String, Canvas) -> Unit,
) {
    var selected by remember { mutableStateOf(starterOptions.first()) }
    var name by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 620.dp)
                .clip(RoundedCornerShape(28.dp)),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge("＋", StudioAccents.Blue, size = 38.dp, glyphSize = 18)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("New project", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Pick a canvas. You can import media right after.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    GlyphButton("✕", onClick = onDismiss)
                }
                Spacer(Modifier.height(16.dp))
                Text("Aspect ratio & frame rate", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                AdaptiveGrid(
                    items = starterOptions,
                    minCellWidth = 150.dp,
                    spacing = 10.dp,
                    maxColumns = 3,
                ) { option, cell ->
                    AspectOptionCard(
                        option = option,
                        selected = option == selected,
                        modifier = cell,
                        onClick = { selected = option },
                    )
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Project name (optional)") },
                    placeholder = { Text(selected.title) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                GradientButton(
                    text = "Create project · ${selected.canvas.width * selected.canvas.height / 1_000_000} MP",
                    glyph = "＋",
                    onClick = {
                        val index = projects.count { it.kind == selected.kind } + 1
                        val finalName = name.trim().ifEmpty { "${selected.title} $index" }
                        onCreate(selected.kind, finalName, selected.canvas)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Saved in app storage · no account needed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@Composable
private fun AspectOptionCard(
    option: StarterOption,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val background = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val aspect = option.canvas.aspectRatio
    Column(
        modifier
            .clip(shape)
            .background(background)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(54.dp), contentAlignment = Alignment.Center) {
            val shapeModifier = if (aspect >= 1f) {
                Modifier
                    .height(42.dp)
                    .width((42f * aspect).coerceAtMost(74f).dp)
            } else {
                Modifier
                    .height(54.dp)
                    .width((54f * aspect).coerceAtLeast(22f).dp)
            }
            Box(
                shapeModifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(Brush.linearGradient(listOf(lerp(option.swatch, Color.White, 0.25f), option.swatch))),
                contentAlignment = Alignment.Center,
            ) {
                Text("＋", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            option.title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${option.canvas.width} × ${option.canvas.height}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            "${option.canvas.fps.toDisplayString()} fps · ${option.subtitle.substringAfter("· ").trim()}",
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
