package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** "Meal planner": this week's dinners, Monday to Sunday, shared with the household. */
@Composable
fun PlannerScreen(model: AppModel, g: GroceryState, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val today = todayIndex()
    val plan = model.plan
    var addingTo by remember { mutableStateOf<Int?>(null) }
    var removing by remember { mutableStateOf<PlanEntry?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val daysPlanned = plan.map { it.day }.distinct().size
    val notOnList = plan.filter { !it.onList }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp)) {
        item {
            Text("Meal planner", style = MaterialTheme.typography.displaySmall)
            Text("Plan this week's meals, Monday to Sunday." + if (g.shared) " Shared with your household." else "",
                style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            g.planError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = k.accent, modifier = Modifier.padding(bottom = 8.dp)) }
        }
        // With more than 4 days planned, one tap adds everything.
        if (daysPlanned > 4 && notOnList.isNotEmpty()) item {
            Button(onClick = { model.addPlannedToGroceries(notOnList) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(bottom = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = k.accent, contentColor = k.onAccent)) {
                Text("Add the whole week to my grocery list")
            }
        }
        if (model.plannerStatus.isNotEmpty()) item { Text(model.plannerStatus, style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(vertical = 4.dp)) }
        model.plannerDup?.let { p -> item { Box(Modifier.padding(vertical = 6.dp)) { DupCard(p) } } }

        DAYS.forEachIndexed { d, name ->
            val entries = plan.filter { it.day == d }.sortedBy { it.createdAt }
            item(key = "day-$d") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp)) {
                    Text(name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (d == today) Tag("today")
                }
            }
            entries.forEach { e -> item(key = "plan-${e.id}") { PlanCard(model, r, e, onRemove = { removing = e }) } }
            item(key = "add-$d") {
                TextButton(onClick = { addingTo = d }, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (entries.isEmpty()) "Add a meal" else "Add another meal")
                }
            }
        }
        if (plan.isNotEmpty()) item {
            OutlinedButton(onClick = { clearing = true }, modifier = Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 48.dp)) {
                Text("Start new week")
            }
        }
    }

    addingTo?.let { d -> AddMealSheet(model, r, d, onDone = { addingTo = null }) }

    removing?.let { e ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${e.name}?") },
            text = { if (e.onList) Text("Its ingredients come off the grocery list too, except ones already checked off or needed for another meal.") },
            confirmButton = { TextButton(onClick = { model.removePlanned(e); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
            containerColor = k.card,
        )
    }
    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Start a new week?") },
            text = { Text("This clears every meal from the plan" + (if (g.shared) " for everyone" else "") + ". Your grocery list stays as it is.") },
            confirmButton = { TextButton(onClick = { model.startNewWeek(); clearing = false }) { Text("Clear the plan") } },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel") } },
            containerColor = k.card,
        )
    }
}

@Composable
private fun PlanCard(model: AppModel, r: Recipes, e: PlanEntry, onRemove: () -> Unit) {
    val k = LocalKitchen.current
    val comps = e.parts.mapNotNull { r.componentById[it] }
    val picked = comps.flatMap { c -> c.choices.mapNotNull { ch -> ch.options.firstOrNull { it.value == e.answers[c.id]?.get(ch.id) }?.label } }
    Surface(shape = CardShape, color = k.card, border = BorderStroke(1.dp, k.line), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(top = 4.dp)) {
                    Text(e.name, style = MaterialTheme.typography.titleMedium)
                    Text(mealSubtitle(r, e.parts).removeSuffix("."), style = MaterialTheme.typography.bodySmall, color = k.muted)
                    if (picked.isNotEmpty()) Text(picked.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = k.use)
                    e.addedBy?.takeIf { it.isNotEmpty() }?.let { Text("Planned by $it", style = MaterialTheme.typography.bodySmall, color = k.muted) }
                }
                IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, contentDescription = "Remove ${e.name}", tint = k.muted) }
            }
            if (e.onList) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = k.done, modifier = Modifier.size(18.dp))
                    Text("On the grocery list", style = MaterialTheme.typography.labelMedium, color = k.done, modifier = Modifier.padding(start = 6.dp))
                }
            } else {
                OutlinedButton(onClick = { model.addPlannedToGroceries(listOf(e)) }, modifier = Modifier.padding(top = 8.dp, end = 12.dp).heightIn(min = 44.dp)) {
                    Text("Add to grocery list")
                }
            }
        }
    }
}

