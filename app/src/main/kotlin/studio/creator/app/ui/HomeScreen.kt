package studio.creator.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.creator.core.model.Canvas
import studio.creator.core.model.Micros
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.Rational
import studio.creator.core.model.formatClock
import studio.creator.core.project.ProjectSummary
import java.text.DateFormat
import java.util.Date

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
    onCreateWithMedia: (ProjectKind, String?, Canvas?, List<Uri>, Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onNavigate: (MainTab) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    // The picker result creates a project right away; no aspect ratio question comes first.
    var pendingKind by remember { mutableStateOf(ProjectKind.VIDEO) }
    var pendingCanvas by remember { mutableStateOf<Canvas?>(null) }
    var pendingFit by remember { mutableStateOf(true) }
    var pickError by remember { mutableStateOf<String?>(null) }

    val visualPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) onCreateWithMedia(pendingKind, null, pendingCanvas, uris, pendingFit)
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onCreateWithMedia(pendingKind, null, pendingCanvas, uris, false)
    }
    // Fallback file browser for phones where the gallery picker cannot open.
    val fallbackPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onCreateWithMedia(pendingKind, null, pendingCanvas, uris, pendingFit)
    }

    fun pickVisual(kind: ProjectKind, canvas: Canvas?, fitCanvas: Boolean) {
        pendingKind = kind
        pendingCanvas = canvas
        pendingFit = fitCanvas
        runCatching { visualPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            .onFailure {
                runCatching { fallbackPicker.launch(arrayOf("video/*", "image/*")) }
                    .onFailure { error -> pickError = "Could not open the gallery: ${error.message ?: "unknown error"}" }
            }
    }

    fun pickAudio() {
        pendingKind = ProjectKind.AUDIO
        pendingCanvas = Canvas(1080, 1080, Rational(30, 1))
        pendingFit = false
        runCatching { audioPicker.launch(arrayOf("audio/*")) }
            .onFailure { error -> pickError = "Could not open the file picker: ${error.message ?: "unknown error"}" }
    }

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
                NewProjectHero(onClick = { showCreate = true })
                Spacer(Modifier.height(22.dp))

                SectionHeader("Quick tools", subtitle = "Pick a tool. It opens in the editor.")
                Spacer(Modifier.height(12.dp))
                val tools = listOf(
                    QuickTool("AI Studio", "Script · Captions · Auto edit", "✦", StudioAccents.Violet) {
                        onNavigate(MainTab.AI)
                    },
                    QuickTool("Photo editor", "Photos & posters", "▣", StudioAccents.Teal) {
                        pickVisual(ProjectKind.PHOTO, null, true)
                    },
                    QuickTool("Audio studio", "Voice & music", "♪", StudioAccents.Cyan) {
                        pickAudio()
                    },
                    QuickTool("Motion graphics", "Animated scenes · 60 fps", "◈", StudioAccents.Amber) {
                        val index = projects.count { it.kind == ProjectKind.MOTION } + 1
                        onCreate(ProjectKind.MOTION, "Motion graphics $index", Canvas(1080, 1080, Rational(60, 1)))
                    },
                    QuickTool("Widescreen video", "16:9 · YouTube", "▶", StudioAccents.Blue) {
                        pickVisual(ProjectKind.VIDEO, Canvas(1920, 1080, Rational(30, 1)), false)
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
                                    "Tap New Project. Pick your videos or photos. The canvas fits your media, and you can change the aspect ratio any time in the editor.",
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
                    "Build 0.14.0 · Projects and media stay on this device. No account, no ads, no watermark.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showCreate) {
        NewProjectStartDialog(
            onDismiss = { showCreate = false },
            onPickMedia = {
                showCreate = false
                pickVisual(ProjectKind.VIDEO, null, true)
            },
            onPickAudio = {
                showCreate = false
                pickAudio()
            },
            onStartBlank = {
                showCreate = false
                val index = projects.count { it.kind == ProjectKind.VIDEO } + 1
                onCreate(ProjectKind.VIDEO, "Video $index", Canvas(1080, 1920, Rational(30, 1)))
            },
        )
    }

    pickError?.let { message ->
        AlertDialog(
            onDismissRequest = { pickError = null },
            title = { Text("Gallery did not open") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { pickError = null }) { Text("OK") } },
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
                "Pick your videos or photos first. The canvas fits your media. Change the ratio any time in the editor.",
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
private fun NewProjectStartDialog(
    onDismiss: () -> Unit,
    onPickMedia: () -> Unit,
    onPickAudio: () -> Unit,
    onStartBlank: () -> Unit,
) {
    StudioDialog(onDismiss = onDismiss) {
        StudioDialogHeader(
            title = "New project",
            subtitle = "Start with your videos or photos. The canvas fits your first file, and the ratio can change in the editor.",
            glyph = "＋",
            accent = StudioAccents.Blue,
            onDismiss = onDismiss,
        )
        Spacer(Modifier.height(16.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(StudioAccents.heroGradient)
                .clickable(onClick = onPickMedia)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.2f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text("▶", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Choose videos or photos", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Opens your gallery. Up to 20 files at once.",
                    color = Color(0xFFE4EAFF),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text("›", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .clickable(onClick = onPickAudio)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge("♪", StudioAccents.Cyan, size = 38.dp, glyphSize = 16)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Choose audio", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Music, voice notes and recordings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                .clickable(onClick = onStartBlank)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge("＋", StudioAccents.Amber, size = 38.dp, glyphSize = 16)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Start blank project", style = MaterialTheme.typography.titleMedium)
                Text(
                    "9:16 vertical canvas · 1080 × 1920 · 30 fps",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "No aspect ratio to choose now. Use the Ratio tool in the editor to switch between 9:16, 16:9, 1:1 and more.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
