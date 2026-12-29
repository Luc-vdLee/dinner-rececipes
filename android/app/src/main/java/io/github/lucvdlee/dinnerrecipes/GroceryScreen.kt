package io.github.lucvdlee.dinnerrecipes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One list, in the order you walk through the store. */
@Composable
fun GroceryScreen(model: AppModel, g: GroceryState, timers: Map<String, TimerState>, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val items = remember(g.items) { g.items.sortedBy { it.createdAt } }
    val ticked = items.filter { it.checked }
    val basics = remember(r, g.items, model.queue, model.prices) { model.basics(g.items) }
    val editing = model.editing && items.isNotEmpty()
    var item by remember { mutableStateOf<Grocery?>(null) }

    Column(modifier.fillMaxSize()) {
        Bar { Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Chip(r.store(model.storeId).name, false, { model.pickStore = true }, Modifier.semantics { contentDescription = "Store: ${r.store(model.storeId).name}. Tap to change." }, fill = k.bg, after = Ic.down)
            if (editing) Chip("Done", true, { model.editing = false })
            else Chip(if (model.adding) "Done" else "Add an item", model.adding, { model.adding = !model.adding; model.groceryDup = null }, fill = k.bg, icon = if (model.adding) null else Ic.plus)
        } }
        if (model.adding) AddField(enabled = !g.broken) { model.addGrocery(it) }
        model.groceryDup?.let { DupCard(it) }
        g.notice?.let { Notice(it) }
        TimerStrips(model, timers)
        AisleList(aisles(r, model.storeId, items), Modifier.weight(1f), row = { gi ->
            val row = r.listRow(gi, model.queue)
            if (editing) EditRow(row, open = { item = gi }, remove = { model.removeGroceries(listOf(gi)) })
            else GroceryLine(row, { item = gi }) { on -> model.groceries.setChecked(gi, on) }
        }) {
            val side = Modifier.padding(horizontal = 20.dp)
            when {
                !g.loaded -> Text("Loading your list…", style = type.bodyLarge, modifier = side.padding(vertical = 20.dp))
                items.isEmpty() -> {
                    BigTitle(if (model.queue.isEmpty()) "Nothing on the list" else "Nothing left to buy", 60, side.padding(top = 26.dp, bottom = 12.dp))
                    if (model.queue.isEmpty()) {
                        Text("Add a dinner and its groceries show up here. You can also add things yourself.", style = type.bodyLarge, modifier = side.padding(bottom = 18.dp))
                        GoButton("Find a dinner", model::openDishes, side)
                    }
                }
                ticked.size == items.size -> BigTitle("You have everything", 60, side.padding(top = 26.dp, bottom = 6.dp))
            }
            if (basics.isNotEmpty()) Basics(model, basics, model.showBasics) { model.showBasics = !model.showBasics }
            if (items.isNotEmpty() && ticked.size < items.size) r.listTotal(items, model.prices, model.storeId)?.let {
                Text("About \$${it.roundToInt()} for the dinners at ${r.store(model.storeId).name}.", style = type.bodyMedium, color = k.muted, modifier = side.padding(vertical = 10.dp))
            }
            if (items.isNotEmpty() && !editing) FlowRow(side.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                Chip("Change the list", false, { model.editing = true; model.adding = false })
                if (ticked.isNotEmpty()) Chip("Remove what’s ticked", false, { model.removeGroceries(ticked) })
            }
            if (editing) Box(side.padding(vertical = 10.dp)) { Chip("Remove everything", false, { model.removeGroceries(items); model.editing = false }) }
            if (g.signedInAs == null && g.canSignIn) Column(side.padding(vertical = 10.dp)) {
                Text("This list is only on this phone.", style = type.bodyMedium, color = k.muted)
                LinkButton("Sign in to share it", model::openSettings, flush = true)
            }
        }
    }

    item?.let { g0 -> ItemDialog(model, r, g0) { item = null } }
}

@Composable
fun StoreSheet(model: AppModel) {
    val r = model.recipes ?: return
    Sheet("Which store?", { model.pickStore = false }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            r.stores.forEach { s -> Chip(s.name, s.id == model.storeId, { model.selectStore(s.id); model.pickStore = false }) }
        }
    }
}

/** One aisle of the list. cart: the pile of ticked things in store mode, which starts folded up. */
data class Aisle(val id: String, val name: String, val items: List<Grocery>, val cart: Boolean = false) { val todo get() = items.count { !it.checked } }

/** The list cut into the store's sections, in its walking order. */
fun aisles(r: Recipes, storeId: String, items: List<Grocery>): List<Aisle> = r.sectionsFor(storeId).mapNotNull { sec ->
    items.filter { (if (r.sectionById.containsKey(it.section)) it.section else "other") == sec.id }.takeIf { it.isNotEmpty() }?.let { Aisle(sec.id, sec.label, it) }
}

private val STRIP = 50.dp

/**
 * The aisles, each in its own color. The strips with their names stay in view: the ones you've passed at the top, the
 * ones to come at the bottom. A tap on one goes there. Once everything in an aisle is ticked it folds up.
 */
