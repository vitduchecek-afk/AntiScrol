package cz.antiscrol.shorts.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// The same calm palette as AntiScrol, so that the two apps read as a pair.
private val Forest = Color(0xFF1F5E4E)
private val Mint = Color(0xFF8ED8BF)
private val Amber = Color(0xFFE39B2F)
private val AmberDark = Color(0xFFF2B65A)

private val LightColors = lightColorScheme(
    primary = Forest,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EEE5),
    onPrimaryContainer = Color(0xFF0B3328),
    secondary = Color(0xFF4F6560),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECE8),
    onSecondaryContainer = Color(0xFF1B2B27),
    tertiary = Amber,
    background = Color(0xFFFAFAF7),
    onBackground = Color(0xFF161716),
    surface = Color(0xFFFAFAF7),
    onSurface = Color(0xFF161716),
    surfaceVariant = Color(0xFFEFEEE9),
    onSurfaceVariant = Color(0xFF63665F),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F3EE),
    surfaceContainer = Color(0xFFEFEEE9),
    surfaceContainerHigh = Color(0xFFE9E8E2),
    outline = Color(0xFFBFC2BA),
    outlineVariant = Color(0xFFE2E1DB),
    inverseSurface = Color(0xFF1C1E1C),
    inverseOnSurface = Color(0xFFF2F1EC),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF1D4A3E),
    onPrimaryContainer = Color(0xFFC6F0E1),
    secondary = Color(0xFFB4CBC4),
    onSecondary = Color(0xFF1F3530),
    secondaryContainer = Color(0xFF2A3633),
    onSecondaryContainer = Color(0xFFD5E5E0),
    tertiary = AmberDark,
    background = Color(0xFF0E0F0E),
    onBackground = Color(0xFFE8E8E4),
    surface = Color(0xFF0E0F0E),
    onSurface = Color(0xFFE8E8E4),
    surfaceVariant = Color(0xFF242723),
    onSurfaceVariant = Color(0xFFA7ABA3),
    surfaceContainerLowest = Color(0xFF0A0B0A),
    surfaceContainerLow = Color(0xFF171917),
    surfaceContainer = Color(0xFF1C1E1C),
    surfaceContainerHigh = Color(0xFF242723),
    outline = Color(0xFF5B5F58),
    outlineVariant = Color(0xFF2E312D),
    inverseSurface = Color(0xFFE8E8E4),
    inverseOnSurface = Color(0xFF1C1E1C),
    error = Color(0xFFF2B8B5),
)

private val Base = Typography()

private val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, lineHeight = 36.sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.01.em),
    bodyLarge = Base.bodyLarge.copy(lineHeight = 24.sp),
    bodyMedium = Base.bodyMedium.copy(lineHeight = 21.sp),
)

@Composable
fun ShortsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}
