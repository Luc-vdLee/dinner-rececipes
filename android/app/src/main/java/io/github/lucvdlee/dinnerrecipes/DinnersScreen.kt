package io.github.lucvdlee.dinnerrecipes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A list of every dish to pick from, with a search box on top. A tap opens one, and it fills the screen. */
@Composable
fun DinnersScreen(model: AppModel, g: GroceryState, timers: Map<String, TimerState>, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val list = rememberLazyListState() // kept while a dish is open, so going back is going back to the same place
    val d = model.focus?.let { f -> model.dinners.firstOrNull { it.key == f } }
    BackHandler(d != null || model.query.isNotEmpty() || model.only != null) { if (d != null) model.closeDinner() else model.clearSearch() }
    // Another search or kind starts at the top. By itself the list would stay with the dish that was the first one in view.
    val shown = Triple(model.query, model.only, model.fresh)
    val seen = remember { arrayOf<Any>(shown) }
    SideEffect { if (seen[0] != shown) { seen[0] = shown; list.requestScrollToItem(0) } }
    Column(modifier.fillMaxSize()) {
        if (d == null) DishList(model, r, g, timers, list) else {
            Bar { Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("All dishes", false, model::closeDinner, fill = LocalKitchen.current.bg, icon = Ic.back)
            } }
            TimerStrips(model, timers)
            Band(LocalKitchen.current.toneOf(d.parts.firstOrNull()?.let(r.componentById::get), model.pictures), Modifier.weight(1f).fillMaxWidth()) { DinnerPage(model, r, d, g) }
        }
    }
}

private fun name(r: Recipes, d: Dinner) = r.nameOf(d.parts).ifEmpty { d.entry?.name ?: "" }

// ---------- The list ----------

@Composable
private fun DishList(model: AppModel, r: Recipes, g: GroceryState, timers: Map<String, TimerState>, list: LazyListState) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val keyboard = LocalFocusManager.current
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) keyboard.clearFocus() }

    val (planned, all) = model.dinners.partition { it.entry != null }
    // A dish that is planned the way it was saved is that planned dinner, wherever it shows.
    val dishes = all.map { d -> planned.firstOrNull { it.parts == d.parts } ?: d }
    val typed = model.query.isNotBlank()
    val only = model.only
    val found = if (!typed) emptyList() else remember(r, model.dinners, model.query, only) { r.find((planned + dishes).distinctBy { it.key }.filter { only == null || r.leadSlot(it, model.pictures) == only }, model.query) }

    val edge = if (LocalPageWidth.current < 350.dp) 6.dp else 12.dp
    SearchBox(model.query, { model.query = it }, keyboard::clearFocus)
    Bar { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(start = edge, end = edge, bottom = 6.dp), Arrangement.spacedBy(4.dp)) {
        // The words take about 236 dp; the pills share what is left, so all five fit next to each other.
        val side = ((LocalPageWidth.current - 236.dp * LocalDensity.current.fontScale - 24.dp - edge * 2) / 10).coerceIn(4.dp, 14.dp)
        Chip("All", only == null, { model.only = null }, fill = k.bg, side = side + 4.dp)
        Slot.entries.forEach { s -> Chip(s.plural, only == s, { model.only = s }, fill = k.bg, side = side) }
    } }
    g.planError?.let { Notice(it) }
    TimerStrips(model, timers)
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
        if (typed) {
            if (found.isEmpty()) item("nothing") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp), Arrangement.spacedBy(14.dp)) {
                    Text("No " + (only?.plural?.lowercase() ?: "dishes") + " with “${model.query.trim()}”.", style = type.titleMedium)
                    if (only != null) GoButton("Search all dishes", { model.only = null }) else GoButton("Clear the search", model::clearSearch)
                }
            }
            items(found, { it.d.key }) { f -> DishRow(model, r, f.d, listOf(if (f.d.entry != null) "Planned" else "", f.why).filter { it.isNotEmpty() }.joinToString(". ")) }
        } else if (only != null) {
            items(dishes.filter { r.leadSlot(it, model.pictures) == only }, { it.key }) { d -> DishRow(model, r, d, if (d.entry != null) "Planned" else "") }
        } else {
            // Always there, so dinners that arrive a moment after opening push the list down instead of staying out of sight above it.
            item("planned") {
                if (planned.isEmpty()) Text(if (g.planLoaded) "Nothing planned yet. Pick a dish to start." else "Loading your dinners…", style = type.bodyMedium, color = k.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                else Column { Heading("Planned"); planned.forEach { d -> key(d.key) { PlannedRow(model, r, d, g) } } }
            }
            Slot.entries.forEach { s ->
                val l = dishes.filter { it.entry == null && r.leadSlot(it, model.pictures) == s }
                if (l.isNotEmpty()) item(s.name) { Heading(s.plural) }
                items(l, { it.key }) { d -> DishRow(model, r, d, "") }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp).semantics { heading() })

@Composable
private fun SearchBox(text: String, onText: (String) -> Unit, done: () -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    BasicTextField(text, onText, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp).semantics { contentDescription = "Search a dish or ingredient" },
        textStyle = type.bodyLarge.copy(color = k.fg), singleLine = true, cursorBrush = SolidColor(k.fg),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { done() }),
        decorationBox = { inner ->
            Row(Modifier.background(k.fill, PillShape).heightIn(min = 54.dp).padding(start = 18.dp, end = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Ic.search, null, Modifier.size(24.dp))
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (text.isEmpty()) Text("Search a dish or ingredient", style = type.bodyLarge, color = k.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                if (text.isNotEmpty()) BarIcon(Ic.close, "Clear the search", { onText("") })
            }
        })
}

