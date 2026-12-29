package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** One dinner fills the screen. Swipe up for the next one, swipe a part sideways to change it. */
@Composable
fun DinnersScreen(model: AppModel, g: GroceryState, timers: Map<String, TimerState>, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val pages = model.dinners
    val scope = rememberCoroutineScope()
    val at = model.focus?.let { f -> pages.indexOfFirst { it.key == f } } ?: 0
    val pager = rememberPagerState(at.coerceAtLeast(0)) { pages.size }
    // When dinners come or go, the page stays with its dinner, before anything is drawn.
    val keys = pages.map { it.key }
    val seen = remember { arrayOf<Any?>(keys, model.focus) }
    SideEffect {
        // A changed list always asks: by itself the pager would stay with the idea it showed while the plan was loading.
        val moved = seen[0] != keys
        if (moved || seen[1] != model.focus) {
            seen[0] = keys; seen[1] = model.focus
            if (at >= 0 && (moved || at != pager.currentPage)) pager.requestScrollToPage(at)
        }
    }
    val now by rememberUpdatedState(keys)
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { i -> now.getOrNull(i)?.let(model::look) } }

    val planned = pages.count { it.entry != null }
    Column(modifier.fillMaxSize()) {
        Bar { Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (planned > 0) {
                val onPlan = pager.currentPage < planned
                Jump("Planned $planned", onPlan) { scope.launch { pager.animateScrollToPage(0) } }
                if (pages.size > planned) Jump("Ideas", !onPlan) { scope.launch { pager.animateScrollToPage(planned) } }
            } else Text(if (g.planLoaded) "Nothing planned yet" else "Loading your dinners…", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
        } }
        g.planError?.let { Notice(it) }
        TimerStrips(model, timers)
        if (pages.isEmpty()) Spacer(Modifier.weight(1f))
        else PeekPager(pager, { pages[it].key }, { i ->
            val d = pages[i]; val lead = d.parts.firstOrNull()?.let(r.componentById::get)
            val time = duration(r.minutesOf(d.parts))
            Peek(k.toneOf(lead, model.pictures), name(r, d), time, "Next dinner: ${name(r, d)}, $time", divider = lead != null && slotOf(lead, model.pictures) != Slot.Main)
        }, Modifier.weight(1f).fillMaxWidth()) { i -> DinnerPage(model, r, pages[i], g) }
    }
}

private fun name(r: Recipes, d: Dinner) = r.nameOf(d.parts).ifEmpty { d.entry?.name ?: "" }

fun Kitchen.toneOf(c: Component?, p: Pictures?): Tone = tone(c?.let { toneName(it, p) } ?: "plum")

@Composable
private fun Jump(text: String, on: Boolean, onClick: () -> Unit) = Chip(text, on, onClick, fill = LocalKitchen.current.bg)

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
        step > 0 -> "on step $step of ${remember(e, r) { r.cookSteps(e!!).lastIndex }}"
        e != null -> if (toBuy == null) "groceries not added" else if (toBuy == 0) "ready to cook" else "$toBuy to buy"
        new == 0 -> "nothing extra to buy"
        else -> if (new < all) "$new more to buy" else "$new to buy"
    }).joinToString(", ")

    GrowColumn(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val turn = rememberTurn { model.turn(d.key, 0, it) }
        val word = (slots.firstOrNull() ?: Slot.Main).word
        GrowColumn(Modifier.grow().fillMaxWidth().turns(turn).padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 18.dp)) {
            GrowColumn(Modifier.grow().fillMaxWidth().slides(turn).then(if (lead == null) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { model.openParts(d.key, slots[0], 0) }
                .semantics { contentDescription = "Change the $word, now ${lead?.let { low(plain(it.name)) }}" })) {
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
