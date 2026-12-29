package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val TABULAR = "tnum"
private val STRIP = 50.dp

/** The time, ticking while any timer runs. */
@Composable
fun rememberNow(timers: Map<String, TimerState>): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = timers.values.any { it.running }
    LaunchedEffect(running) { now = System.currentTimeMillis(); while (running) { delay(250); now = System.currentTimeMillis() } }
    return now
}

/** Running timers, always in view, in the color of what they are for. A finished one turns its colors around until it's tapped. */
@Composable
fun TimerStrips(model: AppModel, timers: Map<String, TimerState>, modifier: Modifier = Modifier, hide: String? = null) {
    val shown = timers.values.filter { it.key != hide }.sortedWith(compareBy({ !it.finished }, { it.endAt }))
    if (shown.isEmpty()) return
    val k = LocalKitchen.current
    val now = rememberNow(timers)
    Column(modifier.fillMaxWidth()) {
        shown.forEach { t ->
            val tone = k.toneOf(t.key.split("|").getOrNull(1)?.let { model.recipes?.componentById?.get(it) }, model.pictures)
            Band(if (t.finished) Tone(tone.on, tone.bg) else tone, Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.openTimer(t) }.heightIn(min = STRIP - 3.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(if (t.finished) "Time’s up" else (if (t.running) "" else "Paused ") + clock(t.secondsLeft(now)), style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 28.sp, fontFeatureSettings = TABULAR))
                }
            }
            Box(Modifier.fillMaxWidth().height(3.dp).background(k.bg))
        }
    }
}

/** Cooking: every step fills the screen, in the color of the part it's for. Swipe up for the next one. */
@Composable
fun CookScreen(model: AppModel, e: PlanEntry, g: GroceryState, timers: Map<String, TimerState>, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val scope = rememberCoroutineScope()
    val steps = remember(r, e) { r.cookSteps(e) }
    val at = (model.cookAt[e.id] ?: 0).coerceIn(0, steps.lastIndex)
    val pager = rememberPagerState(at) { steps.size }
    fun key(i: Int) = "${e.id}|${steps[i].id}"
    val timersNow by rememberUpdatedState(timers)
    // Only a page that has come to rest counts, so tapping a timer can fly past other steps.
    LaunchedEffect(pager) {
        var was = pager.settledPage
        snapshotFlow { pager.settledPage }.drop(1).collect { i ->
            if (was != i && was in steps.indices && timersNow[key(was)]?.finished == true) model.timers.stop(key(was))
            was = i; model.detailOf = null; model.setCookAt(e.id, i)
        }
    }
    LaunchedEffect(at) { if (at != pager.settledPage) pager.animateScrollToPage(at) }
    val shown = pager.currentPage.coerceIn(0, steps.lastIndex)

    Column(modifier.fillMaxSize()) {
        Bar { Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BarIcon(Ic.close, "Close", model::back)
            Text(r.nameOf(e), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
            Text(if (shown == 0) duration(r.minutesOf(e.parts)) else "$shown of ${steps.lastIndex}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp, end = if (shown == 0) 12.dp else 0.dp))
            if (shown > 0) BarIcon(Ic.up, "Back one step", { scope.launch { pager.animateScrollToPage(shown - 1) } })
        } }
        Box(Modifier.weight(1f)) {
            PeekPager(pager, { steps[it].id }, { i ->
                val s = steps[i]
                Peek(k.toneOf(s.part ?: r.partsOf(e).firstOrNull(), model.pictures), "Next: ${s.title}", label = "Next: ${s.title}", divider = true)
            }, Modifier.fillMaxSize()) { i ->
                // The strips lie on top, so the page keeps its height when a timer starts or stops.
                val under = STRIP * timers.values.count { it.key != key(i) }
                if (i == 0) StartPage(model, r, e, steps[0], Modifier.padding(top = under))
                else StepPage(model, r, e, steps, i, timers, ::key, Modifier.padding(top = under))
            }
            TimerStrips(model, timers, hide = key(shown))
        }
    }
}

/** The first page: everything to get out, per part. */
@Composable
private fun StartPage(model: AppModel, r: Recipes, e: PlanEntry, s: CookStep, modifier: Modifier) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    Column(modifier.fillMaxSize()) {
        GrowColumn(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            r.stack(e.parts, model.pictures).map(r.componentById::getValue).forEachIndexed { i, c ->
                Band(k.toneOf(c, model.pictures), Modifier.grow().fillMaxWidth()) {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
                        BigTitle(plain(c.name), 40, Modifier.padding(bottom = 10.dp), lines = 1)
                        // Things to know beforehand, like which flour works.
                        (if (i == 0) s.brief else emptyList()).plus(listOfNotNull(c.note)).forEach { Text(html(it), style = type.bodyMedium, modifier = Modifier.padding(bottom = 12.dp)) }
                        NeedTable(r.needsOf(c, e.answers), type.bodyMedium)
                    }
                }
            }
        }
        Band(k.frame, Modifier.fillMaxWidth()) {
            FlowRow(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 10.dp), Arrangement.SpaceBetween, Arrangement.Center) {
                Text(serves(r.partsOf(e)) + (r.portionPrice(e, model.prices, model.storeId)?.let { ", ${money(it)} each" } ?: ""), style = type.bodyMedium, modifier = Modifier.align(Alignment.CenterVertically))
                LinkButton("Remove dinner", { model.removeMeal(e) })
            }
        }
    }
}

