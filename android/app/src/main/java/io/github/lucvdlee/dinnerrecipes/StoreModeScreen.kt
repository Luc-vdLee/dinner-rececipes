package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** Store mode: only the grocery list, in this store's order, with checked items at the bottom. */
@Composable
fun StoreModeScreen(model: AppModel, store: SavedStore, g: GroceryState) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val layout = r.store(store.chain)
    val items = g.items.sortedBy { it.createdAt }
    val left = items.filter { !it.checked }
    val got = items.filter { it.checked }
    var finishing by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = k.bg,
        bottomBar = {
            Surface(color = k.card) {
                Button(
                    onClick = { if (got.isNotEmpty()) finishing = true else model.storeMode.end() },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).heightIn(min = 56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = k.accent, contentColor = k.onAccent),
                ) { Text("Done shopping", style = MaterialTheme.typography.titleMedium, color = k.onAccent) }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)) {
            item {
                Text("STORE MODE", style = MaterialTheme.typography.labelSmall, color = k.accent)
                Text(store.name, style = MaterialTheme.typography.displaySmall)
                Text("Sorted by the ${layout.name} layout. The screen stays on until you leave or tap Done shopping.",
                    style = MaterialTheme.typography.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                ProgressRow(got.size, items.size, null)
            }
            if (items.isEmpty()) item { Empty(if (g.loaded) "Your grocery list is empty." else "Loading your grocery list…") }
            else if (left.isEmpty()) item { Empty("Everything's in your cart.") }
            var n = 0
            r.sectionsFor(store.chain).forEach { sec ->
                val inSec = left.filter { (if (r.sectionById.containsKey(it.section)) it.section else "other") == sec.id }
                if (inSec.isEmpty()) return@forEach
                n++
                val num = n
                item(key = "s-sec-${sec.id}") { SectionHeading(num, sec.label) }
                inSec.forEach { gi -> item(key = "s-${gi.id}") { StoreRow(model, gi) } }
            }
            if (got.isNotEmpty()) {
                item(key = "s-got") {
                    Text("In your cart", style = MaterialTheme.typography.titleLarge, color = k.muted, modifier = Modifier.padding(top = 22.dp, bottom = 4.dp))
                }
                got.forEach { gi -> item(key = "s-${gi.id}") { StoreRow(model, gi) } }
            }
        }
    }

    if (finishing) {
        val noun = if (got.size == 1) "item" else "items"
        AlertDialog(
            onDismissRequest = { finishing = false },
            title = { Text("Done shopping") },
            text = { Text("Take the ${got.size} checked $noun off the grocery list?" + if (g.shared) " This changes the shared list for everyone." else "") },
            confirmButton = { TextButton(onClick = { model.groceries.remove(got.map { it.id }); finishing = false; model.storeMode.end() }) { Text("Remove them") } },
            dismissButton = { TextButton(onClick = { finishing = false; model.storeMode.end() }) { Text("Keep them") } },
            containerColor = k.card,
        )
    }
}

@Composable
private fun StoreRow(model: AppModel, it: Grocery) {
    val k = LocalKitchen.current
    CheckRow(it.checked, { on -> model.groceries.setChecked(it, on) }) {
        Column {
            Text(it.name, style = MaterialTheme.typography.titleMedium, textDecoration = if (it.checked) TextDecoration.LineThrough else null)
            if (it.note.isNotEmpty()) Text(it.note, style = MaterialTheme.typography.bodyMedium, color = k.muted)
        }
    }
}
