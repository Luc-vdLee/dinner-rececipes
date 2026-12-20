package io.github.lucvdlee.dinnerrecipes

import android.Manifest
import android.content.Intent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowCompat
import androidx.lifecycle.repeatOnLifecycle
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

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

@Composable
fun DinnerScreen(model: AppModel, device: Device = NoDevice, keepScreenOn: (Boolean) -> Unit) {
    val k = LocalKitchen.current
    val timers by model.timers.state.collectAsStateWithLifecycle()
    val groceries by model.groceries.state.collectAsStateWithLifecycle()
    val inStore by model.storeMode.active.collectAsStateWithLifecycle()
    val prompt by model.storeMode.prompt.collectAsStateWithLifecycle()

    // New recipes and prices each time the app comes to the front, like reopening the website.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.refresh(); model.goToToday() }

    // Screen stays on in store mode, while a timer runs, or while the cooking steps are open and
    // were touched in the last 10 minutes. Otherwise the phone may sleep.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val timerRunning = timers.values.any { !it.finished }
    val cooking = inStore == null && model.tab == "meals" && model.view == "cook" && now - model.lastCookTouch < WAKE_IDLE_MS
    LaunchedEffect(timerRunning, cooking, model.lastCookTouch, inStore) {
        keepScreenOn(inStore != null || timerRunning || cooking)
        if (!timerRunning && cooking) { delay(WAKE_IDLE_MS); now = System.currentTimeMillis() }
    }

    val store = model.storeMode.store(inStore)
    if (store != null) {
        StoreModeScreen(model, store, groceries)
    } else Scaffold(
        containerColor = k.bg,
        bottomBar = {
            NavigationBar(containerColor = k.card) {
                val colors = NavigationBarItemDefaults.colors(indicatorColor = k.accentSoft, selectedIconColor = k.accent,
                    selectedTextColor = k.fg, unselectedIconColor = k.muted, unselectedTextColor = k.muted)
                NavigationBarItem(
                    selected = model.tab == "meals", onClick = { model.selectTab("meals") }, colors = colors,
                    icon = { Icon(Icons.Outlined.RestaurantMenu, contentDescription = null) },
                    label = { Text("Meals") },
                )
                NavigationBarItem(
                    selected = model.tab == "planner", onClick = { model.selectTab("planner") }, colors = colors,
                    icon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
                    label = { Text("Meal planner") },
                )
                val left = groceries.items.count { !it.checked }
                NavigationBarItem(
                    selected = model.tab == "groceries", onClick = { model.selectTab("groceries") }, colors = colors,
                    icon = {
                        BadgedBox(badge = { if (left > 0) Badge(containerColor = k.accent, contentColor = k.onAccent) { Text("$left") } }) {
                            Icon(Icons.AutoMirrored.Outlined.ListAlt, contentDescription = null)
                        }
                    },
                    label = { Text("Grocery list") },
                )
                NavigationBarItem(
                    selected = model.tab == "settings", onClick = { model.selectTab("settings") }, colors = colors,
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                )
            }
        },
    ) { pad ->
        when (model.tab) {
            "groceries" -> GroceryScreen(model, groceries, Modifier.padding(pad))
            "planner" -> PlannerScreen(model, groceries, Modifier.padding(pad))
            "settings" -> SettingsScreen(model, groceries, device, Modifier.padding(pad))
            else -> MealsScreen(model, timers, Modifier.padding(pad))
        }
    }

    // Arrived at a saved store with the app open.
    val p = prompt
    if (p != null && store == null) {
        val chain = model.recipes?.store(p.chain)?.name ?: p.name
        AlertDialog(
            onDismissRequest = { model.storeMode.decline(p.id) },
            title = { Text("You're at ${p.name}") },
            text = { Text("Enter store mode? Your grocery list opens in $chain order and the screen stays on until you leave.") },
            confirmButton = { TextButton(onClick = { model.enterStoreMode(p.id) }) { Text("Enter store mode") } },
            dismissButton = { TextButton(onClick = { model.storeMode.decline(p.id) }) { Text("Not now") } },
            containerColor = k.card,
        )
    }

    if (model.showLocationIntro) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("New: store mode") },
            text = {
                Text("When you're at one of your grocery stores, the app can offer to open your grocery list in that " +
                    "store's order and keep the screen on. For that it needs your location. It only checks it while " +
                    "the app is open, unless you change that in Settings.")
            },
            confirmButton = { TextButton(onClick = { device.askLocation(false) { ok -> model.locationIntroDone(ok) } }) { Text("Allow location") } },
            dismissButton = { TextButton(onClick = { model.locationIntroDone(false) }) { Text("Not now") } },
            containerColor = k.card,
        )
    }
}