/** Pick a saved meal or build one from components, answer its questions, and add it to a day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMealSheet(model: AppModel, r: Recipes, day: Int, onDone: () -> Unit) {
    val k = LocalKitchen.current
    var parts by remember { mutableStateOf(listOf<String>()) }
    var answers by remember { mutableStateOf<Answers>(emptyMap()) }
    val matched = matchMeal(r, parts)
    val pending = pendingChoices(r, parts, answers)
    fun pick(newParts: List<String>) {
        parts = r.components.map { it.id }.filter { it in newParts }
        answers = answers.filterKeys { it in parts }
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // A saved meal with a question: scroll to it, since Add stays disabled until it's answered.
    fun pickSaved(m: Meal) {
        pick(m.parts)
        val q = pendingChoices(r, parts, answers).firstOrNull() ?: return
        // Items: heading, one per saved meal, the chips, then one per question.
        val questions = parts.mapNotNull { r.componentById[it] }.flatMap { c -> c.choices.map { c.id to it.id } }
        val idx = 2 + r.meals.size + questions.indexOf(q.component.id to q.choice.id)
        scope.launch { listState.animateScrollToItem(idx) }
    }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = k.bg) {
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Text("Add a meal to ${DAYS[day]}", style = MaterialTheme.typography.headlineSmall)
                Text("Saved meals", style = MaterialTheme.typography.labelSmall, color = k.muted, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            }
            r.meals.forEach { m ->
                item(key = "meal-${m.id}") {
                    val on = matched?.id == m.id
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { pickSaved(m) }.padding(vertical = 2.dp)) {
                        RadioButton(selected = on, onClick = { pickSaved(m) }, colors = RadioButtonDefaults.colors(selectedColor = k.accent))
                        Column {
                            Text(m.name, style = MaterialTheme.typography.titleSmall)
                            Text(mealSubtitle(r, m.parts).removeSuffix("."), style = MaterialTheme.typography.bodySmall, color = k.muted)
                        }
                    }
                }
            }
            item {
                Text("Or build your own", style = MaterialTheme.typography.labelSmall, color = k.muted, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
                ComponentChips(r, parts) { id -> pick(if (id in parts) parts - id else parts + id) }
            }
            parts.mapNotNull { r.componentById[it] }.forEach { c ->
                c.choices.forEach { ch ->
                    item(key = "q-${c.id}-${ch.id}") {
                        Box(Modifier.padding(top = 12.dp)) {
                            ChoiceCard(c, ch, answers[c.id]?.get(ch.id), needed = pending.any { it.component.id == c.id && it.choice.id == ch.id }) { v ->
                                answers = answers + (c.id to ((answers[c.id] ?: emptyMap()) + (ch.id to v)))
                            }
                        }
                    }
                }
            }
            item {
                val name = matched?.name ?: parts.mapNotNull { r.componentById[it]?.name }.joinToString(" + ")
                if (parts.isNotEmpty()) Text(mealSubtitle(r, parts), style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 14.dp))
                Button(
                    onClick = { model.planMeal(day, name, parts, answers); onDone() },
                    enabled = parts.isNotEmpty() && pending.isEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = k.accent, contentColor = k.onAccent),
                ) { Text(if (parts.isEmpty()) "Pick a meal" else if (pending.isNotEmpty()) "Answer the question above" else "Add to ${DAYS[day]}") }
            }
        }
    }
}

@Composable
fun ComponentChips(r: Recipes, picked: List<String>, onToggle: (String) -> Unit) {
    val k = LocalKitchen.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        r.components.forEach { c ->
            val on = c.id in picked
            FilterChip(
                selected = on, onClick = { onToggle(c.id) },
                label = {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                        Text("${c.kind} · ${c.minutes} min", style = MaterialTheme.typography.bodySmall, color = k.muted)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = FilterChipDefaults.filterChipColors(containerColor = k.card, selectedContainerColor = k.accentSoft,
                    labelColor = k.fg, selectedLabelColor = k.fg),
                border = FilterChipDefaults.filterChipBorder(enabled = true, selected = on, borderColor = k.line, selectedBorderColor = k.accent),
            )
        }
    }
}

@Composable
fun ChoiceCard(c: Component, ch: Choice, current: String?, needed: Boolean, onAnswer: (String) -> Unit) {
    val k = LocalKitchen.current
    KCard(tint = needed) {
        if (needed) Text("ANSWER NEEDED", style = MaterialTheme.typography.labelSmall, color = k.accent, modifier = Modifier.padding(bottom = 4.dp))
        Text(buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(c.name + ": ") }
            append(ch.question)
        }, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            ch.options.forEach { o ->
                val on = current == o.value
                FilterChip(selected = on, onClick = { onAnswer(o.value) }, label = { Text(o.label, modifier = Modifier.padding(vertical = 10.dp)) },
                    colors = FilterChipDefaults.filterChipColors(containerColor = k.card, selectedContainerColor = k.accent, selectedLabelColor = k.onAccent, labelColor = k.fg),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = on, borderColor = k.line, selectedBorderColor = k.accent))
            }
        }
    }
}

