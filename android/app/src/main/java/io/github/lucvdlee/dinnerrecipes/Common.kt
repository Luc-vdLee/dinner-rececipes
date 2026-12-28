package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val PanelShape = RoundedCornerShape(22.dp)
val ButtonShape = RoundedCornerShape(16.dp)

/** A white card. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = PanelShape, color = LocalKitchen.current.card) { Column(Modifier.padding(padding), content = content) }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalKitchen.current.accent,
              onColor: Color = LocalKitchen.current.onAccent, icon: ImageVector? = null, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 52.dp), enabled, ButtonShape, ButtonDefaults.buttonColors(containerColor = color, contentColor = onColor),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(22.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = onColor, textAlign = TextAlign.Center)
    }
}

/** Red text that can be tapped. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalKitchen.current.accent, enabled: Boolean = true, flush: Boolean = false) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = PaddingValues(horizontal = if (flush) 0.dp else 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** A choice that can be on or off, such as a store or a part of a meal. */
@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val k = LocalKitchen.current
    Surface(onClick, Modifier.heightIn(min = 48.dp).semantics { selected = on; role = Role.Button }, shape = RoundedCornerShape(14.dp),
        color = if (on) k.accent else k.card, contentColor = if (on) k.onAccent else k.fg) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelMedium, color = if (on) k.onAccent else k.fg)
        }
    }
}

@Composable
fun CheckBoxMark(on: Boolean) {
    val k = LocalKitchen.current
    val shape = RoundedCornerShape(9.dp)
    Box(if (on) Modifier.size(28.dp).background(k.accent, shape) else Modifier.size(28.dp).border(2.dp, k.box, shape), contentAlignment = Alignment.Center) {
        if (on) Icon(Ic.check, null, Modifier.size(18.dp), tint = k.onAccent)
    }
}

/** The page title on a tab. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.displaySmall, modifier = modifier.semantics { heading() })

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.semantics { heading() })

/** The bar on pages that open on top of the tabs. */
@Composable
fun TopBar(title: String, onBack: () -> Unit, close: Boolean = false, small: Boolean = false, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.size(48.dp)) { Icon(if (close) Ic.close else Ic.back, if (close) "Close" else "Back", Modifier.size(26.dp), tint = LocalKitchen.current.fg) }
        Text(title, style = if (small) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f).padding(start = 4.dp).semantics { heading() })
        end()
    }
}

/** The drawing of a meal on its background color. */
@Composable
fun MealPicture(r: Recipes, p: Pictures?, parts: List<String>, modifier: Modifier = Modifier, pad: Dp = 6.dp) {
    val k = LocalKitchen.current
    val ref = remember(r, p, parts) {
        p?.let { pic -> matchMeal(r, parts)?.let { pic.meals[it.id] } ?: parts.firstNotNullOfOrNull { pic.components[it] } ?: pic.fallback }
    }
    val shapes = remember(p, ref) {
        ref?.let { p?.pictures?.get(it.picture) }.orEmpty().mapNotNull { s -> runCatching { s to PathParser().parsePathString(s.d).toPath() }.getOrNull() }
    }
    val tint = ref?.tint?.let(::hexColor) ?: k.line
    Canvas(modifier.background(if (k.dark) lerp(tint, k.card, .74f) else tint).padding(pad)) {
        val side = size.minDimension
        translate((size.width - side) / 2, (size.height - side) / 2) {
            scale(side / 200f, side / 200f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                shapes.forEach { (s, path) ->
                    when (s.t) {
                        "f" -> drawPath(path, s.c?.let(::hexColor) ?: Color.Gray)
                        "l" -> drawPath(path, s.c?.let(::hexColor) ?: Color.Gray, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        else -> drawPath(path, s.c?.let(::hexColor) ?: Color(0xFF2A1A12).copy(alpha = .32f), style = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}

private fun hexColor(s: String): Color? = s.removePrefix("#").toLongOrNull(16)?.let { Color(0xFF000000 or it) }

/** A labelled dropdown that looks like a field. */
@Composable
fun <T> Picker(label: String, value: String, options: List<T>, text: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    val k = LocalKitchen.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface({ open = true }, Modifier.fillMaxWidth().semantics { role = Role.DropdownList }, shape = ButtonShape, color = k.bg) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = k.muted)
                    Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Ic.down, null, Modifier.size(20.dp), tint = k.fg)
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = k.card, shape = ButtonShape) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o), style = MaterialTheme.typography.bodyLarge) }, onClick = { open = false; onPick(o) }) }
        }
    }
}

/** The "already on your list" question: merge amounts, add anyway or skip. */
@Composable
fun DupCard(p: DupPrompt) {
    val k = LocalKitchen.current
    Surface(Modifier.fillMaxWidth(), shape = PanelShape, color = k.accentSoft, border = BorderStroke(1.dp, k.accent.copy(alpha = .35f))) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)) {
            Text(p.text, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (p.canMerge) LinkButton("Add the amounts together", p.merge)
                LinkButton("Add it anyway", p.addAnyway)
                LinkButton("Skip", p.skip)
            }
        }
    }
}
