package io.github.lucvdlee.dinnerrecipes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

val PillShape = RoundedCornerShape(50)
val SheetShape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
val DialogShape = RoundedCornerShape(30.dp)

/** The size of the page, for titles that are made to fit it. */
val LocalPageWidth = staticCompositionLocalOf { 400.dp }
val LocalPageHeight = staticCompositionLocalOf { 800.dp }

/** The bars have to keep everything on one line, so their text grows less with the text size than the pages do. */
@Composable
fun Bar(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    val most = if (LocalPageWidth.current < 350.dp) 1f else 1.12f
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most)), content = content)
}

/** A color area. Everything in it uses the tone's text color. */
@Composable
fun Band(tone: Tone, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    CompositionLocalProvider(LocalTone provides tone, LocalContentColor provides tone.on) { Box(modifier.background(tone.bg), content = content) }

/** The filled pill: the thing to do on a page. It turns the colors of its area around. */
@Composable
fun GoButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, line: Boolean = false, tall: Boolean = true) {
    val t = LocalTone.current
    val fg = if (line) t.on else t.bg
    Surface(onClick, modifier.semantics { role = Role.Button }, shape = PillShape, color = if (line) Color.Transparent else t.on, contentColor = fg,
        border = if (line) BorderStroke(2.5.dp, t.on) else null) {
        Row(Modifier.heightIn(min = if (tall) 60.dp else 50.dp).padding(horizontal = 24.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(24.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val on = LocalContentColor.current
    Surface(onClick, modifier.size(size).semantics { role = Role.Button }, shape = CircleShape, color = Color.Transparent, contentColor = on, border = BorderStroke(2.5.dp, on)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(if (size > 50.dp) 26.dp else 22.dp)) }
    }
}

/** An icon in the bars, without a circle. */
@Composable
fun BarIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Surface(onClick, modifier.size(48.dp).semantics { role = Role.Button }, shape = CircleShape, color = Color.Transparent, contentColor = LocalContentColor.current) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(26.dp)) }
    }

/** Bold text that can be tapped. */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, enabled: Boolean = true, flush: Boolean = false) =
    Surface(onClick, modifier.semantics { role = Role.Button }, enabled, RoundedCornerShape(12.dp), Color.Transparent, color.copy(alpha = if (enabled) 1f else .4f)) {
        Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).padding(horizontal = if (flush) 0.dp else 10.dp), if (flush) Alignment.CenterStart else Alignment.Center) { Text(text, style = MaterialTheme.typography.labelMedium) }
    }

/** A pill in the top bar, or a choice such as a store. */
@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, fill: Color = LocalKitchen.current.fill, icon: ImageVector? = null, after: ImageVector? = null, side: Dp = 17.dp) {
    val k = LocalKitchen.current
    Surface(onClick, modifier.semantics { selected = on; role = Role.Button }, shape = PillShape, color = if (on) k.fg else fill, contentColor = if (on) k.bg else k.fg) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = side, vertical = 8.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (icon != null) Icon(icon, null, Modifier.size(22.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold)
            if (after != null) Icon(after, null, Modifier.size(20.dp))
        }
    }
}

private val TIGHT = TextStyle(fontFamily = SofiaTight, fontWeight = FontWeight.Black, letterSpacing = (-.01).em, lineBreak = LineBreak.Heading,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))

/** A huge title: as big as fits the width in this many lines, without breaking a word. Sizes are in dp, so it only grows a little with the text size. */
@Composable
fun BigTitle(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 2, width: Dp = LocalPageWidth.current - 40.dp, smallest: Int = 24, line: Float = .88f, heading: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val grow = density.fontScale.coerceIn(.9f, 1.15f)
    val px = remember(text, size, lines, width, density) {
        // Word widths at 100 px, then find the biggest size where they fit.
        val plain = Density(1f)
        val style = TIGHT.copy(fontSize = with(plain) { 100.dp.toSp() })
        fun w(s: String) = measurer.measure(s, style, softWrap = false, density = plain).size.width / 100f
        val words = text.split(' ').map(::w); val space = w("a a") - w("aa")
        val room = with(density) { width.toPx() } - 2
        fun fits(s: Float): Boolean {
            var n = 1; var x = 0f
            words.forEach { v -> val ww = v * s; if (ww > room) return false; if (x > 0 && x + space * s + ww > room) { n++; x = ww } else x += (if (x > 0) space * s else 0f) + ww }
            return n <= lines
        }
        val top = size * grow
        generateSequence(top) { it - 2 }.takeWhile { it > smallest }.map { it * density.density }.firstOrNull(::fits) ?: (smallest * density.density)
    }
    val sp = with(density) { px.toSp() }
    Text(text, modifier.then(if (heading) Modifier.semantics { heading() } else Modifier), style = TIGHT.copy(fontSize = sp, lineHeight = line.em))
}

