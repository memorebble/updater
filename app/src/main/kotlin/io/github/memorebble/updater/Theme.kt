package io.github.memorebble.updater

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The blue of the timeline, which is also the one of the icon. */
private val Blue = Color(0xFF00AAFF)

// `tertiary` is the blue for small text, where the accent is too hard to read. Warnings and problems are red.
private val light = lightColorScheme(
    primary = Blue,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFFD6F0FF),
    onPrimaryContainer = Color(0xFF00456B),
    tertiary = Color(0xFF0066A3),
    error = Color(0xFFB82A18),
    errorContainer = Color(0xFFFFE1DC),
    onErrorContainer = Color(0xFFA82412),
    background = Color.White,
    onBackground = Color(0xFF17171A),
    surface = Color.White,
    onSurface = Color(0xFF17171A),
    surfaceVariant = Color(0xFFECECEF),
    surfaceContainerHighest = Color(0xFFECECEF),
    onSurfaceVariant = Color(0xFF55555C),
    outline = Color(0xFF17171A),
    outlineVariant = Color(0xFFDDDDE0),
)

private val dark = darkColorScheme(
    primary = Blue,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF0A3348),
    onPrimaryContainer = Color(0xFF9ADBFF),
    tertiary = Color(0xFF5CC6FF),
    error = Color(0xFFFF8A7A),
    errorContainer = Color(0xFF4A1A13),
    onErrorContainer = Color(0xFFFFB4A8),
    background = Color(0xFF141416),
    onBackground = Color(0xFFF1F1F3),
    surface = Color(0xFF141416),
    onSurface = Color(0xFFF1F1F3),
    surfaceVariant = Color(0xFF2A2A2E),
    surfaceContainerHighest = Color(0xFF2A2A2E),
    onSurfaceVariant = Color(0xFFB9B9C0),
    outline = Color(0xFF8E8E96),
    outlineVariant = Color(0xFF38383D),
)

private val grotesk = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight) =
    TextStyle(fontFamily = grotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private val type = Typography(
    headlineMedium = style(25, 30, FontWeight.Bold),
    headlineSmall = style(22, 27, FontWeight.Bold),
    titleLarge = style(20, 25, FontWeight.Bold),
    titleMedium = style(17, 22, FontWeight.Bold),
    labelLarge = style(17, 22, FontWeight.Bold),
    labelMedium = style(15, 20, FontWeight.Medium),
    bodyLarge = style(16, 23, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
)

@Composable
fun UpdaterTheme(content: @Composable () -> Unit) =
    MaterialTheme(if (isSystemInDarkTheme()) dark else light, typography = type, content = content)