@Composable
fun AisleList(aisles: List<Aisle>, modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState(), row: @Composable (Grocery) -> Unit, end: @Composable ColumnScope.() -> Unit) {
    val k = LocalKitchen.current
    val scope = rememberCoroutineScope()
    val opened = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val goTo = remember { HashMap<String, Int>() } // where to scroll for each aisle, from the last layout
    Layout(contents = listOf(
        { aisles.forEach { a -> key(a.id) { AisleStrip(a, k, opened[a.id] == true) {
            if (a.todo == 0) opened[a.id] = opened[a.id] != true else scope.launch { scroll.animateScrollTo(goTo[a.id] ?: 0) }
        } } } },
        { aisles.forEach { a -> key(a.id) {
            val shut = folded(a, opened[a.id] == true) { opened.remove(a.id) }
            Band(if (a.cart) Tone(k.fill, k.fg) else k.aisle(a.id), Modifier.fillMaxWidth()) {
                AnimatedVisibility(!shut, enter = expandVertically(), exit = shrinkVertically()) { Column { a.items.forEach { key(it.id) { row(it) } } } }
            }
        } } },
        { Column(Modifier.fillMaxWidth(), content = end) },
    ), modifier = modifier.fillMaxSize().verticalScroll(scroll)) { (strips, bodies, rest), c ->
        val view = c.minHeight
        val s = STRIP.roundToPx()
        val wide = Constraints(c.maxWidth, c.maxWidth)
        val top = strips.map { it.measure(Constraints.fixed(c.maxWidth, s)) }
        val body = bodies.map { it.measure(wide) }
        val tail = rest.map { it.measure(wide) }
        val n = aisles.size
        val at = IntArray(n); var y = 0
        for (i in 0 until n) { at[i] = y; y += s + body[i].height }
        val h = maxOf(y + tail.sumOf { it.height }, view)
        // With many aisles only the nearest ones stay, so there is always room for the list itself.
        val room = (view * .45f / s).toInt()
        val keep = if (n <= room) n else (room / 2).coerceAtLeast(1)
        for (i in 0 until n) goTo[aisles[i].id] = (at[i] - minOf(i, keep - 1) * s).coerceIn(0, (h - view).coerceAtLeast(0))
        layout(c.maxWidth, h) {
            body.forEachIndexed { i, b -> b.place(0, at[i] + s) }
            var t = y
            tail.forEach { it.place(0, t); t += it.height }
            val from = scroll.value
            val p = at.copyOf()
            for (i in n - 1 downTo 0) { p[i] = maxOf(at[i], from + minOf(i, keep - 1) * s); if (i < n - 1) p[i] = minOf(p[i], p[i + 1] - s) }
            for (i in 0 until n) { p[i] = minOf(p[i], from + view - minOf(n - i, keep) * s); if (i > 0) p[i] = maxOf(p[i], p[i - 1] + s) }
            top.forEachIndexed { i, b -> b.place(0, p[i], 1f) }
        }
    }
}

/** A finished aisle folds up a moment after its last tick, so you still see that tick. A tap on its strip opens it again. */
@Composable
private fun folded(a: Aisle, opened: Boolean, reset: () -> Unit): Boolean {
    val done = a.todo == 0
    var shut by remember { mutableStateOf(done) }
    LaunchedEffect(done, opened) {
        if (!done) { shut = false; if (opened) reset() }
        else if (opened) shut = false
        else if (!shut) { delay(650); shut = true }
    }
    return shut
}

@Composable
private fun AisleStrip(a: Aisle, k: Kitchen, open: Boolean, onClick: () -> Unit) = Band(if (a.cart) Tone(k.fill, k.fg) else k.aisle(a.id), Modifier.fillMaxWidth().height(STRIP)) {
    val type = MaterialTheme.typography
    val done = a.todo == 0
    Row(Modifier.fillMaxSize().clickable(role = Role.Button, onClick = onClick).semantics { heading(); contentDescription = if (a.cart) "${a.name}, ${a.items.size}" else if (done) "${a.name}, all in the cart" else "${a.name}, ${a.todo} to get" }
        .padding(horizontal = 20.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Text(a.name, style = type.labelLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.weight(1f))
        Text(if (a.cart) "${a.items.size}" else if (done) "In the cart" else "${a.todo} to get", style = type.bodySmall, maxLines = 1)
        if (a.cart) Icon(if (open) Ic.up else Ic.down, null, Modifier.size(20.dp)) else if (done) Icon(Ic.check, null, Modifier.size(20.dp))
    }
}

/** One thing to buy: tap anywhere on the line to tick it, hold it to change it. */
@Composable
fun GroceryLine(row: ListRow, onHold: (() -> Unit)? = null, onChange: (Boolean) -> Unit) {
    val type = MaterialTheme.typography
    val on = row.g.checked
    val t = LocalTone.current
    val fg = LocalContentColor.current
    Row(Modifier.fillMaxWidth().combinedClickable(role = Role.Checkbox, onLongClickLabel = "Change", onLongClick = onHold) { onChange(!on) }
        .semantics { toggleableState = ToggleableState(on) }.heightIn(min = 58.dp).padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(34.dp).then(if (on) Modifier.background(fg, CircleShape) else Modifier.border(3.dp, fg, CircleShape)), Alignment.Center) {
            if (on) Icon(Ic.check, null, Modifier.size(20.dp), tint = t.bg)
        }
        Column(Modifier.weight(1f)) {
            Text(row.name, style = type.headlineSmall, fontWeight = if (on) FontWeight.Normal else FontWeight.Bold, textDecoration = if (on) TextDecoration.LineThrough else null)
            val about = if (on) row.g.checkedBy?.takeIf { it.isNotEmpty() }?.let { "Ticked by $it" }.orEmpty() else row.extra
            if (about.isNotEmpty()) Text(about, style = type.bodySmall)
        }
        if (row.amount.isNotEmpty() && !on) Text(row.amount, style = type.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 130.dp))
    }
}

