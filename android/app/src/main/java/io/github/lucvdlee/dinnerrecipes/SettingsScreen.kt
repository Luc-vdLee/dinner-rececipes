package io.github.lucvdlee.dinnerrecipes

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private val ENTER_OPTIONS = listOf(100 to "100 m (330 ft)", 150 to "150 m (500 ft)", 200 to "200 m (650 ft)", 300 to "300 m (1,000 ft)")
private val EXIT_OPTIONS = listOf(300 to "300 m (1,000 ft)", 400 to "400 m (¼ mile)", 600 to "600 m (⅜ mile)", 800 to "800 m (½ mile)")
private val TEXT_SIZES = listOf(0.9f to "Small", 1f to "Normal", 1.15f to "Large", 1.3f to "Extra large")
private val THEMES = listOf("system" to "Same as phone", "light" to "Light", "dark" to "Dark")

@Composable
fun SettingsScreen(model: AppModel, g: GroceryState, device: Device, modifier: Modifier = Modifier) {
    val r = model.recipes ?: return
    val k = LocalKitchen.current
    val stores by model.storeMode.stores.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SavedStore?>(null) }
    var adding by remember { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 32.dp)) {
        item { BigTitle("Settings", 76, Modifier.padding(bottom = 14.dp), lines = 1) }
        item { SettingsHeading("Shared list") }
        item { AccountCard(model, g) }

        item { SettingsHeading("Store mode") }
        item {
            Column(Modifier.padding(bottom = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Offer store mode at my stores", style = MaterialTheme.typography.titleMedium)
                        Text("Your grocery list in the store's order, with the screen kept on until you leave.",
                            style = MaterialTheme.typography.bodyMedium, color = k.muted)
                    }
                    Switch(checked = model.storeModeOn, onCheckedChange = { on ->
                        if (!on) { model.changeStoreModeOn(false); return@Switch }
                        device.askLocation(false) { ok ->
                            model.changeStoreModeOn(ok)
                            model.settingsNote = if (ok) "" else "Store mode needs your location. Allow it for this app in the phone's settings."
                        }
                    }, colors = SwitchDefaults.colors(checkedTrackColor = k.fg, checkedThumbColor = k.bg, uncheckedTrackColor = k.bg, uncheckedThumbColor = k.fg, uncheckedBorderColor = k.fg))
                }
                if (model.storeModeOn) {
                    HorizontalDivider(color = k.fill, modifier = Modifier.padding(vertical = 12.dp))
                    Text("When to ask", style = MaterialTheme.typography.titleSmall)
                    Option("Only while the app is open", "Checks your location about once a minute while the app is on screen.",
                        model.storeModeWhen == "open") { model.changeStoreModeWhen("open"); model.settingsNote = "" }
                    Option("Also when the app is closed", "Sends a notification when you arrive. Needs location set to “Allow all the time”.",
                        model.storeModeWhen == "always") {
                        device.askLocation(true) { ok ->
                            if (ok) { model.changeStoreModeWhen("always"); model.settingsNote = "" }
                            else model.settingsNote = "To ask with the app closed, set Location to “Allow all the time” for this app in the phone's settings, then pick this again."
                        }
                    }
                    HorizontalDivider(color = k.fill, modifier = Modifier.padding(vertical = 12.dp))
                    Picker("Ask when I'm within", ENTER_OPTIONS.firstOrNull { it.first == model.enterMeters }?.second ?: "${model.enterMeters} m",
                        ENTER_OPTIONS, { it.second }, { model.setDistances(it.first, model.exitMeters) })
                    Picker("End store mode once I'm", (EXIT_OPTIONS.firstOrNull { it.first == model.exitMeters }?.second ?: "${model.exitMeters} m") + " away",
                        EXIT_OPTIONS.filter { it.first > model.enterMeters }, { it.second + " away" }, { model.setDistances(model.enterMeters, it.first) },
                        Modifier.padding(top = 8.dp))
                    Text("It waits until you've been that far away for 2 minutes, so walking through the parking lot doesn't end it.",
                        style = MaterialTheme.typography.bodySmall, color = k.muted, modifier = Modifier.padding(top = 6.dp))
                }
                if (model.settingsNote.isNotEmpty())
                    Text(model.settingsNote, style = MaterialTheme.typography.bodyMedium, color = k.fg, modifier = Modifier.padding(top = 10.dp))
            }
        }

        item { SettingsHeading("My stores") }
        item {
            Column(Modifier.padding(bottom = 20.dp)) {
                if (stores.isEmpty()) Text("No stores saved yet.", style = MaterialTheme.typography.bodyMedium, color = k.muted)
                stores.forEachIndexed { i, s ->
                    if (i > 0) HorizontalDivider(color = k.fill)
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { editing = s }.heightIn(min = 56.dp).padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium)
                            Text("${r.store(s.chain).name} layout", style = MaterialTheme.typography.bodySmall, color = k.muted)
                        }
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit ${s.name}", tint = k.muted)
                    }
                }
                GoButton("I’m at a store, remember it", { adding = true }, Modifier.fillMaxWidth().padding(top = 10.dp), line = true)
                Text("Stand inside the store and tap this. The store mode prompt then comes up here on every visit.",
                    style = MaterialTheme.typography.bodySmall, color = k.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item { SettingsHeading("Look") }
        item {
            Column(Modifier.padding(bottom = 20.dp)) {
                Text("Dark mode", style = MaterialTheme.typography.titleSmall)
                Choices(THEMES, model.theme, model::changeTheme)
                Text("Text size", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
                Choices(TEXT_SIZES, model.textScale, model::changeTextScale)
            }
        }
    }

    editing?.let { s ->
        StoreDialog(r, title = "Edit store", startName = s.name, startChain = s.chain,
            onSave = { name, chain -> model.storeMode.updateStore(s.id, name, chain); editing = null },
            onDelete = { model.storeMode.deleteStore(s.id); editing = null },
            onCancel = { editing = null })
    }
    if (adding) AddStoreDialog(model, r, device) { adding = false }
}

