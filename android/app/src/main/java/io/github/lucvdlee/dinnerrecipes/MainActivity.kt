package io.github.lucvdlee.dinnerrecipes

import android.Manifest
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

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels {
        viewModelFactory {
            initializer { (application as DinnerApp).run { AppModel(prefs, timers, groceries, site) } }
        }
    }

    // Asked the first time a cooking timer starts, so "time's up" can ring with the app closed.
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var askedNotify = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            model.timers.state.collect { m ->
                if (m.isNotEmpty() && !askedNotify && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askedNotify = true
                    notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        setContent {
            KitchenTheme {
                DinnerScreen(model, keepScreenOn = { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                })
            }
        }
    }
}

private const val WAKE_IDLE_MS = 10 * 60 * 1000L

@Composable
fun DinnerScreen(model: AppModel, keepScreenOn: (Boolean) -> Unit) {
    val k = LocalKitchen.current
    val timers by model.timers.state.collectAsStateWithLifecycle()
    val groceries by model.groceries.state.collectAsStateWithLifecycle()

    // New recipes and prices each time the app comes to the front, like reopening the website.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.refresh() }

    // Screen stays on while a timer runs, or while the cooking steps are open and were touched
    // in the last 10 minutes. Otherwise the phone may sleep.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(15_000) } }
    val timerRunning = timers.values.any { !it.finished }
    val cooking = model.tab == "meals" && model.view == "cook" && now - model.lastCookTouch < WAKE_IDLE_MS
    LaunchedEffect(timerRunning, cooking, model.lastCookTouch) {
        keepScreenOn(timerRunning || cooking)
        if (!timerRunning && cooking) { delay(WAKE_IDLE_MS); now = System.currentTimeMillis() }
    }

    Scaffold(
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
            }
        },
    ) { pad ->
        if (model.tab == "groceries") GroceryScreen(model, groceries, Modifier.padding(pad))
        else MealsScreen(model, timers, Modifier.padding(pad))
    }
}