@Composable
private fun StepPage(model: AppModel, r: Recipes, e: PlanEntry, steps: List<CookStep>, i: Int, timers: Map<String, TimerState>, key: (Int) -> String, modifier: Modifier) {
    val s = steps[i]
    val type = MaterialTheme.typography
    val timer = timers[key(i)]
    val now = rememberNow(timers)
    // A step can't start before the thing its own part is waiting for, unless it says when.
    val wait = if (s.step?.`when` != null || s.part == null) null else
        steps.indices.lastOrNull { it < i && steps[it].part?.id == s.part.id && steps[it].timer != null }?.let { timers[key(it)] }?.takeIf { !it.finished }
    val start = { s.timer?.let { t -> model.timers.start(key(i), t.seconds, t.shown, s.title); model.touchCook() }; Unit }
    GrowColumn(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 22.dp), gap = 14.dp) {
        val side = Modifier.padding(horizontal = 20.dp)
        Column(side) {
            if (s.part != null) Text(plain(s.part.name), style = type.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
            BigTitle(s.title, if (s.title.length > 24) 58 else 72, lines = 3)
            s.step?.`when`?.let { Text(plain(it), style = type.bodyLarge, modifier = Modifier.padding(top = 10.dp)) }
            if (wait != null) Text("Wait for the ${low(wait.label)} timer, ${clock(wait.secondsLeft(now))} left", style = type.labelLarge.copy(fontFeatureSettings = TABULAR), modifier = Modifier.padding(top = 8.dp))
        }
        if (s.need.isNotEmpty()) NeedTable(s.need, type.bodyLarge, side)
        s.brief.forEach { Text(html(it), style = type.headlineMedium, modifier = side) }
        FlowRow(side, Arrangement.spacedBy(12.dp), Arrangement.spacedBy(4.dp)) {
            if (s.timer != null && timer == null) GoButton("Start ${timerLength(s.timer!!.seconds)}", start, Modifier.semantics { contentDescription = "Start the timer, ${timerLength(s.timer!!.seconds)}" }, Ic.clock)
            if (s.full.isNotEmpty()) LinkButton("More detail", { model.detailOf = key(i); model.touchCook() }, Modifier.align(Alignment.CenterVertically), flush = s.timer == null || timer != null)
        }
        val last = i == steps.lastIndex
        if (timer == null) DishArt(model.pictures, s.part?.id, Modifier.grow().fillMaxWidth().padding(start = 110.dp).offset(x = if (last) 0.dp else 30.dp), Alignment.BottomEnd, most = 230.dp)
        else {
            Spacer(Modifier.grow())
            Row(side.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    val left = clock(timer.secondsLeft(now))
                    // Fixed digits, so the number doesn't change size every second.
                    BigTitle(if (timer.finished) "Time’s up" else left, if (timer.finished) 76 else if (left.length > 5) 84 else 128, lines = 1, width = LocalPageWidth.current - 112.dp, heading = false)
                }
                if (timer.finished) GoButton("Again", start, line = true)
                else if (timer.running) RoundButton(Ic.pause, "Pause the timer", { model.timers.pause(key(i)) }, size = 60.dp)
                else RoundButton(Ic.play, "Resume the timer", { model.timers.resume(key(i)) }, size = 60.dp)
            }
        }
        if (last) GoButton("Finish", { model.finishMeal(e) }, side.fillMaxWidth())
    }
}

/** The whole text of a step, as on the website. */
@Composable
fun DetailSheet(model: AppModel, key: String) {
    val r = model.recipes ?: return
    val (id, part, step) = key.split("|").takeIf { it.size == 3 } ?: return
    val e = model.queue.firstOrNull { it.id == id } ?: return
    val s = remember(r, e, key) { r.cookSteps(e).firstOrNull { it.id == "$part|$step" } } ?: return
    Sheet(s.title, { model.detailOf = null }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { s.full.forEach { Text(html(it), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Normal)) } }
    }
}
