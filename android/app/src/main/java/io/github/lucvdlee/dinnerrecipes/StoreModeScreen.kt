package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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

    Column(Modifier.fillMaxSize().background(k.bg).statusBarsPadding()) {
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 12.dp)) {
            Text(store.name, style = type.titleLarge, modifier = Modifier.semantics { heading() })
            Text(if (!g.loaded) "Loading your list…" else if (items.isEmpty()) "Nothing on the list." else if (left.isEmpty()) "You have everything." else "${left.size} left, in this store’s order", style = type.bodyMedium, color = k.muted)
        }
        g.notice?.let { Notice(it) }
        TimerStrips(model, timers)
        // Ticked things leave their aisle and end up in the cart at the bottom.
        AisleList(aisles(r, store.chain, left) + if (got.isEmpty()) emptyList() else listOf(Aisle("cart", "In your cart", got, cart = true)), Modifier.weight(1f),
            row = { gi -> GroceryLine(r.listRow(gi, model.queue)) { on -> model.groceries.setChecked(gi, on) } }) {}
        GoButton("Done shopping", { if (loose.isNotEmpty()) finishing = true else model.storeMode.end() }, Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp))
    }

    if (finishing) {
        AlertDialog(
            onDismissRequest = { finishing = false },
            title = { Text("Done shopping", style = type.titleLarge) },
            text = { Text("Take the ${loose.size} ticked ${if (loose.size == 1) "item" else "items"} off the grocery list?" + (if (loose.size < got.size) " What you bought for your dinners stays ticked until you've cooked them." else "") +
                if (g.shared) " This changes the shared list for everyone." else "", style = type.bodyMedium) },
            confirmButton = { LinkButton("Remove", { model.groceries.remove(loose.map { it.id }); finishing = false; model.storeMode.end() }) },
            dismissButton = { LinkButton("Keep", { finishing = false; model.storeMode.end() }, color = k.muted) },
            containerColor = k.bg, shape = DialogShape,
        )
    }
}
