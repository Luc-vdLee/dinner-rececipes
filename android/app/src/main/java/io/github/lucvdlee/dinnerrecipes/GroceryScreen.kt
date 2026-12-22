package io.github.lucvdlee.dinnerrecipes

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun GroceryScreen(model: AppModel, g: GroceryState, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val items = g.items.sortedBy { it.createdAt }
    val done = items.count { it.checked }
    var confirm by remember { mutableStateOf<String?>(null) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp)) {
        item {
            Text("Grocery list", style = MaterialTheme.typography.displaySmall)
            Text("Anything you need from ${r.store(model.storeId).name}, sorted by its typical layout.",
                style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
        }
        item { ListStatus(model, g) }
        item { AddForm(model, r, enabled = !g.broken) }
        model.groceryDup?.let { p -> item { Column(Modifier.padding(top = 8.dp)) { DupCard(p) } } }
        item {
            Column(Modifier.padding(top = 12.dp)) {
                if (items.isNotEmpty()) ProgressRow(done, items.size, null)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (done > 0) OutlinedButton(onClick = { confirm = "checked" }) { Text("Remove checked items") }
                    if (items.isNotEmpty()) TextButton(onClick = { confirm = "all" }) { Text("Remove all") }
                }
            }
        }
        if (items.isEmpty()) {
            item {
                Empty(if (g.loaded) "Your grocery list is empty. Add items above, or open the Meal planner and tap “Add to grocery list” on a meal."
                else "Loading your grocery list…")
            }
        }
        var n = 0
        r.sectionsFor(model.storeId).forEach { sec ->
            val inSec = items.filter { (if (r.sectionById.containsKey(it.section)) it.section else "other") == sec.id }
            if (inSec.isEmpty()) return@forEach
            n++
            val num = n
            item(key = "g-sec-${sec.id}") { SectionHeading(num, sec.label) }
            inSec.forEach { it2 -> item(key = "g-${it2.id}") { GroceryRow(model, it2) } }
        }
    }

    confirm?.let { what ->
        val targets = if (what == "all") items else items.filter { it.checked }
        val n = targets.size
        val noun = if (n == 1) "item" else "items"
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (what == "all") "Remove all $n $noun?" else "Remove $n checked $noun?") },
            text = { if (g.shared) Text("This changes the shared list for everyone in your household.") },
            confirmButton = { TextButton(onClick = { model.groceries.remove(targets.map { it.id }); confirm = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
            containerColor = k.card,
        )
    }
}

/** Where the list is saved; signing in lives in Settings. */
@Composable
private fun ListStatus(model: AppModel, g: GroceryState) {
    val k = LocalKitchen.current
    Column {
        Text(g.status, style = MaterialTheme.typography.bodyMedium, color = k.muted)
        if (g.signedInAs == null && g.canSignIn)
            TextButton(onClick = { model.selectTab("settings") }, contentPadding = PaddingValues(0.dp)) { Text("Sign in under Settings") }
    }
}

@Composable
fun AccountCard(model: AppModel, g: GroceryState) {
    val k = LocalKitchen.current
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()
    KCard {
        if (g.signedInAs != null) Text("Signed in as ${g.signedInAs}", style = MaterialTheme.typography.titleSmall)
        else if (g.canSignIn) Text("Sign in to see your household's shared list.", style = MaterialTheme.typography.titleSmall)
        Text(g.status, style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 4.dp))
        if (g.signedInAs != null) {
            TextButton(onClick = { model.groceries.signOut() }, contentPadding = PaddingValues(0.dp)) { Text("Sign out") }
        } else if (g.canSignIn) {
            Button(onClick = { activity?.let { a -> scope.launch { model.groceries.signIn(a) } } }, modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = k.accent, contentColor = k.onAccent)) { Text("Sign in with Google") }
        }
    }
}

@Composable
private fun AddForm(model: AppModel, r: Recipes, enabled: Boolean) {
    val k = LocalKitchen.current
    var name by rememberSaveable { mutableStateOf("") }
    var qty by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf("other") }
    var touched by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val fieldColors = OutlinedTextFieldDefaults.colors(focusedContainerColor = k.card, unfocusedContainerColor = k.card,
        focusedBorderColor = k.accent, unfocusedBorderColor = k.line, cursorColor = k.accent, focusedLabelColor = k.accent)
    fun submit() {
        val n = name.trim()
        if (n.isEmpty() || !enabled) return
        model.addGrocery(n, qty.trim(), section)
        name = ""; qty = ""; section = "other"; touched = false
        focus.requestFocus()
    }
    Column(Modifier.padding(top = 12.dp)) {
        OutlinedTextField(
            value = name, onValueChange = { name = it; if (!touched) section = r.guessSection(it) },
            label = { Text("Item") }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(focus), colors = fieldColors,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(
                value = qty, onValueChange = { qty = it }, label = { Text("Amount (optional)") }, singleLine = true,
                modifier = Modifier.weight(1f), colors = fieldColors,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            Picker("Section", r.sectionById[section]?.label ?: "Other", r.sections, { it.label }, { section = it.id; touched = true }, Modifier.weight(1f))
        }
        Button(onClick = { submit() }, enabled = enabled && name.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = k.accent, contentColor = k.onAccent)) { Text("Add to list") }
    }
}

@Composable
private fun GroceryRow(model: AppModel, it: Grocery) {
    val k = LocalKitchen.current
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            CheckRow(it.checked, { on -> model.groceries.setChecked(it, on) }) {
                Column {
                    Text(it.name, style = MaterialTheme.typography.titleMedium, textDecoration = if (it.checked) TextDecoration.LineThrough else null)
                    if (it.note.isNotEmpty()) Text(it.note, style = MaterialTheme.typography.bodyMedium, color = k.muted)
                    var by = it.addedBy?.takeIf { s -> s.isNotEmpty() }?.let { s -> "Added by $s" } ?: ""
                    if (it.checked && !it.checkedBy.isNullOrEmpty()) by += if (by.isNotEmpty()) " · checked by ${it.checkedBy}" else "Checked by ${it.checkedBy}"
                    if (by.isNotEmpty()) Text(by, style = MaterialTheme.typography.bodySmall, color = k.muted)
                }
            }
        }
        IconButton(onClick = { model.groceries.remove(listOf(it.id)) }, modifier = Modifier.padding(top = 2.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = "Remove ${it.name}", tint = k.muted)
        }
        Spacer(Modifier.width(0.dp))
    }
}
