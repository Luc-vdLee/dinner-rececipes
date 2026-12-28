package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val TABULAR = "tnum"

/** The time, ticking while any timer runs. */
@Composable
fun rememberNow(timers: Map<String, TimerState>): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = timers.values.any { it.running }
    LaunchedEffect(running) { now = System.currentTimeMillis(); while (running) { delay(250); now = System.currentTimeMillis() } }
    return now
}

/** Running timers, always in view. A finished one turns yellow until it's tapped. */
@Composable
fun TimerDock(model: AppModel, timers: Map<String, TimerState>, hide: String? = null, modifier: Modifier = Modifier) {
    val shown = timers.values.filter { it.key != hide }.sortedWith(compareBy({ !it.finished }, { it.endAt }))
    if (shown.isEmpty()) return
    val k = LocalKitchen.current
    val now = rememberNow(timers)
    FlowRow(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { t ->
            val fg = if (t.finished) k.onTimer else k.onBar
            Surface({ if (t.finished) model.timers.stop(t.key) else model.openTimer(t) }, shape = RoundedCornerShape(14.dp), color = if (t.finished) k.timer else k.bar) {
                Row(Modifier.heightIn(min = 48.dp).padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Ic.clock, null, Modifier.size(20.dp), tint = fg)
                    Text(t.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = fg)
                    Text(if (t.finished) "done" else clock(t.secondsLeft(now)), style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = TABULAR), fontWeight = FontWeight.Bold, color = fg)
                }
            }
        }
    }
}

