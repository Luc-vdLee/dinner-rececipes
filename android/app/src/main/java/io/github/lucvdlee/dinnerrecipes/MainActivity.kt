package io.github.lucvdlee.dinnerrecipes

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the screens need from the phone itself: location and permissions. */
interface Device {
    val canLocate: Boolean
    /** Asks for location (and, with background, "Allow all the time" plus notifications). Calls done with the result. */
    fun askLocation(background: Boolean, done: (Boolean) -> Unit)
    suspend fun locate(): Pair<Double, Double>?
}

object NoDevice : Device {
    override val canLocate = false
    override fun askLocation(background: Boolean, done: (Boolean) -> Unit) = done(false)
    override suspend fun locate(): Pair<Double, Double>? = null
}

class MainActivity : ComponentActivity(), Device {
    private val app get() = application as DinnerApp
    private val model: AppModel by viewModels {
        viewModelFactory {
            initializer { (application as DinnerApp).run { AppModel(prefs, timers, groceries, site, storeMode) } }
        }
    }

    // Asked the first time a cooking timer starts, so "time's up" can ring with the app closed.
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var askedNotify = false

    private var permissionDone: ((Map<String, Boolean>) -> Unit)? = null
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val d = permissionDone; permissionDone = null; d?.invoke(r)
    }
    private fun request(vararg p: String, done: (Map<String, Boolean>) -> Unit) { permissionDone = done; permissions.launch(arrayOf(*p)) }

    override val canLocate get() = app.storeGeo.canLocate
    override suspend fun locate() = app.storeGeo.locate()

    override fun askLocation(background: Boolean, done: (Boolean) -> Unit) {
        val geo = app.storeGeo
        fun notifications(then: () -> Unit) {
            if (Build.VERSION.SDK_INT >= 33 && !geo.has(Manifest.permission.POST_NOTIFICATIONS))
                request(Manifest.permission.POST_NOTIFICATIONS) { then() } else then()
        }
        fun backgroundStep() {
            if (!background) { done(geo.canLocate); return }
            if (geo.canLocateInBackground) { notifications { done(true) }; return }
            // On Android 11+ this opens the app's location page, where "Allow all the time" is picked.
            request(Manifest.permission.ACCESS_BACKGROUND_LOCATION) { notifications { done(geo.canLocateInBackground) } }
        }
        if (geo.canLocate) backgroundStep()
        else request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) {
            if (geo.canLocate) backgroundStep() else done(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        lifecycleScope.launch {
            model.timers.state.collect { m ->
                if (m.isNotEmpty() && !askedNotify && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askedNotify = true
                    notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        // Store mode while the app is open: a location check about every minute.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (model.storeModeOn && canLocate) app.storeGeo.locate()?.let { (lat, lon) -> model.storeMode.onLocation(lat, lon) }
                    delay(60_000)
                }
            }
        }
        // First launch with store mode: explain, then ask for location.
        if (model.storeModeOn && !canLocate && !app.prefs.askedLocation) model.showLocationIntro = true
        // "Allow all the time" may have been taken away in the phone's settings.
        if (model.storeModeWhen == "always" && !app.storeGeo.canLocateInBackground) model.changeStoreModeWhen("open")
        setContent {
            val dark = when (model.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
            LaunchedEffect(dark) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
                }
            }
            KitchenTheme(dark = dark, textScale = model.textScale) {
                DinnerScreen(model, device = this, keepScreenOn = { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                })
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    /** Tapped the arrival notification. */
    private fun handleIntent(i: Intent?) {
        i?.getStringExtra(StoreGeo.EXTRA_ENTER)?.let { id -> model.enterStoreMode(id); i.removeExtra(StoreGeo.EXTRA_ENTER) }
    }

    override fun onStart() { super.onStart(); app.visible++ }
    override fun onStop() { super.onStop(); app.visible-- }
}

private const val WAKE_IDLE_MS = 10 * 60 * 1000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DinnerScreen(model: AppModel, device: Device = NoDevice, keepScreenOn: (Boolean) -> Unit) {
    val k = LocalKitchen.current
    val timers by model.timers.state.collectAsStateWithLifecycle()
    val groceries by model.groceries.state.collectAsStateWithLifecycle()
    val inStore by model.storeMode.active.collectAsStateWithLifecycle()
    val prompt by model.storeMode.prompt.collectAsStateWithLifecycle()

    // New recipes and prices each time the app comes to the front, like reopening the website.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.refresh() }

    // Screen stays on in store mode, while a timer runs, or while the cooking steps are open and
    // were touched in the last 10 minutes. Otherwise the phone may sleep.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val timerRunning = timers.values.any { it.running }
    val cooking = inStore == null && model.page is Page.Cook && now - model.lastCookTouch < WAKE_IDLE_MS
    LaunchedEffect(timerRunning, cooking, model.lastCookTouch, inStore) {
        keepScreenOn(inStore != null || timerRunning || cooking)
        if (!timerRunning && cooking) { delay(WAKE_IDLE_MS); now = System.currentTimeMillis() }
    }

    val store = model.storeMode.store(inStore)
    val page = model.page
    val meal = (page as? Page.Cook)?.let { p -> model.queue.firstOrNull { it.id == p.id } }
    BoxWithConstraints(Modifier.fillMaxSize().background(k.bg)) {
        CompositionLocalProvider(LocalPageHeight provides maxHeight, LocalPageWidth provides maxWidth - with(LocalDensity.current) { WindowInsets.safeDrawing.let { it.getLeft(this, LayoutDirection.Ltr) + it.getRight(this, LayoutDirection.Ltr) }.toDp() }) {
            if (store != null) {
                StoreModeScreen(model, store, groceries, timers)
            } else if (page is Page.Ask || meal != null) {
                BackHandler { model.back() }
                if (page is Page.Ask) AskScreen(model, page) else CookScreen(model, meal!!, groceries, timers, Modifier.safeDrawingPadding())
                ToastBar(model, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 4.dp))
            } else {
                if (model.tab != "meals") BackHandler { if (model.adding) model.adding = false else if (model.editing) model.editing = false else model.selectTab("meals") }
                Column {
                    Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding()) {
                        when (model.tab) {
                            "groceries" -> GroceryScreen(model, groceries, timers)
                            "settings" -> Column { TimerStrips(model, timers); SettingsScreen(model, groceries, device) }
                            else -> DinnersScreen(model, groceries, timers)
                        }
                        ToastBar(model, Modifier.align(Alignment.BottomCenter))
                    }
                    // While typing, the keyboard takes their place.
                    if (!WindowInsets.isImeVisible) Tabs(model, groceries.items.count { !it.checked })
                }
            }
            model.partSheet?.let { PartSheetView(model, it) }
            if (model.pickStore) StoreSheet(model)
            model.detailOf?.let { DetailSheet(model, it) }
        }
    }

    // Arrived at a saved store with the app open.
    val p = prompt
    if (p != null && store == null) {
        val chain = model.recipes?.store(p.chain)?.name ?: p.name
        Ask("You're at ${p.name}", "Enter store mode? Your grocery list opens in $chain order and the screen stays on until you leave.",
            "Enter store mode", { model.enterStoreMode(p.id) }, "Not now", { model.storeMode.decline(p.id) })
    }

    if (model.showLocationIntro) Ask("Store mode", "When you're at one of your grocery stores, the app can offer to open your grocery list in that " +
        "store's order and keep the screen on. For that it needs your location. It only checks it while " +
        "the app is open, unless you change that in Settings.",
        "Allow location", { device.askLocation(false) { ok -> model.locationIntroDone(ok) } }, "Not now", { model.locationIntroDone(false) }, mustAnswer = true)
}

