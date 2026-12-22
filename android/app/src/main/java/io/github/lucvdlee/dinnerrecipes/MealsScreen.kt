package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealsScreen(model: AppModel, timers: Map<String, TimerState>, modifier: Modifier = Modifier) {
    val r = model.recipes
    if (r == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading recipes…") }
        return
    }
    val parts = model.parts
    val answers = model.answers

    PullToRefreshBox(isRefreshing = model.refreshing, onRefresh = { model.refresh() }, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().pointerInput(model.view) {
                // Any touch on the cooking steps keeps the screen on a while longer.
                if (model.view == "cook") awaitEachGesture { awaitFirstDown(pass = PointerEventPass.Initial); model.touchCook() }
            },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        ) {
            item { MealHeader(model, r) }
            if (model.dayEntries.isEmpty()) {
                item { EmptyDay(model) }
                return@LazyColumn
            }
            item { MealTitle(r, model.dayEntries.map { it.name }, parts) }
            priceSummary(r, model.prices, model.storeId, parts, answers)?.let { ps -> item { PriceCard(ps) } }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 4.dp)) {
                    val k = LocalKitchen.current
                    val colors = SegmentedButtonDefaults.colors(activeContainerColor = k.accentSoft, activeContentColor = k.fg,
                        inactiveContainerColor = k.card, inactiveContentColor = k.muted, activeBorderColor = k.line, inactiveBorderColor = k.line)
                    SegmentedButton(selected = model.view == "shop", onClick = { model.selectView("shop") },
                        shape = SegmentedButtonDefaults.itemShape(0, 2), colors = colors) { Text("Shopping list") }
                    SegmentedButton(selected = model.view == "cook", onClick = { model.selectView("cook") },
                        shape = SegmentedButtonDefaults.itemShape(1, 2), colors = colors) { Text("Cooking steps") }
                }
            }
            if (model.view == "shop") shopList(model, r) else cookSteps(model, r, timers)
        }
    }
}

@Composable
private fun MealHeader(model: AppModel, r: Recipes) {
    val today = todayIndex()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Picker("Day", DAYS[model.day] + if (model.day == today) " (today)" else "", DAYS.indices.toList(),
            { DAYS[it] + if (it == today) " (today)" else "" }, { model.selectDay(it) }, Modifier.weight(1.4f))
        Picker("Store", r.store(model.storeId).name, r.stores, { it.name }, { model.selectStore(it.id) }, Modifier.weight(1f))
    }
}

@Composable
private fun EmptyDay(model: AppModel) {
    val k = LocalKitchen.current
    Column(Modifier.padding(top = 28.dp)) {
        Text("Nothing planned for ${DAYS[model.day]}", style = MaterialTheme.typography.headlineSmall)
        Text("Plan your meals for the week in the meal planner. The day's meal shows up here with its shopping list and cooking steps.",
            style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp))
        Button(onClick = { model.selectTab("planner") }, modifier = Modifier.padding(top = 14.dp).heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = k.accent, contentColor = k.onAccent)) { Text("Open the meal planner") }
    }
}