// ---------- Drawings ----------

private class Art(val shapes: List<Pair<Shape, androidx.compose.ui.graphics.Path>>, val box: Rect)

/** The drawing of one part, cropped to what is drawn and as big as fits. */
@Composable
fun DishArt(p: Pictures?, part: String?, modifier: Modifier = Modifier, align: Alignment = Alignment.Center, most: Dp = Dp.Infinity) {
    val art = remember(p, part) {
        val ref = part?.let { p?.components?.get(it) } ?: p?.fallback
        val shapes = ref?.let { p?.pictures?.get(it.picture) }.orEmpty().mapNotNull { s -> runCatching { s to PathParser().parsePathString(s.d).toPath() }.getOrNull() }
        val box = shapes.map { it.second.getBounds() }.filter { it.width + it.height > 0 }
            .reduceOrNull { a, b -> Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom)) }
        box?.let { Art(shapes, it.inflate(1.5f)) }
    } ?: return Box(modifier)
    Canvas(modifier) {
        val h = min(size.height, most.toPx())
        if (h < 36.dp.toPx()) return@Canvas // too small to be a picture
        val s = min(size.width / art.box.width, h / art.box.height)
        val at = align.align(androidx.compose.ui.unit.IntSize((art.box.width * s).roundToInt(), (art.box.height * s).roundToInt()),
            androidx.compose.ui.unit.IntSize(size.width.roundToInt(), size.height.roundToInt()), layoutDirection)
        translate(at.x - art.box.left * s, at.y - art.box.top * s) {
            scale(s, s, pivot = Offset.Zero) {
                art.shapes.forEach { (sh, path) ->
                    val c = sh.c?.let(::hexColor)
                    when (sh.t) {
                        "f" -> drawPath(path, c ?: Color.Gray)
                        "l" -> drawPath(path, c ?: Color.Gray, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        else -> drawPath(path, c ?: Color(0xFF2A1A12).copy(alpha = .32f), style = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}

private fun hexColor(s: String): Color? = s.removePrefix("#").toLongOrNull(16)?.let { Color(0xFF000000 or it) }

// ---------- Layout ----------

private object Grow : ParentDataModifier { override fun Density.modifyParentData(parentData: Any?) = Grow }
/** In a GrowColumn: takes a share of the space that's left. */
fun Modifier.grow(): Modifier = this then Grow

/** A column that fills its page: what has grow() takes the space that's left. When it doesn't fit it is just as long as it needs, to scroll. */
@Composable
fun GrowColumn(modifier: Modifier = Modifier, gap: Dp = 0.dp, content: @Composable () -> Unit) = Layout(content, modifier) { all, c ->
    val loose = Constraints(maxWidth = c.maxWidth)
    val growing = all.map { it.parentData === Grow }
    val fixed = all.mapIndexed { i, m -> if (growing[i]) null else m.measure(loose) }
    val least = all.mapIndexed { i, m -> if (growing[i]) m.minIntrinsicHeight(c.maxWidth) else 0 }
    val gaps = gap.roundToPx() * (all.size - 1).coerceAtLeast(0)
    val left = (c.minHeight - gaps - fixed.sumOf { it?.height ?: 0 } - least.sum()).coerceAtLeast(0)
    val n = growing.count { it }
    val placed = all.mapIndexed { i, m -> fixed[i] ?: m.measure(Constraints(c.maxWidth, c.maxWidth, (least[i] + left / n), (least[i] + left / n))) }
    val h = placed.sumOf { it.height } + gaps
    layout(c.maxWidth, max(h, c.minHeight)) {
        var y = 0
        placed.forEach { it.placeRelative(0, y); y += it.height + gap.roundToPx() }
    }
}

/** Two columns: amounts as wide as they need, then the names. */
@Composable
fun NeedTable(needs: List<Need>, style: TextStyle, modifier: Modifier = Modifier) = Layout({
    needs.forEach { n -> Text(n.amount, style = style, fontWeight = FontWeight.ExtraBold); Text(n.name, style = style) }
}, modifier) { all, c ->
    val gap = 14.dp.roundToPx()
    val a = all.filterIndexed { i, _ -> i % 2 == 0 }.map { it.measure(Constraints(maxWidth = (c.maxWidth * .46f).toInt())) }
    val w = a.maxOfOrNull { it.width }?.let { if (it > 0) it + gap else 0 } ?: 0
    val b = all.filterIndexed { i, _ -> i % 2 == 1 }.map { it.measure(Constraints(maxWidth = c.maxWidth - w)) }
    val y = 3.dp.roundToPx()
    val rows = a.indices.map { max(a[it].height, b[it].height) }
    layout(c.maxWidth, rows.sum() + y * (rows.size - 1).coerceAtLeast(0)) {
        var top = 0
        a.indices.forEach { a[it].placeRelative(0, top); b[it].placeRelative(w, top); top += rows[it] + y }
    }
}

// ---------- Swiping sideways ----------

/** What slides when a part is swiped to the next (1) or previous (-1) one. */
class Turn(private val scope: CoroutineScope, private val step: Float, private val onTurn: (Int) -> Unit) {
    val x = Animatable(0f)
    fun go(dir: Int) {
        onTurn(dir)
        scope.launch { x.snapTo(dir * step); x.animateTo(0f, tween(300, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    }
    fun drag(by: Float) { scope.launch { x.snapTo(x.value + by) } }
    fun release(speed: Float) {
        val far = x.value + speed * .12f
        if (abs(far) > step * .6f) go(if (far < 0) 1 else -1) else scope.launch { x.animateTo(0f, tween(200)) }
    }
}

@Composable
fun rememberTurn(onTurn: (Int) -> Unit): Turn {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 90.dp.toPx() }
    val now by rememberUpdatedState(onTurn)
    return remember(scope, step) { Turn(scope, step) { now(it) } }
}

@Composable
fun Modifier.turns(t: Turn): Modifier = draggable(rememberDraggableState(t::drag), Orientation.Horizontal, onDragStopped = { t.release(it) })
fun Modifier.slides(t: Turn): Modifier = graphicsLayer { translationX = t.x.value; alpha = (1 - abs(t.x.value) / (260.dp.toPx())).coerceIn(.25f, 1f) }

// ---------- Sheets, dialogs, fields ----------

/** A sheet from the bottom. Swipe it down, tap beside it or tap the cross to close it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val k = LocalKitchen.current
    val inside: @Composable () -> Unit = {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                RoundButton(Ic.close, "Close", onClose)
            }
            Column(Modifier.verticalScroll(rememberScrollState()), content = content)
        }
    }
    // Pictures of the pages can't show a second window, so there the sheet is part of the page.
    if (LocalInspectionMode.current) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .32f)), Alignment.BottomCenter) {
        Surface(Modifier.fillMaxWidth(), SheetShape, k.bg, k.fg, content = inside)
    } else ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = SheetShape, containerColor = k.bg, contentColor = k.fg, dragHandle = null) { inside() }
}

/** A labelled dropdown that looks like a field. */
@Composable
fun <T> Picker(label: String, value: String, options: List<T>, text: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    val k = LocalKitchen.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface({ open = true }, Modifier.fillMaxWidth().semantics { role = Role.DropdownList }, shape = RoundedCornerShape(24.dp), color = k.fill, contentColor = k.fg) {
            Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = k.muted)
                    Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Ic.down, null, Modifier.size(20.dp))
            }
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = k.bg, shape = RoundedCornerShape(24.dp)) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o), style = MaterialTheme.typography.bodyLarge) }, onClick = { open = false; onPick(o) }) }
        }
    }
}

/** The "already on your list" question: merge amounts, add anyway or skip. */
@Composable
fun DupCard(p: DupPrompt) = Band(LocalKitchen.current.tone("yellow"), Modifier.fillMaxWidth()) {
    Column(Modifier.padding(start = 20.dp, end = 10.dp, top = 14.dp, bottom = 6.dp)) {
        Text(p.text, style = MaterialTheme.typography.bodyMedium)
        FlowRow(Modifier.padding(start = 0.dp), Arrangement.spacedBy(16.dp)) {
            if (p.canMerge) LinkButton("Add the amounts together", p.merge, flush = true)
            LinkButton("Add it anyway", p.addAnyway, flush = true)
            LinkButton("Skip", p.skip, flush = true)
        }
    }
}

/** Something people should know: offline, no access. */
@Composable
fun Notice(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = LocalKitchen.current.muted, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp))