@Composable
private fun EditRow(row: ListRow, open: () -> Unit, remove: () -> Unit) {
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClickLabel = "Change", onClick = open).padding(vertical = 9.dp)) {
            Text(row.name, style = type.headlineSmall)
            Text(listOf(row.amount, row.about).filter { it.isNotEmpty() }.joinToString(". ").ifEmpty { "Tap to add an amount" }, style = type.bodySmall)
        }
        BarIcon(Ic.close, "Remove ${row.name}", remove)
    }
}

/** What the dinners also use, but most kitchens have. */
@Composable
private fun Basics(model: AppModel, basics: List<Basic>, open: Boolean, toggle: () -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val must = basics.filter { !it.optional }
    val extra = basics.filter { it.optional }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle).heightIn(min = 50.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(if (must.isEmpty()) "${extra.size} optional extra" + (if (extra.size > 1) "s" else "") else "Check you have ${must.size} basic" + if (must.size > 1) "s" else "", style = type.labelLarge)
            Icon(if (open) Ic.up else Ic.down, null, Modifier.size(20.dp))
        }
        if (open) {
            if (must.isNotEmpty()) { Text("Tap what you’ve run out of.", style = type.bodyMedium, color = k.muted, modifier = Modifier.padding(bottom = 10.dp)); BasicChips(model, must) }
            if (extra.isNotEmpty()) { Text("Optional", style = type.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp)); BasicChips(model, extra) }
        }
    }
}

@Composable
private fun BasicChips(model: AppModel, l: List<Basic>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    l.forEach { b -> Chip(b.item.label, false, { model.buyBasic(b) }, Modifier.semantics { contentDescription = "Buy ${b.item.label}" }) }
}

/** Typing things in, with the list still in view under it. */
@Composable
private fun AddField(enabled: Boolean, add: (String) -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() { if (text.isNotBlank()) { add(text); text = "" } else focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicTextField(text, { text = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Add an item" }, enabled,
            textStyle = type.bodyLarge.copy(color = k.fg), singleLine = true, cursorBrush = SolidColor(k.fg),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            decorationBox = { inner -> Box(Modifier.border(2.5.dp, k.fg, PillShape).heightIn(min = 58.dp).padding(horizontal = 20.dp), Alignment.CenterStart) { if (text.isEmpty()) Text("Bananas, or 2 lb onions", style = type.bodyLarge, color = k.muted, maxLines = 1); inner() } })
        GoButton("Add", ::submit)
    }
}

/** Amount and section of one item, from Edit. A meal's own items get their amount from the recipe. */
@Composable
private fun ItemDialog(model: AppModel, r: Recipes, g: Grocery, close: () -> Unit) {
    val k = LocalKitchen.current
    var note by remember(g.id) { mutableStateOf(g.note) }
    var section by remember(g.id) { mutableStateOf(g.section) }
    val fromMeal = model.queue.any { it.id in g.plan }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(r.listRow(g, model.queue).name, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                r.listRow(g, model.queue).takeIf { fromMeal }?.let { Text("For ${low(it.about)}.", style = MaterialTheme.typography.bodyMedium) }
                if (fromMeal) Text("The amount comes from the recipe.", style = MaterialTheme.typography.bodyMedium, color = k.muted)
                else OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Amount or note") }, shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = k.fg, unfocusedBorderColor = k.muted, cursorColor = k.fg, focusedLabelColor = k.fg))
                Picker("Section", r.sectionById[section]?.label ?: "Other", r.sections, { it.label }, { section = it.id })
                LinkButton("Take it off the list", { model.removeGroceries(listOf(g)); close() }, flush = true)
            }
        },
        confirmButton = { LinkButton("Save", { model.groceries.setDetails(g, note.trim(), section); close() }) },
        dismissButton = { LinkButton("Cancel", close, color = k.muted) },
        containerColor = k.bg, shape = DialogShape,
    )
}