@Composable
fun MealTitle(r: Recipes, names: List<String>, parts: List<String>) {
    val k = LocalKitchen.current
    // The last word of each meal name is set in italics, like a handwritten recipe card.
    val title = buildAnnotatedString {
        names.forEachIndexed { i, text ->
            if (i > 0) withStyle(SpanStyle(color = k.muted)) { append(" + ") }
            val cut = text.lastIndexOf(' ')
            if (cut > 0) append(text.substring(0, cut + 1))
            withStyle(SpanStyle(fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium, color = k.accent)) {
                append(if (cut > 0) text.substring(cut + 1) else text)
            }
        }
    }
    Column(Modifier.padding(top = 18.dp, bottom = 10.dp)) {
        Text(title, style = MaterialTheme.typography.displaySmall)
        Text(mealSubtitle(r, parts), style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun PriceCard(p: PriceSummary) {
    val k = LocalKitchen.current
    KCard(Modifier.padding(bottom = 12.dp)) {
        if (p.message != null) { Text(p.message, style = MaterialTheme.typography.bodyMedium, color = k.muted); return@KCard }
        Text(p.head, style = MaterialTheme.typography.labelSmall, color = k.muted)
        Row(Modifier.padding(top = 8.dp)) {
            listOf(money(p.buy) to "to buy everything", money(p.perPortion) to "per portion").forEach { (v, l) ->
                Column(Modifier.weight(1f)) {
                    Text(v, style = MaterialTheme.typography.headlineSmall)
                    Text(l, style = MaterialTheme.typography.bodySmall, color = k.muted)
                }
            }
        }
        val notes = buildList {
            if (p.stapleBuy > 0) add("Staples like salt, oil and spices: +${money(p.stapleBuy)} to buy, +${money(p.staplePortion)} per portion.")
            if (p.missing.isNotEmpty()) add("No price found for: ${p.missing.joinToString(", ")}.")
            if (p.ageDays >= 5) add("These prices are ${p.ageDays} days old.")
        }
        notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = k.muted, modifier = Modifier.padding(top = 8.dp)) }
    }
}

private fun LazyListScope.shopList(model: AppModel, r: Recipes) {
    val lines = mergeShop(r, model.parts, model.answers)
    val keys = lines.map { "s-" + it.item.id }
    item {
        val k = LocalKitchen.current
        Text("One combined list for everything you picked, sorted by a typical ${r.store(model.storeId).name} layout. Tap an item to check it off.",
            style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 10.dp))
        ProgressRow(keys.count { model.shopChecks[it] == true }, keys.size) { model.resetShop(keys) }
    }
    if (lines.isEmpty()) { item { Empty("Pick at least one component above to build your shopping list.") }; return }
    var n = 0
    r.sectionsFor(model.storeId).forEach { sec ->
        val inSec = lines.filter { it.item.section == sec.id }
        if (inSec.isEmpty()) return@forEach
        n++
        val num = n
        item(key = "shop-sec-${sec.id}") { SectionHeading(num, sec.label) }
        inSec.forEach { line -> item(key = "shop-${line.item.id}") { ShopRow(model, line) } }
    }
}

@Composable
private fun ShopRow(model: AppModel, line: ShopLine) {
    val k = LocalKitchen.current
    val key = "s-" + line.item.id
    val checked = model.shopChecks[key] == true
    val w = if (model.storeId == "walmart") line.item.walmart else null
    val buy = w?.buy ?: line.item.buy
    val usage = usageText(line)
    CheckRow(checked, { model.setShopCheck(key, it) }) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(plain(line.item.name), style = MaterialTheme.typography.titleMedium,
                        textDecoration = if (checked) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f, fill = false))
                    if (line.allOptional) Tag("optional")
                }
                if (!buy.isNullOrEmpty()) Text(html(buy), style = MaterialTheme.typography.bodyMedium, color = k.muted)
                if (usage.isNotEmpty()) Text(html(usage), style = MaterialTheme.typography.bodyMedium, color = k.use)
            }
            w?.price?.let { Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp, top = 2.dp)) }
        }
    }
}

@Composable
fun Tag(text: String) {
    val k = LocalKitchen.current
    Text(text, style = MaterialTheme.typography.labelSmall, color = k.muted,
        modifier = Modifier.padding(start = 8.dp).background(k.track, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
}

/** A whole-row tap target with a checkbox, dimmed once checked. */
@Composable
fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, content: @Composable () -> Unit) {
    val k = LocalKitchen.current
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = k.done, uncheckedColor = k.muted, checkmarkColor = k.onAccent))
        Box(Modifier.weight(1f).padding(top = 10.dp).alpha(if (checked) 0.6f else 1f)) { content() }
    }
}

@Composable
fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalKitchen.current.muted, modifier = Modifier.padding(vertical = 24.dp))
}

private fun LazyListScope.cookSteps(model: AppModel, r: Recipes, timers: Map<String, TimerState>) {
    val parts = model.parts
    val answers = model.answers
    val comps = cookOrder(r, parts)
    val allKeys = comps.flatMap { c -> shownSteps(c, answers).first.map { "k-${c.id}-${it.index + 1}" } }
    item {
        ProgressRow(allKeys.count { model.cookChecks[it] == true }, allKeys.size) { model.resetCook(allKeys) }
    }
    if (comps.isEmpty()) { item { Empty("Pick at least one component above to see the cooking steps.") }; return }
    if (comps.size > 1) item { GamePlan(comps) }
    comps.forEach { c ->
        item(key = "comp-${c.id}") {
            val k = LocalKitchen.current
            Column(Modifier.padding(top = 22.dp, bottom = 4.dp)) {
                Text(c.name, style = MaterialTheme.typography.headlineSmall)
                Text("${c.kind} · about ${c.minutes} min · serves ${c.serves}", style = MaterialTheme.typography.bodySmall, color = k.muted)
                c.with.filter { it.component in parts && it.note != null }.forEach { Note(it.note!!) }
            }
        }
        val (shown, hidden) = shownSteps(c, answers)
        if (hidden) item { Note("Answer the question at the top of the page to see all the steps.") }
        shown.forEachIndexed { n, s ->
            item(key = "step-${c.id}-${s.index}") { StepCard(model, c, s, n + 1, timers) }
        }
    }
}

