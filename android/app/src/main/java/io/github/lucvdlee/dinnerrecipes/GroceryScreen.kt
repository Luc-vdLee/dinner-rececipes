package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun GroceryScreen(model: AppModel, g: GroceryState, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val items = remember(g.items) { g.items.sortedBy { it.createdAt } }
    val ticked = items.filter { it.checked }
    val left = items.size - ticked.size
    val total = r.listTotal(items, model.prices, model.storeId)
    val basics = remember(r, g.items, model.queue, model.prices) { model.basics(g.items) }
    val editing = model.editing && items.isNotEmpty()
    var item by remember { mutableStateOf<Grocery?>(null) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "top") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                PageTitle("Groceries", Modifier.weight(1f))
                Surface({ model.pickStore = !model.pickStore }, shape = RoundedCornerShape(14.dp), color = k.card) {
                    Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(r.store(model.storeId).name, style = type.labelMedium)
                        Icon(if (model.pickStore) Ic.up else Ic.down, "Pick a store", Modifier.size(18.dp), tint = k.fg)
                    }
                }
            }
        }
        if (model.pickStore) item(key = "stores") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                r.stores.forEach { s -> Chip(s.name, s.id == model.storeId) { model.selectStore(s.id); model.pickStore = false } }
            }
        }
        item(key = "add") { AddField(enabled = !g.broken) { model.addGrocery(it) } }
        model.groceryDup?.let { p -> item(key = "dup") { DupCard(p) } }
        g.notice?.let { item(key = "notice") { Notice(it) } }
        if (g.signedInAs == null && g.canSignIn) item(key = "signin") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                Text("This list is only on this phone.", style = type.bodyMedium, color = k.muted, modifier = Modifier.weight(1f))
                LinkButton("Sign in to share it", model::openSettings)
            }
        }
        if (!g.loaded) item(key = "loading") { Text("Loading your list…", style = type.bodyLarge, color = k.muted, modifier = Modifier.padding(4.dp)) }
        else if (items.isEmpty()) item(key = "empty") {
            Panel(padding = PaddingValues(22.dp)) {
                Text(if (model.queue.isEmpty()) "Nothing on the list. Pick a meal and its groceries show up here, or add something yourself." else "Nothing left on the list.", style = type.bodyLarge)
                if (model.queue.isEmpty()) BigButton("Pick a meal", model::openAdd, Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        } else item(key = "count") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                if (left == 0) Text("You have everything.", style = type.titleMedium, color = k.ready, modifier = Modifier.weight(1f))
                else Text("$left left" + (total?.let { ", about \$${it.roundToInt()} for the meals" } ?: ""), style = type.bodyMedium, fontWeight = FontWeight.SemiBold, color = k.muted, modifier = Modifier.weight(1f))
                LinkButton(if (editing) "Done" else "Edit", { model.editing = !editing })
            }
        }
        if (editing) item(key = "clear") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ticked.isNotEmpty()) BigButton("Remove ticked", { model.removeGroceries(ticked); model.editing = false }, color = k.card, onColor = k.accent)
                BigButton("Remove all", { model.removeGroceries(items); model.editing = false }, color = k.card, onColor = k.accent)
            }
        }
        sections(r, model.storeId, items) { sec, list ->
            item(key = "sec-${sec.id}") {
                Panel(padding = PaddingValues(start = 16.dp, end = if (editing) 4.dp else 16.dp, top = 14.dp, bottom = 6.dp)) {
                    Text(sec.label, style = type.titleSmall, color = k.accent, modifier = Modifier.semantics { heading() })
                    list.forEach { it2 ->
                        val row = r.listRow(it2, model.queue)
                        if (editing) EditRow(row, open = { item = it2 }, remove = { model.removeGroceries(listOf(it2)) })
                        else GroceryLine(row) { on -> model.groceries.setChecked(it2, on) }
                    }
                }
            }
        }
        if (basics.isNotEmpty()) item(key = "basics") { Basics(model, basics, model.showBasics) { model.showBasics = !model.showBasics } }
    }

    item?.let { g0 -> ItemDialog(model, r, g0) { item = null } }
}

/** The list cut into the store's sections, in its walking order. */
fun LazyListScope.sections(r: Recipes, storeId: String, items: List<Grocery>, show: LazyListScope.(Section, List<Grocery>) -> Unit) {
    r.sectionsFor(storeId).forEach { sec ->
        val here = items.filter { (if (r.sectionById.containsKey(it.section)) it.section else "other") == sec.id }
        if (here.isNotEmpty()) show(sec, here)
    }
}

