package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Store mode: only the grocery list, in this store's order, with ticked items at the bottom. */
@Composable
fun StoreModeScreen(model: AppModel, store: SavedStore, g: GroceryState, timers: Map<String, TimerState>) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val items = g.items.sortedBy { it.createdAt }
    val left = items.filter { !it.checked }
    val got = items.filter { it.checked }
    // What was bought for a planned meal stays ticked until that meal is cooked, so the meal reads as ready to cook.
    val loose = got.filter { gi -> gi.plan.keys.none { id -> model.queue.any { it.id == id } } }
    var finishing by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = k.bg,
        bottomBar = {
            Surface(color = k.card) {
                BigButton("Done shopping", { if (loose.isNotEmpty()) finishing = true else model.storeMode.end() },
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp))
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PageTitle(store.name)
                    if (left.isEmpty() && items.isNotEmpty()) Text("You have everything.", style = type.titleMedium, color = k.ready)
                    else Text(if (!g.loaded) "Loading your list…" else if (items.isEmpty()) "Nothing on the list." else "${left.size} left, in this store's order", style = type.bodyMedium, color = k.muted)
                }
            }
            g.notice?.let { item { Notice(it) } }
            if (timers.isNotEmpty()) item { TimerDock(model, timers) }
            sections(r, store.chain, left) { sec, list ->
                item(key = "s-${sec.id}") {
                    Panel(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
                        Text(sec.label, style = type.titleSmall, color = k.accent, modifier = Modifier.semantics { heading() })
                        list.forEach { gi -> GroceryLine(r.listRow(gi, model.queue)) { on -> model.groceries.setChecked(gi, on) } }
                    }
                }
            }
            if (got.isNotEmpty()) item(key = "s-got") {
                Panel(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
                    Text("In your cart", style = type.titleSmall, color = k.muted, modifier = Modifier.semantics { heading() })
                    got.forEach { gi -> GroceryLine(r.listRow(gi, model.queue)) { on -> model.groceries.setChecked(gi, on) } }
                }
            }
        }
    }

    if (finishing) {
        AlertDialog(
            onDismissRequest = { finishing = false },
            title = { Text("Done shopping", style = type.titleLarge) },
            text = { Text("Take the ${loose.size} ticked ${if (loose.size == 1) "item" else "items"} off the grocery list?" + (if (loose.size < got.size) " What you bought for your meals stays ticked until you've cooked them." else "") +
                if (g.shared) " This changes the shared list for everyone." else "", style = type.bodyMedium) },
            confirmButton = { LinkButton("Remove", { model.groceries.remove(loose.map { it.id }); finishing = false; model.storeMode.end() }) },
            dismissButton = { LinkButton("Keep", { finishing = false; model.storeMode.end() }, color = k.muted) },
            containerColor = k.card, shape = PanelShape,
        )
    }
}