@Composable
private fun Ask(title: String, text: String, yes: String, onYes: () -> Unit, no: String, onNo: () -> Unit, mustAnswer: Boolean = false) = AlertDialog(
    onDismissRequest = { if (!mustAnswer) onNo() },
    title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = { LinkButton(yes, onYes) },
    dismissButton = { LinkButton(no, onNo, color = LocalKitchen.current.muted) },
    containerColor = LocalKitchen.current.bg, shape = DialogShape,
)

/** Dinners, Groceries and Settings. The number is how much is left to buy. */
@Composable
private fun Tabs(model: AppModel, left: Int) = Bar {
    val k = LocalKitchen.current
    // On a narrow phone or with large text the pills need all the room they can get.
    val tight = LocalPageWidth.current < 370.dp * LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().background(k.bg).navigationBarsPadding().heightIn(min = 68.dp).selectableGroup().padding(horizontal = if (tight) 4.dp else 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        listOf("meals" to "Dinners", "groceries" to "Groceries", "settings" to "Settings").forEach { (id, label) ->
            val on = model.tab == id
            Row(Modifier.clip(PillShape).background(if (on) k.fg else k.bg).selectable(on, role = Role.Tab) { model.selectTab(id) }.heightIn(min = 50.dp).padding(horizontal = if (tight) 10.dp else 20.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                val color = if (on) k.bg else k.fg
                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, color = color, maxLines = 1)
                if (id == "groceries" && left > 0) Text("$left", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = color, modifier = Modifier.semantics { contentDescription = "$left to buy" })
            }
        }
    }
}

/** A short message with at most one thing to tap, gone after a few seconds. */
@Composable
private fun ToastBar(model: AppModel, modifier: Modifier) {
    val t = model.toast ?: return
    val k = LocalKitchen.current
    LaunchedEffect(t) { delay(if (t.action == null) 4_000 else 8_000); model.closeToast(t) }
    Surface(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(29.dp), color = k.fg, contentColor = k.bg) {
        Row(Modifier.heightIn(min = 58.dp).padding(start = 22.dp, end = 10.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (t.action != null) LinkButton(t.action, { model.closeToast(t); t.run() }, color = k.bg)
        }
    }
}
