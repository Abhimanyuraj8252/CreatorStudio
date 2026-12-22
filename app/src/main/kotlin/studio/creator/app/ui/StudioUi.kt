package studio.creator.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.creator.core.model.Micros
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.formatClock
import studio.creator.core.project.ProjectSummary

/** Root tabs shown in the bottom bar on phones and tablets. */
enum class MainTab(val label: String, val glyph: String) {
    HOME("Home", "⌂"),
    AI("AI Studio", "✦"),
    PROJECTS("Projects", "▤"),
    SETTINGS("Settings", "⚙"),
}

/** Accents and gradients shared by every screen. */
object StudioAccents {
    val Blue = Color(0xFF3D7BFF)
    val Violet = Color(0xFF8B6CF6)
    val Teal = Color(0xFF19B5A5)
    val Amber = Color(0xFFF5A623)
    val Rose = Color(0xFFF0648A)
    val Cyan = Color(0xFF2EC4D6)
    val brandGradient: Brush = Brush.linearGradient(listOf(Color(0xFF4F7CFF), Color(0xFF8B5CF6)))
    val heroGradient: Brush = Brush.linearGradient(
        listOf(Color(0xFF2454E6), Color(0xFF6D3DF0), Color(0xFF1A9E9A)),
    )
}

fun kindGlyph(kind: ProjectKind): String = when (kind) {
    ProjectKind.VIDEO -> "▶"
    ProjectKind.PHOTO -> "▣"
    ProjectKind.AUDIO -> "♪"
    ProjectKind.MOTION -> "◈"
}

fun kindLabel(kind: ProjectKind): String = when (kind) {
    ProjectKind.VIDEO -> "Video"
    ProjectKind.PHOTO -> "Photo"
    ProjectKind.AUDIO -> "Audio"
    ProjectKind.MOTION -> "Motion"
}

@Composable
fun IconBadge(glyph: String, color: Color, size: Dp = 40.dp, glyphSize: Int = 17) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(lerp(color, Color.White, 0.2f), color))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            glyph,
            color = Color.White,
            fontSize = glyphSize.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioTopBar(
    title: String,
    subtitle: String? = null,
    navigation: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        navigationIcon = { navigation?.invoke() },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
        ),
    )
}

@Composable
fun GlyphButton(
    glyph: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 40.dp,
    glyphSize: Int = 18,
) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            glyph,
            color = if (enabled) tint else tint.copy(alpha = 0.32f),
            fontSize = glyphSize.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: String? = null,
    brush: Brush = StudioAccents.brandGradient,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(if (compact) 12.dp else 16.dp)
    val background = if (enabled) brush else Brush.linearGradient(listOf(Color(0xFF596273), Color(0xFF596273)))
    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (compact) 12.dp else 18.dp,
                vertical = if (compact) 8.dp else 13.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (glyph != null) {
                Text(glyph, color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (compact) 13.sp else 15.sp, maxLines = 1)
            }
            Text(
                text,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (compact) 13.sp else 15.sp,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, maxLines = 1) },
        enabled = enabled,
        modifier = modifier,
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    var base: Modifier = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(containerColor)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), shape)
    if (onClick != null) base = base.clickable(onClick = onClick)
    Column(base.padding(contentPadding), content = content)
}

/**
 * Shared dialog shell: full-width on phones, capped on tablets, with one vertical scroll.
 * It stays inside the window on small screens so the buttons are always reachable.
 */
@Composable
fun StudioDialog(
    onDismiss: () -> Unit,
    maxWidth: Dp = 620.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            val available = maxHeight
            Surface(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = maxWidth)
                    .heightIn(max = available)
                    .clip(RoundedCornerShape(28.dp)),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 16.dp,
            ) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    content = content,
                )
            }
        }
    }
}

/** Title row used at the top of every [StudioDialog]. */
@Composable
fun StudioDialogHeader(
    title: String,
    glyph: String,
    accent: Color,
    onDismiss: () -> Unit,
    subtitle: String? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(glyph, accent, size = 38.dp, glyphSize = 16)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        GlyphButton("✕", onClick = onDismiss)
    }
}

/** Centers page content on tablets so lines and forms never stretch edge to edge. */
@Composable
fun AdaptivePage(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 880.dp,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth()) { content() }
    }
}

/** A wrapping grid: [columns] follow the available width between 1 and [maxColumns]. */
@Composable
fun <T> AdaptiveGrid(
    items: List<T>,
    minCellWidth: Dp,
    spacing: Dp = 12.dp,
    maxColumns: Int = 6,
    modifier: Modifier = Modifier,
    content: @Composable (T, Modifier) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = ((maxWidth + spacing) / (minCellWidth + spacing)).toInt().coerceIn(1, maxColumns)
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { item -> content(item, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
fun StudioBottomBar(current: MainTab, onSelect: (MainTab) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 14.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MainTab.entries.forEach { tab ->
                val selected = tab == current
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(width = 46.dp, height = 28.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (selected) Modifier.background(StudioAccents.brandGradient)
                                else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tab.glyph,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.padding(top = 3.dp))
                    Text(
                        tab.label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Coloured preview tile for a saved project: kind glyph, duration and kind label. */
@Composable
fun ProjectThumb(summary: ProjectSummary, modifier: Modifier = Modifier) {
    val accent = Color(summary.accentArgb)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(lerp(accent, Color.Black, 0.42f), lerp(accent, Color.White, 0.14f)),
                ),
            ),
    ) {
        Box(Modifier.align(Alignment.Center)) {
            IconBadge(kindGlyph(summary.kind), accent, size = 46.dp, glyphSize = 20)
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(kindLabel(summary.kind), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(
                formatClock(Micros(summary.durationMicros)),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
