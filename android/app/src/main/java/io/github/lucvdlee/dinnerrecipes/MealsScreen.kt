package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A saved meal that can be added, with what it shares with the meals already planned. */
data class Idea(val meal: Meal, val minutes: Int, val shares: List<String>)

/** Saved dinners that aren't planned yet, quickest first. Things without a main part (buns, bacon jam) are under the parts. */
fun ideas(r: Recipes, queue: List<PlanEntry>, prices: Prices?): List<Idea> {
    fun buys(parts: List<String>, answers: Answers) = mergeShop(r, parts, answers).filter { !it.allOptional && !isBasic(it.item, prices) }.map { it.item }
    val planned = queue.mapNotNull { matchMeal(r, it.parts)?.id }.toSet()
    val have = queue.flatMap { buys(it.parts, it.answers) }.map { it.id }.toSet()
    return r.meals.filter { m -> m.id !in planned && m.parts.any { r.componentById[it]?.kind == "Main" } }
        .map { m -> Idea(m, r.minutesOf(m.parts), buys(m.parts, emptyMap()).filter { it.id in have }.map { low(it.label) }.distinct().take(2)) }
        .sortedBy { it.minutes }
}

/** The meals you're going to cook, and what to add next. */
@Composable
fun MealsScreen(model: AppModel, g: GroceryState, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val queue = model.queue
    val ideas = remember(r, queue, model.prices) { ideas(r, queue, model.prices).sortedBy { it.shares.isEmpty() } }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "top") {
            Row(Modifier.heightIn(min = 48.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) { PageTitle("Meals") }
        }
        g.planError?.let { item(key = "error") { Notice(it) } }
        if (queue.isEmpty() && g.planLoaded) item(key = "empty") {
            Panel(padding = PaddingValues(22.dp)) {
                Text("Pick your next meal or two. The groceries go on the list by themselves.", style = MaterialTheme.typography.bodyLarge)
                BigButton("Pick a meal", model::openAdd, Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        }
        items(queue, key = { it.id }) { e -> NextMeal(model, r, e, model.toBuy(e, g.items)) }
        if (queue.isNotEmpty()) {
            item(key = "another") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) {
                    Heading("Add another", Modifier.weight(1f))
                    LinkButton("See all", model::openAdd)
                }
            }
            if (ideas.isNotEmpty()) item(key = "ideas") {
                Panel(padding = PaddingValues(start = 6.dp, top = 4.dp, end = 8.dp, bottom = 4.dp)) { ideas.take(4).forEach { IdeaRow(model, it) } }
            }
        }
    }
}

@Composable
fun Notice(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalKitchen.current.wait, modifier = Modifier.padding(horizontal = 4.dp))

/** "40 min, 5 to buy", or in green "40 min, ready to cook" or "On step 3 of 14". */
@Composable
private fun Status(minutes: Int, toBuy: Int?, step: Int, steps: Int) {
    val k = LocalKitchen.current
    val time = duration(minutes)
    if (step > 0) Text("On step $step of $steps", style = MaterialTheme.typography.labelMedium, color = k.ready)
    else when (toBuy) {
        null -> Text("$time, groceries not added", style = MaterialTheme.typography.bodyMedium, color = k.muted)
        0 -> Text("$time, ready to cook", style = MaterialTheme.typography.labelMedium, color = k.ready)
        else -> Text("$time, $toBuy to buy", style = MaterialTheme.typography.bodyMedium, color = k.muted)
    }
}

@Composable
private fun NextMeal(model: AppModel, r: Recipes, e: PlanEntry, toBuy: Int?) {
    val k = LocalKitchen.current
    val steps = remember(r, e, model.prices) { r.cookSteps(e, model.prices).lastIndex }
    Surface({ model.openCook(e.id) }, Modifier.fillMaxWidth(), shape = PanelShape, color = k.card) {
        Row(Modifier.padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            MealPicture(r, model.pictures, e.parts, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)), pad = 4.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(r.nameOf(e), style = MaterialTheme.typography.titleMedium)
                Status(r.minutesOf(e.parts), toBuy, model.cookAt[e.id] ?: 0, steps)
                if (toBuy == null) LinkButton("Add its groceries", { model.addGroceriesOf(e) }, flush = true)
            }
            Icon(Ic.next, null, Modifier.size(22.dp), tint = k.muted)
        }
    }
}

@Composable
private fun IdeaRow(model: AppModel, i: Idea) {
    val k = LocalKitchen.current
    Surface({ model.choose(i.meal.parts) }, Modifier.fillMaxWidth().semantics { contentDescription = "Add ${i.meal.label}" }, shape = ButtonShape, color = k.card) {
        Row(Modifier.heightIn(min = 64.dp).padding(start = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(i.meal.label, style = MaterialTheme.typography.titleMedium)
                Text(duration(i.minutes) + if (i.shares.isEmpty()) "" else ", shares ${sentence(i.shares)}", style = MaterialTheme.typography.bodyMedium, color = k.muted)
            }
            Box(Modifier.size(44.dp).background(k.accentSoft, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Icon(Ic.plus, null, tint = k.accent)
            }
        }
    }
}

/** All meals with their pictures, and the parts to combine yourself. */
@Composable
fun AddScreen(model: AppModel, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val all = remember(r, model.queue, model.prices) { ideas(r, model.queue, model.prices) }
    Column(modifier.fillMaxSize()) {
        TopBar("Add a meal", model::back)
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(all, key = { it.meal.id }) { i ->
                Surface({ model.choose(i.meal.parts) }, shape = PanelShape, color = k.card) {
                    Column {
                        MealPicture(r, model.pictures, i.meal.parts, Modifier.fillMaxWidth().height(112.dp))
                        Column(Modifier.heightIn(min = 90.dp).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(i.meal.label, style = MaterialTheme.typography.titleMedium)
                            Text(duration(i.minutes), style = MaterialTheme.typography.bodyMedium, color = k.muted)
                        }
                    }
                }
            }
            item(span = { GridItemSpan(2) }, key = "parts") {
                Column {
                    Heading("Or combine parts", Modifier.padding(start = 4.dp, top = 12.dp))
                    listOf("Mains" to r.components.filter { it.kind == "Main" }, "Sides" to r.components.filter { it.kind != "Main" }).forEach { (label, parts) ->
                        Text(label, style = MaterialTheme.typography.titleSmall, color = k.muted, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            parts.forEach { c -> Chip(plain(c.name), c.id in model.combo) { model.toggleCombo(c.id) } }
                        }
                    }
                }
            }
        }
        if (model.combo.isNotEmpty()) Surface(color = k.card) {
            BigButton("Add ${low(r.nameOf(model.combo))}", { model.choose(model.combo) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
}

/** One recipe question with big answers. */
@Composable
fun AskScreen(model: AppModel, p: Page.Ask, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val q = p.questions[p.at]
    Column(modifier.fillMaxSize()) {
        TopBar(r.nameOf(p.parts), model::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(q.text, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp))
            q.options.forEach { o ->
                Surface({ model.answer(o.value) }, Modifier.fillMaxWidth(), shape = PanelShape, color = k.card) {
                    Row(Modifier.heightIn(min = 70.dp).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(plain(o.label), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Icon(Ic.next, null, Modifier.size(22.dp), tint = k.accent)
                    }
                }
            }
        }
    }
}
