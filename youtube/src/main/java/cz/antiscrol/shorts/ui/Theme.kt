package cz.antiscrol.shorts.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import cz.antiscrol.shorts.R

/** Ink on a sunny page. Yellow means "guarded" everywhere, so it is used for nothing else. */
@Immutable
data class Palette(
    val page: Color,
    val ink: Color,
    val quiet: Color,
    /** Behind choices. */
    val well: Color,
    /** A choice that limits nothing. */
    val plain: Color,
    val sun: Color,
    val onSun: Color,
    /** The top of the screen while the guard runs, and while it does not. */
    val on: Color,
    val inkOn: Color,
    val off: Color,
    val inkOff: Color,
)

private val Night = Color(0xFF1C2340)
private val Sun = Color(0xFFFFC53D)

private val Light = Palette(
    page = Color(0xFFF1F4FA), ink = Night, quiet = Color(0xFF56607F), well = Color(0xFFE0E6F1), plain = Color.White,
    sun = Sun, onSun = Night, on = Sun, inkOn = Night, off = Color(0xFFC7D0E4), inkOff = Night,
)

private val Dark = Palette(
    page = Color(0xFF12172B), ink = Color(0xFFE9EDF8), quiet = Color(0xFF9AA5C6), well = Color(0xFF1D2442), plain = Color(0xFF3A4570),
    sun = Sun, onSun = Night, on = Color(0xFF1D2442), inkOn = Sun, off = Color(0xFF262D47), inkOff = Color(0xFFAEB8D6),
)

val LocalPalette = staticCompositionLocalOf { Light }

/** Yrsa was drawn in Brno, so the háčky sit where they should. */
val Yrsa = FontFamily(Font(R.font.yrsa_light, FontWeight.Light), Font(R.font.yrsa_regular, FontWeight.Normal))
private val Familjen = FontFamily(Font(R.font.familjen_regular, FontWeight.Normal), Font(R.font.familjen_medium, FontWeight.Medium))

object Type {
    val name = TextStyle(fontFamily = Yrsa, fontSize = 24.sp, lineHeight = 28.sp)
    val headline = TextStyle(fontFamily = Yrsa, fontWeight = FontWeight.Light, fontSize = 50.sp, lineHeight = 50.sp, letterSpacing = (-1).sp)
    val line = TextStyle(fontFamily = Yrsa, fontSize = 27.sp, lineHeight = 31.sp)
    val app = TextStyle(fontFamily = Yrsa, fontSize = 33.sp, lineHeight = 38.sp)
    val text = TextStyle(fontFamily = Familjen, fontSize = 16.sp, lineHeight = 23.sp)
    val small = TextStyle(fontFamily = Familjen, fontSize = 15.sp, lineHeight = 21.sp)
    val chosen = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 19.sp)
}

@Composable
fun AntiScrolTheme(content: @Composable () -> Unit) {
    val palette = if (isSystemInDarkTheme()) Dark else Light
    val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = palette.ink, onPrimary = palette.page, background = palette.page, onBackground = palette.ink,
            surface = palette.page, onSurface = palette.ink,
        ),
        typography = Typography(bodyLarge = Type.text, bodyMedium = Type.small, labelLarge = Type.chosen),
    ) {
        CompositionLocalProvider(LocalPalette provides palette, content = content)
    }
}
