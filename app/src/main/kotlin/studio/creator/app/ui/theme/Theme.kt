package studio.creator.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val InkBlue = Color(0xFF3D7BFF)
private val StudioTeal = Color(0xFF19B5A5)
private val StudioAmber = Color(0xFFFFC857)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8DB4FF),
    onPrimary = Color(0xFF0B1B3A),
    primaryContainer = Color(0xFF1C3566),
    onPrimaryContainer = Color(0xFFD8E4FF),
    secondary = Color(0xFF5AD6C8),
    onSecondary = Color(0xFF00332D),
    secondaryContainer = Color(0xFF12443E),
    onSecondaryContainer = Color(0xFFB8F2EA),
    tertiary = StudioAmber,
    onTertiary = Color(0xFF3A2A00),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6EAF2),
    surface = Color(0xFF141922),
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF1E2530),
    onSurfaceVariant = Color(0xFFB6C0D0),
    outline = Color(0xFF3A4454),
    outlineVariant = Color(0xFF262E3B),
    error = Color(0xFFFF7B7B),
    onError = Color(0xFF3B0909),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF2456C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0B1B3A),
    secondary = Color(0xFF0E8579),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC7F2EC),
    onSecondaryContainer = Color(0xFF00332D),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF141922),
    surface = Color.White,
    onSurface = Color(0xFF141922),
    surfaceVariant = Color(0xFFE9EEF6),
    onSurfaceVariant = Color(0xFF445063),
    outline = Color(0xFF8E9AAF),
    outlineVariant = Color(0xFFD3DAE6),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val StudioTypography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
)

@Composable
fun CreatorStudioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            window.statusBarColor = Color.Transparent.toArgb()
        }
    }
    MaterialTheme(colorScheme = colors, typography = StudioTypography, content = content)
}

/** Palette used for clip colors and the timeline. */
object StudioPalette {
    val clipColors = listOf(
        Color(0xFF3D7BFF), Color(0xFF19B5A5), Color(0xFFFF9F43),
        Color(0xFFE85D75), Color(0xFF8B6CF6), Color(0xFF2EC4B6),
    )
    val playhead = InkBlue
    val accent = StudioTeal
    val warning = StudioAmber
}