/** One thing to buy: tap anywhere on the line to tick it. */
@Composable
fun GroceryLine(row: ListRow, onChange: (Boolean) -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val on = row.g.checked
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        CheckBoxMark(on)
        Column(Modifier.weight(1f)) {
            Text(row.name, style = type.bodyLarge, fontWeight = if (on) FontWeight.Normal else FontWeight.SemiBold, color = if (on) k.muted else k.fg,
                textDecoration = if (on) TextDecoration.LineThrough else null)
            val about = if (on) row.g.checkedBy?.takeIf { it.isNotEmpty() }?.let { "Ticked by $it" }.orEmpty() else row.about
            if (about.isNotEmpty()) Text(about, style = type.bodySmall, color = k.muted)
        }
        if (row.amount.isNotEmpty()) Text(row.amount, style = type.bodyMedium, color = k.muted, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 120.dp))
    }
}

@Composable
private fun EditRow(row: ListRow, open: () -> Unit, remove: () -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClickLabel = "Change", onClick = open).padding(vertical = 9.dp)) {
            Text(row.name, style = type.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(listOf(row.amount, row.about).filter { it.isNotEmpty() }.joinToString(". ").ifEmpty { "Tap to add an amount" }, style = type.bodySmall, color = k.muted)
        }
        IconButton(remove, Modifier.size(48.dp)) { Icon(Ic.close, "Remove ${row.name}", Modifier.size(22.dp), tint = k.muted) }
    }
}

@Composable
private fun Basics(model: AppModel, basics: List<Basic>, open: Boolean, toggle: () -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val must = basics.filter { !it.optional }
    val extra = basics.filter { it.optional }
    Surface(Modifier.fillMaxWidth(), shape = PanelShape, color = k.card) {
        Column {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (must.isEmpty()) "${extra.size} optional extra" + (if (extra.size > 1) "s" else "") else "Check you have ${must.size} basic" + if (must.size > 1) "s" else "",
                    style = type.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(if (open) Ic.up else Ic.down, null, Modifier.size(20.dp), tint = k.fg)
            }
            if (open) Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp)) {
                must.forEach { BasicRow(model, it) }
                if (must.isNotEmpty() && extra.isNotEmpty()) Text("Optional", style = type.titleSmall, color = k.muted, modifier = Modifier.padding(top = 10.dp))
                extra.forEach { BasicRow(model, it) }
            }
        }
    }
}

@Composable
private fun BasicRow(model: AppModel, b: Basic) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(b.item.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        LinkButton("Buy", { model.buyBasic(b) }, Modifier.semantics { contentDescription = "Buy ${b.item.label}" })
    }
}

@Composable
private fun AddField(enabled: Boolean, add: (String) -> Unit) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    fun submit() { if (text.isNotBlank()) { add(text); text = "" } else focus.requestFocus() }
    Surface(shape = ButtonShape, color = k.card) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(text, { text = it }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Add an item" }.padding(vertical = 14.dp), enabled,
                textStyle = type.bodyLarge.copy(color = k.fg), singleLine = true, cursorBrush = SolidColor(k.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                decorationBox = { inner -> Box { if (text.isEmpty()) Text("Add an item", style = type.bodyLarge, color = k.muted); inner() } })
            Surface(::submit, Modifier.size(48.dp).padding(2.dp), enabled, shape = RoundedCornerShape(12.dp), color = k.accentSoft) {
                Box(contentAlignment = Alignment.Center) { Icon(Ic.plus, "Add it to the list", tint = k.accent) }
            }
        }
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
                if (fromMeal) Text("The amount comes from the recipe.", style = MaterialTheme.typography.bodyMedium, color = k.muted)
                else OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Amount or note") }, shape = ButtonShape,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = k.accent, unfocusedBorderColor = k.box, cursorColor = k.accent, focusedLabelColor = k.accent))
                Picker("Section", r.sectionById[section]?.label ?: "Other", r.sections, { it.label }, { section = it.id })
            }
        },
        confirmButton = { LinkButton("Save", { model.groceries.setDetails(g, note.trim(), section); close() }) },
        dismissButton = { LinkButton("Cancel", close, color = k.muted) },
        containerColor = k.card, shape = PanelShape,
    )
}