@Composable
private fun GamePlan(comps: List<Component>) {
    val k = LocalKitchen.current
    KCard(Modifier.padding(top = 10.dp), tint = true) {
        Text("Game plan", style = MaterialTheme.typography.titleLarge)
        gamePlan(comps).forEachIndexed { i, line ->
            Text(buildAnnotatedString {
                append("${i + 1}. ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(line.component.name) }
                append(": ${line.text} ")
                withStyle(SpanStyle(color = k.muted)) { append("(about ${line.component.minutes} min)") }
            }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        }
        Text("Everything should be ready at about the same time, ${comps.maxOf { it.minutes }} minutes after you start.",
            style = MaterialTheme.typography.bodySmall, color = k.muted, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun Note(text: String) {
    val k = LocalKitchen.current
    Text(html(text), style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().background(k.accentSoft, RoundedCornerShape(10.dp)).padding(10.dp))
}

@Composable
private fun StepCard(model: AppModel, c: Component, s: ShownStep, number: Int, timers: Map<String, TimerState>) {
    val k = LocalKitchen.current
    val st = s.step
    val key = "k-${c.id}-${s.index + 1}"
    val done = model.cookChecks[key] == true
    Surface(shape = CardShape, color = k.card, border = BorderStroke(1.dp, k.line), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp)) {
            Box(Modifier.size(30.dp).background(if (done) k.done else k.accent, CircleShape), contentAlignment = Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelLarge, color = k.onAccent)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                st.`when`?.let { Text(it.uppercase(), style = MaterialTheme.typography.labelSmall, color = k.accent) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { model.setCookCheck(key, !done) }) {
                    Text(st.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                        textDecoration = if (done) TextDecoration.LineThrough else null, color = if (done) k.muted else k.fg)
                    Checkbox(checked = done, onCheckedChange = { model.setCookCheck(key, it) },
                        colors = CheckboxDefaults.colors(checkedColor = k.done, uncheckedColor = k.muted, checkmarkColor = k.onAccent))
                }
                Column(Modifier.padding(end = 8.dp)) {
                    st.need.filter { condOk(model.answers, c.id, it.cond) }.forEach { n ->
                        Row(Modifier.padding(top = 6.dp)) {
                            Text("•", style = MaterialTheme.typography.bodyLarge, color = k.accent, modifier = Modifier.padding(end = 8.dp))
                            Text(html(n.html), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    shownParas(c, st.p, model.answers).forEach { (text, isNote) ->
                        if (isNote) Note(text)
                        else Text(html(text), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
                    }
                    st.extra.filter { it.component in model.parts }.forEach { Note(it.html) }
                    st.tip?.let { tip ->
                        Row(Modifier.padding(top = 10.dp)) {
                            Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = k.muted, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                            Text(html(tip), style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    st.timer?.let { TimerButton(model, "${c.id}-${s.index + 1}", it, st.title, timers) }
                }
            }
        }
    }
}

@Composable
private fun TimerButton(model: AppModel, key: String, t: StepTimer, title: String, timers: Map<String, TimerState>) {
    val k = LocalKitchen.current
    val state = timers[key]
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) { while (state != null && !state.finished) { now = System.currentTimeMillis(); delay(250) } }
    val running = state != null && !state.finished
    val left = if (state == null) 0 else ((state.endAt - now + 999) / 1000).coerceAtLeast(0)
    val label = when {
        state == null -> "Start ${fmtSeconds(t.seconds.toLong())} ${t.label}"
        state.finished -> "Time's up! Tap to reset"
        else -> "${fmtSeconds(left)} left, tap to stop"
    }
    Button(
        onClick = {
            model.touchCook()
            if (state != null) model.timers.stop(key)
            else model.timers.start(key, t.seconds, t.label, title)
        },
        modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = when { state?.finished == true -> k.accent; running -> k.done; else -> k.accentSoft },
            contentColor = when { state?.finished == true || running -> k.onAccent; else -> k.fg },
        ),
    ) {
        Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