/** Cooking: one checklist for the whole meal, with the step you're on open. */
@Composable
fun CookScreen(model: AppModel, e: PlanEntry, g: GroceryState, timers: Map<String, TimerState>, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val steps = remember(r, e, model.prices) { r.cookSteps(e, model.prices) }
    val at = (model.cookAt[e.id] ?: 0).coerceIn(0, steps.lastIndex)
    fun key(s: CookStep) = "${e.id}|${s.id}"
    fun go(i: Int) = model.setCookAt(e.id, i)
    val now = rememberNow(timers)
    val list = rememberLazyListState()
    LaunchedEffect(at) { list.animateScrollToItem(0) }

    Column(modifier.fillMaxSize()) {
        TopBar(r.nameOf(e), model::back, close = true, small = true) {
            Text(if (at == 0) duration(r.minutesOf(e.parts)) else "$at of ${steps.lastIndex}", style = MaterialTheme.typography.bodyMedium, color = k.muted)
        }
        TimerDock(model, timers, hide = if (steps[at].timer != null) key(steps[at]) else null)
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)) {
            // Of the steps that are done only the last one stays, to go back to.
            items(steps.withIndex().filter { it.index >= at - 1 }, key = { it.value.id }) { (i, s) ->
                when {
                    i == at - 1 -> Surface({ go(i) }, Modifier.fillMaxWidth().semantics { stateDescription = "Done" }, shape = ButtonShape, color = k.bg) {
                        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Ic.check, null, Modifier.size(22.dp), tint = k.accent)
                            Text(s.title, style = MaterialTheme.typography.bodyMedium, color = k.muted, textDecoration = TextDecoration.LineThrough, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                    i == at -> {
                        // A step can't start before the thing its own part is waiting for, unless it says when.
                        val wait = if (s.step?.`when` != null || s.part == null) null else
                            steps.take(i).lastOrNull { it.part?.id == s.part.id && it.timer != null }?.let { timers[key(it)] }?.takeIf { !it.finished }
                        StepPanel(model, r, e, s, first = i == 0, last = i == steps.lastIndex, timer = timers[key(s)], now = now,
                            wait = wait?.let { "Wait for the ${low(it.label)} timer, ${clock(it.secondsLeft(now))} left" }, g = g,
                            start = { s.timer?.let { t -> model.timers.start(key(s), t.seconds, t.shown, s.title); model.touchCook() } },
                            done = {
                                if (timers[key(s)]?.finished == true) model.timers.stop(key(s))
                                if (i == steps.lastIndex) model.finishMeal(e) else go(i + 1)
                            }, timerKey = key(s))
                    }
                    else -> Surface({ go(i) }, Modifier.fillMaxWidth(), shape = ButtonShape, color = k.bg) {
                        Row(Modifier.heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$i", style = MaterialTheme.typography.bodyLarge, color = k.muted, textAlign = TextAlign.Center, modifier = Modifier.width(26.dp))
                            Text(s.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                            s.timer?.let { Text(timerLength(it.seconds), style = MaterialTheme.typography.bodyMedium, color = k.muted) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepPanel(model: AppModel, r: Recipes, e: PlanEntry, s: CookStep, first: Boolean, last: Boolean, timer: TimerState?, now: Long, wait: String?,
                      g: GroceryState, start: () -> Unit, done: () -> Unit, timerKey: String) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val full = model.detailOf == timerKey
    val column = s.need.any { it.amount.isNotEmpty() }
    Panel(Modifier.padding(vertical = 6.dp), PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column {
                if (s.part != null && e.parts.size > 1) Text(plain(s.part.name), style = type.labelMedium, color = k.accent, modifier = Modifier.padding(bottom = 4.dp))
                Text(s.title, style = type.headlineMedium, modifier = Modifier.semantics { heading() })
                s.step?.`when`?.let { Text(plain(it), style = type.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp)) }
                if (first) Text(portions(r, e, model), style = type.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp))
                if (wait != null) Text(wait, style = type.labelMedium.copy(fontFeatureSettings = TABULAR), color = k.wait, modifier = Modifier.padding(top = 8.dp))
            }
            if (first && model.toBuy(e, g.items) == null) BigButton("Add its groceries to the list", { model.addGroceriesOf(e) }, Modifier.fillMaxWidth(), color = k.accentSoft, onColor = k.accent)
            // On the first page these are things to know beforehand, like which flour works.
            if (first) s.brief.forEach { Text(html(it), style = type.bodyMedium, modifier = Modifier.fillMaxWidth().background(k.accentSoft, ButtonShape).padding(horizontal = 16.dp, vertical = 12.dp)) }
            if (s.need.isNotEmpty()) Column(Modifier.fillMaxWidth().background(k.bg, ButtonShape).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                s.need.forEach { n ->
                    Row {
                        if (column) Text(n.amount, style = type.bodyLarge, fontWeight = FontWeight.Bold, modifier = Modifier.width(104.dp).padding(end = 8.dp))
                        Text(n.name, style = type.bodyLarge, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (!first) s.brief.forEach { Text(html(it), style = type.bodyLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)) }
            if (full) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { s.full.forEach { Text(html(it), style = type.bodyMedium, color = k.muted) } }
            if (!first && s.full.isNotEmpty()) LinkButton(if (full) "Show less" else "More detail", { model.detailOf = if (full) null else timerKey; model.touchCook() }, color = k.muted, flush = true)
            if (timer != null) Row(Modifier.fillMaxWidth().background(k.timer, ButtonShape).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (timer.finished) "Time’s up" else clock(timer.secondsLeft(now)), color = k.onTimer, modifier = Modifier.weight(1f),
                    style = type.displaySmall.copy(fontSize = 34.sp, lineHeight = 38.sp, fontFeatureSettings = TABULAR))
                if (timer.finished) BigButton("Again", start, color = androidx.compose.ui.graphics.Color.White, onColor = k.onTimer)
                else BigButton(if (timer.running) "Pause" else "Resume", { if (timer.running) model.timers.pause(timerKey) else model.timers.resume(timerKey) },
                    color = androidx.compose.ui.graphics.Color.White, onColor = k.onTimer)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s.timer != null && timer == null) BigButton(timerLength(s.timer!!.seconds), start, Modifier.weight(1f).semantics { contentDescription = "Start the timer, ${timerLength(s.timer!!.seconds)}" }, k.timer, k.onTimer, Ic.clock)
                BigButton(if (first) "Start cooking" else if (last) "Finish" else "Done", done, Modifier.weight(1f))
            }
            if (first) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton("Remove this meal", { model.removeMeal(e) }, color = k.muted) }
        }
    }
}

/** "Serves 4, about $3.10 a portion". */
private fun portions(r: Recipes, e: PlanEntry, model: AppModel): String {
    val serves = r.partsOf(e).map { it.serves }.distinct().sorted()
    val who = "Serves " + if (serves.size > 1) "${serves.first()} to ${serves.last()}" else "${serves.firstOrNull() ?: 4}"
    return who + (r.portionPrice(e, model.prices, model.storeId)?.let { ", about ${money(it)} a portion" } ?: "")
}
