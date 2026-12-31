package de.toniammersee.notes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import de.toniammersee.notes.App
import de.toniammersee.notes.R

/** Farben des Planers, damit beide Apps zusammengehören. */
class Colors(val dark: Boolean, val bg: Color, val surface: Color, val surface2: Color, val line: Color, val edge: Color, val fg: Color, val muted: Color, val accent: Color, val accentInk: Color, val accentFg: Color, val good: Color, val warn: Color, val bad: Color)
val Dark = Colors(true, Color(0xFF08070F), Color(0xFF121022), Color(0xFF1D1A33), Color(0xFF2B2748), Color(0xFF4A4478), Color(0xFFEEEDF6), Color(0xFF9C99B3), Color(0xFFB7A1F7), Color(0xFFC8B7FA), Color(0xFF1B1233), Color(0xFF4CC38A), Color(0xFFE5B04A), Color(0xFFF07178))
val Light = Colors(false, Color(0xFFF1EFF7), Color(0xFFFFFFFF), Color(0xFFE7E4F0), Color(0xFFD9D5E6), Color(0xFFB3ACCB), Color(0xFF16131F), Color(0xFF5F5C74), Color(0xFF7B57DB), Color(0xFF6440C4), Color(0xFFFFFFFF), Color(0xFF17804A), Color(0xFFA8690F), Color(0xFFC2332F))
private val LocalC = staticCompositionLocalOf { Dark }
val C: Colors @Composable get() = LocalC.current

val Barlow = FontFamily(Font(R.font.barlow_600, FontWeight.SemiBold), Font(R.font.barlow_700, FontWeight.Bold))
val Inter = FontFamily(Font(R.font.inter_400, FontWeight.Normal), Font(R.font.inter_500, FontWeight.Medium), Font(R.font.inter_600, FontWeight.SemiBold))

object T {
    val hero = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp)
    val title = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp)
    val head = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val strong = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp)
    val small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable fun NotesTheme(content: @Composable () -> Unit) {
    val d = when (App.it.prefs.theme) { 0 -> true; 1 -> false; else -> isSystemInDarkTheme() }; val c = if (d) Dark else Light
    val m = (if (d) darkColorScheme() else lightColorScheme()).copy(primary = c.accent, onPrimary = c.accentFg, background = c.bg, onBackground = c.fg, surface = c.surface, onSurface = c.fg, surfaceVariant = c.surface2, onSurfaceVariant = c.muted, outline = c.line, secondaryContainer = c.surface2)
    MaterialTheme(m) { CompositionLocalProvider(LocalC provides c, content = content) }
}
