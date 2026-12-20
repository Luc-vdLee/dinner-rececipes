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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/* The website's warm kitchen palette (the CSS tokens on :root in index.html). */
@Immutable
data class Kitchen(
    val bg: Color, val card: Color, val fg: Color, val muted: Color, val line: Color, val track: Color,
    val accent: Color, val accentSoft: Color, val done: Color, val onAccent: Color, val use: Color,
)

private val Light = Kitchen(
    bg = Color(0xFFF3ECE0), card = Color(0xFFFBF7F0), fg = Color(0xFF2A1E16), muted = Color(0xFF6E5F52),
    line = Color(0xFFDCCFBD), track = Color(0xFFE6DCCD), accent = Color(0xFFB5452A), accentSoft = Color(0xFFF4E0D5),
    done = Color(0xFF3F6B46), onAccent = Color(0xFFFFFAF3), use = Color(0xFF3F6B46),
)
private val Dark = Kitchen(
    bg = Color(0xFF16110D), card = Color(0xFF211A15), fg = Color(0xFFF3EAE0), muted = Color(0xFFB4A596),
    line = Color(0xFF3B3028), track = Color(0xFF2C231D), accent = Color(0xFFF0906F), accentSoft = Color(0xFF3D251B),
    done = Color(0xFF8CC49A), onAccent = Color(0xFF1D1511), use = Color(0xFF8CC49A),
)

val LocalKitchen = staticCompositionLocalOf { Light }

val Fraunces = FontFamily(
    Font(R.font.fraunces_medium, FontWeight.Medium),
    Font(R.font.fraunces_semibold, FontWeight.SemiBold),
    Font(R.font.fraunces_medium_italic, FontWeight.Medium, FontStyle.Italic),
)
val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

@Composable
fun KitchenTheme(dark: Boolean = isSystemInDarkTheme(), textScale: Float = 1f, content: @Composable () -> Unit) {
    val k = if (dark) Dark else Light
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = k.accent, onPrimary = k.onAccent, primaryContainer = k.accentSoft, onPrimaryContainer = k.fg,
        secondary = k.done, onSecondary = k.onAccent, secondaryContainer = k.accentSoft, onSecondaryContainer = k.fg,
        background = k.bg, onBackground = k.fg, surface = k.bg, onSurface = k.fg,
        surfaceVariant = k.card, onSurfaceVariant = k.muted, surfaceContainer = k.card, surfaceContainerLow = k.card,
        surfaceContainerHigh = k.card, surfaceContainerHighest = k.track, outline = k.line, outlineVariant = k.line,
        error = k.accent,
    )
    val base = TextStyle(fontFamily = Figtree, color = k.fg)
    val type = Typography(
        displaySmall = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 36.sp),
        headlineSmall = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
        titleLarge = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
        titleSmall = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
        bodyLarge = base.copy(fontSize = 17.sp, lineHeight = 25.sp),
        bodyMedium = base.copy(fontSize = 15.sp, lineHeight = 22.sp),
        bodySmall = base.copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        labelMedium = base.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp),
        labelSmall = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.6.sp),
    )
    // Text size from Settings, on top of the phone's own font size.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalKitchen provides k, LocalDensity provides Density(density.density, density.fontScale * textScale)) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
