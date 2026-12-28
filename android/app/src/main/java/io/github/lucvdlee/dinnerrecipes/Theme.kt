package io.github.lucvdlee.dinnerrecipes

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/** Every color in the app. Screens only use these. */
@Immutable
data class Kitchen(
    val bg: Color, val card: Color, val fg: Color, val muted: Color, val line: Color, val box: Color,
    val accent: Color, val onAccent: Color, val accentSoft: Color,
    /** "Ready to cook", "You have everything". */
    val ready: Color,
    /** Timers: the yellow button and panel, and the text on them. */
    val timer: Color, val onTimer: Color,
    /** "Wait for the oven timer". */
    val wait: Color,
    /** Running timers and messages: dark in both themes. */
    val bar: Color, val onBar: Color, val barAction: Color,
    val dark: Boolean,
)

private val Light = Kitchen(
    bg = Color(0xFFF3F2F5), card = Color(0xFFFFFFFF), fg = Color(0xFF1D1A1B), muted = Color(0xFF645D60),
    line = Color(0xFFE6E3E8), box = Color(0xFFA39CA0),
    accent = Color(0xFFC8371A), onAccent = Color(0xFFFFFFFF), accentSoft = Color(0xFFFBE6DF),
    ready = Color(0xFF1C6B3C), timer = Color(0xFFFFD873), onTimer = Color(0xFF1D1A1B), wait = Color(0xFF7D4A00),
    bar = Color(0xFF1D1A1B), onBar = Color(0xFFFFFFFF), barAction = Color(0xFFFFB9A6), dark = false,
)
private val Dark = Kitchen(
    bg = Color(0xFF141213), card = Color(0xFF211E20), fg = Color(0xFFF4F0F2), muted = Color(0xFFB5ACB0),
    line = Color(0xFF363135), box = Color(0xFF7D757A),
    accent = Color(0xFFFF8C6E), onAccent = Color(0xFF2B0B02), accentSoft = Color(0xFF43241B),
    ready = Color(0xFF84D3A0), timer = Color(0xFFFFD873), onTimer = Color(0xFF1D1A1B), wait = Color(0xFFFFC46B),
    bar = Color(0xFF3B353A), onBar = Color(0xFFFFFFFF), barAction = Color(0xFFFFB9A6), dark = true,
)

val LocalKitchen = staticCompositionLocalOf { Light }

val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
    Font(R.font.figtree_extrabold, FontWeight.ExtraBold),
)

@Composable
fun KitchenTheme(dark: Boolean = isSystemInDarkTheme(), textScale: Float = 1f, content: @Composable () -> Unit) {
    val k = if (dark) Dark else Light
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = k.accent, onPrimary = k.onAccent, primaryContainer = k.accentSoft, onPrimaryContainer = k.fg,
        secondary = k.accent, onSecondary = k.onAccent, secondaryContainer = k.accentSoft, onSecondaryContainer = k.fg,
        background = k.bg, onBackground = k.fg, surface = k.bg, onSurface = k.fg,
        surfaceVariant = k.card, onSurfaceVariant = k.muted, surfaceContainer = k.card, surfaceContainerLow = k.card,
        surfaceContainerHigh = k.card, surfaceContainerHighest = k.line, outline = k.box, outlineVariant = k.line,
        error = k.accent,
    )
    fun style(size: Double, line: Double, weight: FontWeight, spacing: Double = 0.0) = TextStyle(
        fontFamily = Figtree, color = k.fg, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)
    val type = Typography(
        displaySmall = style(31.0, 34.0, FontWeight.ExtraBold, -0.6),      // page title
        headlineMedium = style(28.0, 32.0, FontWeight.ExtraBold, -0.5),    // cooking step, question
        headlineSmall = style(25.0, 28.0, FontWeight.ExtraBold, -0.4),     // next meal, page with a back arrow
        titleLarge = style(21.0, 26.0, FontWeight.ExtraBold, -0.2),        // heading on a page
        titleMedium = style(18.0, 23.0, FontWeight.Bold),                  // name in a row
        titleSmall = style(15.0, 20.0, FontWeight.Bold),                   // small heading
        bodyLarge = style(18.0, 26.0, FontWeight.Normal),
        bodyMedium = style(16.0, 22.0, FontWeight.Normal),
        bodySmall = style(14.5, 19.0, FontWeight.Normal),
        labelLarge = style(18.0, 22.0, FontWeight.Bold),                   // buttons
        labelMedium = style(16.0, 20.0, FontWeight.Bold),                  // small buttons, chips
        labelSmall = style(14.0, 18.0, FontWeight.Bold),                   // tab names
    )
    // Text size from Settings, on top of the phone's own font size.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalKitchen provides k, LocalDensity provides Density(density.density, density.fontScale * textScale)) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