@Composable
private fun SettingsHeading(text: String) = Column {
    HorizontalDivider(thickness = 2.dp, color = LocalKitchen.current.fill)
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp).semantics { heading() })
}

@Composable
private fun <T> Choices(options: List<Pair<T, String>>, now: T, onPick: (T) -> Unit) = FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
    options.forEach { (v, label) -> Chip(label, now == v, { onPick(v) }) }
}

@Composable
private fun AccountCard(model: AppModel, g: GroceryState) {
    val k = LocalKitchen.current
    val type = MaterialTheme.typography
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()
    Column(Modifier.padding(bottom = 20.dp)) {
        if (g.signedInAs != null) Text("Signed in as ${g.signedInAs}", style = type.titleMedium)
        else if (g.canSignIn) Text("Sign in to share dinners and groceries with your household.", style = type.titleMedium)
        Text(g.status, style = type.bodyMedium, color = k.muted, modifier = Modifier.padding(top = 4.dp))
        if (g.signedInAs != null) Chip("Sign out", false, { model.groceries.signOut() }, Modifier.padding(top = 12.dp))
        else if (g.canSignIn) GoButton("Sign in with Google", { activity?.let { a -> scope.launch { model.groceries.signIn(a) } } }, Modifier.fillMaxWidth().padding(top = 12.dp))
    }
}

@Composable
private fun Option(label: String, hint: String?, selected: Boolean, onClick: () -> Unit) {
    val k = LocalKitchen.current
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(role = Role.RadioButton, onClick = onClick).padding(vertical = 2.dp)) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = k.fg, unselectedColor = k.muted))
        Column(Modifier.weight(1f).padding(top = 11.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = k.muted)
        }
    }
}

@Composable
private fun AddStoreDialog(model: AppModel, r: Recipes, device: Device, close: () -> Unit) {
    var where by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var problem by remember { mutableStateOf("") }
    var tries by remember { mutableStateOf(0) }
    LaunchedEffect(tries) {
        problem = ""
        if (!device.canLocate) {
            device.askLocation(false) { ok -> if (ok) tries++ else problem = "The app needs your location to remember a store. Allow it in the phone's settings." }
            return@LaunchedEffect
        }
        where = device.locate()
        if (where == null) problem = "Couldn't get your location. Check that location is on, then try again."
    }
    val w = where
    if (w == null) {
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Remember this store", style = MaterialTheme.typography.titleLarge) },
            text = { Text(problem.ifEmpty { "Finding your location…" }, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { if (problem.isNotEmpty()) LinkButton("Try again", { tries++ }) },
            dismissButton = { LinkButton("Cancel", close, color = LocalKitchen.current.muted) },
            containerColor = LocalKitchen.current.bg, shape = DialogShape,
        )
        return
    }
    StoreDialog(r, title = "Remember this store", startName = "", startChain = model.storeId,
        onSave = { name, chain -> model.storeMode.addStore(name, chain, w.first, w.second); close() },
        onDelete = null, onCancel = close)
}

@Composable
private fun StoreDialog(
    r: Recipes, title: String, startName: String, startChain: String,
    onSave: (String, String) -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit,
) {
    val k = LocalKitchen.current
    var name by remember { mutableStateOf(startName) }
    var chain by remember { mutableStateOf(startChain) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name, e.g. Publix Town Park") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = k.fg, unfocusedBorderColor = k.muted, cursorColor = k.fg, focusedLabelColor = k.fg))
                Picker("Store layout", r.store(chain).name, r.stores, { it.name }, { chain = it.id })
                if (onDelete != null) LinkButton("Delete this store", onDelete)
            }
        },
        confirmButton = {
            LinkButton("Save", { onSave(name.trim(), chain) }, enabled = name.isNotBlank())
        },
        dismissButton = { LinkButton("Cancel", onCancel, color = k.muted) },
        containerColor = k.bg, shape = DialogShape,
    )
}