/** One dish: its drawing in its own color, its name and how long it takes. about is why it is here, if that needs saying. */
@Composable
private fun DishRow(model: AppModel, r: Recipes, d: Dinner, about: String) {
    val type = MaterialTheme.typography
    val lead = d.parts.firstOrNull()?.let(r.componentById::get)
    val time = duration(r.minutesOf(d.parts))
    // On a narrow phone or with large text the name needs the width, so the time goes under it.
    val tight = LocalPageWidth.current < 370.dp * LocalDensity.current.fontScale
    val under = if (tight) listOf(time, about).filter { it.isNotEmpty() }.joinToString(". ") else about
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.openDinner(d.key) }.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 5.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(64.dp, 54.dp).background(LocalKitchen.current.toneOf(lead, model.pictures).bg, RoundedCornerShape(16.dp)).padding(horizontal = 6.dp, vertical = 5.dp)) { DishArt(model.pictures, lead?.id, Modifier.fillMaxSize()) }
        Column(Modifier.weight(1f)) {
            Text(name(r, d), style = type.bodyLarge, fontWeight = FontWeight.Bold)
            if (under.isNotEmpty()) Text(under, style = type.bodySmall, color = LocalKitchen.current.muted)
        }
        if (!tight) Text(time, style = type.bodySmall, color = LocalKitchen.current.muted)
    }
}

/** A dinner that is planned: a strip in its own color, with what is left to do for it. */
@Composable
private fun PlannedRow(model: AppModel, r: Recipes, d: Dinner, g: GroceryState) {
    val type = MaterialTheme.typography
    val lead = d.parts.firstOrNull()?.let(r.componentById::get)
    Band(LocalKitchen.current.toneOf(lead, model.pictures), Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.openDinner(d.key) }.heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            DishArt(model.pictures, lead?.id, Modifier.size(64.dp, 54.dp))
            Column(Modifier.weight(1f)) {
                Text(name(r, d), style = type.bodyLarge, fontWeight = FontWeight.Bold)
                Text(cap(if (model.open(d)) "one question first" else progress(model, r, d.entry!!, g)), style = type.bodySmall)
            }
            Icon(Ic.next, null, Modifier.size(24.dp))
        }
    }
}

