package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/** The frame around the colors: bars, sheets, settings. White by day, near black in the dark. */
@Immutable
data class Kitchen(val bg: Color, val fg: Color, val muted: Color, val fill: Color, val dark: Boolean) { val frame = Tone(bg, fg) }

private val Light = Kitchen(bg = Color(0xFFFFFFFF), fg = Color(0xFF16140F), muted = Color(0xFF5B564D), fill = Color(0xFFEEEDEA), dark = false)
private val Dark = Kitchen(bg = Color(0xFF12110F), fg = Color(0xFFF6F3EE), muted = Color(0xFFB5AFA5), fill = Color(0xFF2B2926), dark = true)

val LocalKitchen = staticCompositionLocalOf { Light }

/** A color area and what is written on it. Every part of a dinner has one, and keeps it while you shop and cook. */
@Immutable
data class Tone(val bg: Color, val on: Color)

val LocalTone = staticCompositionLocalOf { Light.frame }

/** Name to light background, its text color, and dark background (always with white text). */
private val TONES = mapOf(
    "plum" to Triple(0xFF6A2347, 0xFFFFFFFF, 0xFF4A1732), "red" to Triple(0xFFC5331D, 0xFFFFFFFF, 0xFF8F2413),
    "lilac" to Triple(0xFFC7B5FB, 0xFF1E1145, 0xFF4A3A86), "coral" to Triple(0xFFFF8F78, 0xFF2E0B00, 0xFF8A3A24),
    "indigo" to Triple(0xFF3F2B86, 0xFFFFFFFF, 0xFF2B1D62), "rust" to Triple(0xFF8A3B12, 0xFFFFFFFF, 0xFF6B2C0C),
    "pink" to Triple(0xFFF7B0CD, 0xFF38001B, 0xFF7A2B50), "yellow" to Triple(0xFFFFBF2F, 0xFF1B1400, 0xFF8A5B00),
    "sky" to Triple(0xFF8FCAF5, 0xFF071D2E, 0xFF1F5F8F), "green" to Triple(0xFF1D7A4C, 0xFFFFFFFF, 0xFF155A38),
)
val TONE_NAMES get() = TONES.keys

fun Kitchen.tone(name: String): Tone = (TONES[name] ?: TONES.getValue("plum")).let { (bg, on, darkBg) ->
    if (dark) Tone(Color(darkBg), Color.White) else Tone(Color(bg), Color(on))
}

/** Which color each aisle has on the grocery list. */
private val AISLES = mapOf("produce" to "green", "bakery" to "rust", "meat" to "red", "pantry" to "yellow", "spices" to "coral", "snacks" to "lilac",
    "frozen" to "indigo", "dairy" to "sky", "household" to "pink", "personal" to "lilac")
fun Kitchen.aisle(section: String): Tone = tone(AISLES[section] ?: "plum")

val Sofia = FontFamily(
    Font(R.font.sofia_regular, FontWeight.Normal),
    Font(R.font.sofia_medium, FontWeight.Medium),
    Font(R.font.sofia_semibold, FontWeight.SemiBold),
    Font(R.font.sofia_bold, FontWeight.Bold),
    Font(R.font.sofia_extrabold, FontWeight.ExtraBold),
)
/** The big titles. */
val SofiaTight = FontFamily(Font(R.font.sofia_condensed_black, FontWeight.Black))

@Composable
fun KitchenTheme(dark: Boolean = isSystemInDarkTheme(), textScale: Float = 1f, content: @Composable () -> Unit) {
    val k = if (dark) Dark else Light
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = k.fg, onPrimary = k.bg, primaryContainer = k.fill, onPrimaryContainer = k.fg,
        secondary = k.fg, onSecondary = k.bg, secondaryContainer = k.fill, onSecondaryContainer = k.fg,
        background = k.bg, onBackground = k.fg, surface = k.bg, onSurface = k.fg,
        surfaceVariant = k.fill, onSurfaceVariant = k.muted, surfaceContainer = k.bg, surfaceContainerLow = k.bg,
        surfaceContainerHigh = k.bg, surfaceContainerHighest = k.fill, outline = k.muted, outlineVariant = k.fill, error = k.fg,
    )
    // No colors here: text takes the color that belongs to the area it is on.
    fun style(size: Double, line: Double, weight: FontWeight) = TextStyle(fontFamily = Sofia, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)
    val type = Typography(
        titleLarge = style(26.0, 31.0, FontWeight.ExtraBold),      // sheet or dialog title
        titleMedium = style(22.0, 27.0, FontWeight.ExtraBold),     // heading in Settings
        titleSmall = style(18.0, 23.0, FontWeight.Bold),
        headlineSmall = style(23.0, 26.0, FontWeight.Bold),        // a thing to buy
        headlineMedium = style(22.0, 30.0, FontWeight.Normal),     // what to do in a step
        bodyLarge = style(20.0, 26.0, FontWeight.Medium),
        bodyMedium = style(18.0, 24.0, FontWeight.Medium),
        bodySmall = style(16.0, 21.0, FontWeight.Medium),
        labelLarge = style(20.0, 22.0, FontWeight.Bold),           // buttons, strips
        labelMedium = style(18.0, 22.0, FontWeight.Bold),          // small buttons, chips
        labelSmall = style(16.0, 20.0, FontWeight.Bold),
    )
    // Text size from Settings, on top of the phone's own font size.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalKitchen provides k, LocalTone provides k.frame, LocalContentColor provides k.fg,
        LocalDensity provides Density(density.density, density.fontScale * textScale)) {
        MaterialTheme(colorScheme = scheme, typography = type) { CompositionLocalProvider(LocalContentColor provides k.fg, content = content) }
    }
}