/** What is left to do for a planned dinner: "11 to buy", "on step 3 of 8". */
@Composable
private fun progress(model: AppModel, r: Recipes, e: PlanEntry, g: GroceryState): String {
    val step = model.cookAt[e.id] ?: 0
    val toBuy = model.toBuy(e, g.items)
    return when {
        step > 0 -> "on step $step of ${remember(e, r) { r.cookSteps(e).lastIndex }}"
        toBuy == null -> "groceries not added"
        toBuy == 0 -> "ready to cook"
        else -> "$toBuy to buy"
    }
}

// ---------- One dish ----------

fun Kitchen.toneOf(c: Component?, p: Pictures?): Tone = tone(c?.let { toneName(it, p) } ?: "plum")

/** One dinner fills the screen. Swipe a part sideways to change it, and keep the rest. */
@Composable
private fun DinnerPage(model: AppModel, r: Recipes, d: Dinner, g: GroceryState) {
    val k = LocalKitchen.current
    val parts = d.parts.mapNotNull { r.componentById[it] }
    val lead = parts.firstOrNull()
    val slots = parts.map { slotOf(it, model.pictures) }
    val e = d.entry
    val step = e?.let { model.cookAt[it.id] } ?: 0
    val toBuy = e?.let { model.toBuy(it, g.items) }
    val open = model.open(d)
    val (all, new) = if (e == null) model.wouldBuy(d, g.items) else 0 to 0
    val line = listOf(duration(r.minutesOf(d.parts)), serves(parts).replaceFirstChar { it.lowercase() }, when {
        e != null -> progress(model, r, e, g)
        new == 0 -> "nothing extra to buy"
        else -> if (new < all) "$new more to buy" else "$new to buy"
    }).joinToString(", ")

    GrowColumn(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val turn = rememberTurn { model.turn(d.key, 0, it) }
        val word = (slots.firstOrNull() ?: Slot.Main).word
        GrowColumn(Modifier.grow().fillMaxWidth().turns(turn).padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 18.dp)) {
            GrowColumn(Modifier.grow().fillMaxWidth().slides(turn).then(if (lead == null) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { model.openParts(d.key, slots[0], 0) }
                .semantics { contentDescription = "Change the $word, now ${low(plain(lead.name))}" })) {
                DishArt(model.pictures, lead?.id, Modifier.grow().fillMaxWidth().padding(bottom = 12.dp))
                BigTitle(lead?.let { plain(it.name) } ?: name(r, d), if (parts.size > 3) 62 else 76, lines = if (parts.size > 2 && LocalPageHeight.current < 740.dp) 1 else 2)
                Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) {
                when {
                    open -> GoButton("One question first", { model.choose(d) }, Modifier.weight(1f))
                    e != null -> GoButton(if (step > 0) "Continue" else "Cook", { model.openCook(e.id) }, Modifier.weight(1f))
                    else -> GoButton("Add dinner", { model.choose(d) }, Modifier.weight(1f), Ic.plus.takeIf { LocalPageWidth.current > 350.dp * LocalDensity.current.fontScale })
                }
                if (lead != null) {
                    RoundButton(Ic.back, "Previous $word", { turn.go(-1) }, size = 60.dp)
                    RoundButton(Ic.next, "Next $word", { turn.go(1) }, size = 60.dp)
                }
            }
            // A dinner planned on the website, which leaves its groceries off the list.
            if (e != null && toBuy == null && !open) GoButton("Add its groceries", { model.addGroceriesOf(e) }, Modifier.fillMaxWidth().padding(top = 8.dp), Ic.plus, line = true, tall = false)
            else Spacer(Modifier)
        }
        parts.forEachIndexed { i, c -> if (i > 0) PartBand(model, d, i, c, slots[i]) }
        val free = Slot.entries.filter { it !in slots }
        Row(Modifier.fillMaxWidth()) {
            free.forEach { s ->
                Band(k.tone(s.tone), Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.openParts(d.key, s, null) }.semantics { contentDescription = "Add a ${s.word}" }.heightIn(min = 52.dp),
                        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                        Icon(Ic.plus, null, Modifier.size(20.dp))
                        Text(s.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/** "Serves 4", or "Serves 4 to 6" when the parts differ. */
fun serves(parts: List<Component>): String {
    val n = parts.map { it.serves }.distinct().sorted()
    return "Serves " + if (n.size > 1) "${n.first()} to ${n.last()}" else "${n.firstOrNull() ?: 4}"
}

@Composable
private fun PartBand(model: AppModel, d: Dinner, band: Int, c: Component, slot: Slot) {
    val turn = rememberTurn { model.turn(d.key, band, it) }
    Band(LocalKitchen.current.toneOf(c, model.pictures), Modifier.fillMaxWidth()) {
        // Starting at the edge of the screen is still a swipe here, not Android's "back".
        Row(Modifier.fillMaxWidth().systemGestureExclusion().turns(turn).heightIn(min = 86.dp).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Row(Modifier.weight(1f).slides(turn).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { model.openParts(d.key, slot, band) }
                .semantics { contentDescription = "Change the ${slot.word}, now ${low(plain(c.name))}" }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BigTitle(plain(c.name), 34, width = LocalPageWidth.current - 236.dp, smallest = 22, line = .94f, heading = false) }
                DishArt(model.pictures, c.id, Modifier.size(84.dp, 70.dp))
            }
            RoundButton(Ic.back, "Previous ${slot.word}", { turn.go(-1) })
            RoundButton(Ic.next, "Next ${slot.word}", { turn.go(1) })
        }
    }
}

/** Every main, side, bread or sauce to pick from. */
@Composable
fun PartSheetView(model: AppModel, s: PartSheet) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val d = model.dinners.firstOrNull { it.key == s.key } ?: return
    val now = s.band?.let(d.parts::getOrNull)
    Sheet(s.slot.label, { model.partSheet = null }) {
        r.inSlot(s.slot, model.pictures).filter { it.id == now || it.id !in d.parts }.forEach { c ->
            val on = c.id == now
            Surface({ model.pickPart(c.id) }, Modifier.fillMaxWidth().semantics { selected = on; role = Role.Button }, shape = PillShape, color = if (on) k.fg else k.bg, contentColor = if (on) k.bg else k.fg) {
                Row(Modifier.heightIn(min = 60.dp).padding(start = 8.dp, end = 18.dp, top = 5.dp, bottom = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    DishArt(model.pictures, c.id, Modifier.size(56.dp, 48.dp))
                    Text(plain(c.name), style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(duration(c.minutes), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        val e = d.entry
        // The last part can't be taken off; an empty dinner is a removed one.
        if (now != null && s.slot != Slot.Main && d.parts.size > 1) LinkButton("No ${s.slot.word}", { model.pickPart(null) })
        if (e != null && s.band == 0) LinkButton("Remove this dinner", { model.removeMeal(e) })
    }
}

/** One recipe question, on a page in the color of the part that asks it. */
@Composable
fun AskScreen(model: AppModel, p: Page.Ask) {
    val r = model.recipes ?: return
    val q = p.questions[p.at]
    val part = q.parts.firstOrNull()?.let(r.componentById::get)
    Band(LocalKitchen.current.toneOf(part, model.pictures), Modifier.fillMaxSize().safeDrawingPadding()) {
        GrowColumn(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), gap = 12.dp) {
            DishArt(model.pictures, part?.id, Modifier.grow().fillMaxWidth())
            Text(q.parts.mapNotNull(r.componentById::get).let { l -> sentence(l.mapIndexed { i, c -> plain(c.name).let { if (i > 0) low(it) else it } }) }, style = MaterialTheme.typography.titleSmall)
            BigTitle(q.text, 50, Modifier.padding(bottom = 6.dp), lines = 4, line = .94f)
            q.options.forEach { o -> GoButton(plain(o.label), { model.answer(o.value) }, Modifier.fillMaxWidth()) }
            Box(Modifier.fillMaxWidth(), Alignment.Center) { LinkButton(if (p.at > 0) "Back" else "Cancel", model::back) }
        }
    }
}
