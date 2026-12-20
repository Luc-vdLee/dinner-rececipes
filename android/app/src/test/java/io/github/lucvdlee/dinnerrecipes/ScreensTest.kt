package io.github.lucvdlee.dinnerrecipes

import android.content.Context
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import screens.FullSizeSaver
import com.android.resources.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Pictures of each screen, rendered on the computer. Recipes come from the repo's recipes.json. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScreensTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 800, screenHeight = 4400, density = Density.XHIGH, softButtons = false),
        snapshotHandler = FullSizeSaver(File("build/screens")),
        useDeviceResolution = true,
    )

    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "recipes.json").exists() }

    private inner class RepoSite(c: Context) : SiteData(c) {
        override fun localRecipes() = json.decodeFromString<Recipes>(File(repo, "recipes.json").readText())
        override fun localPrices() = json.decodeFromString<Prices>(File(repo, "prices.json").readText())
        override suspend fun fetchRecipes(): Recipes? = null
        override suspend fun fetchPrices(): Prices? = null
    }

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun reset() = Dispatchers.resetMain()

    private fun model(setup: AppModel.() -> Unit = {}): AppModel {
        val c = paparazzi.context
        val prefs = Prefs(MemoryKV())
        return AppModel(prefs, Timers(c, MemoryKV()), Groceries(c, prefs), RepoSite(c)).apply(setup)
    }

    private fun snap(name: String, m: AppModel) = paparazzi.snapshot(name) { KitchenTheme { DinnerScreen(m) {} } }

    @Test fun mealsShop() = snap("meals-shop", model())
    @Test fun mealsCook() = snap("meals-cook", model { selectView("cook") })
    @Test fun gyrosCook() = snap("gyros-cook", model { pickMeal(recipes!!.meals.first { it.id == "gyros" }); selectView("cook") })
    @Test fun soupQuestion() = snap("soup-question", model { pickMeal(recipes!!.meals.first { it.id == "erwtensoep" }); selectView("cook") })
    @Test fun soupAnswered() = snap("soup-answered", model {
        pickMeal(recipes!!.meals.first { it.id == "erwtensoep" }); answer("erwtensoep", "peas", "split"); answer("erwtensoep", "meat", "rookworst"); selectView("cook")
    })
    @Test fun settings() = snap("settings", model { selectTab("settings") })
    @Test fun settingsDark() = paparazzi.snapshot("settings-dark") {
        val m = model { selectTab("settings"); changeTheme("dark"); changeTextScale(1.15f) }
        KitchenTheme(dark = true, textScale = m.textScale) { DinnerScreen(m) {} }
    }
    @Test fun storeMode() = snap("store-mode", model {
        addGrocery("Bananas", "1 bunch", "produce"); addGrocery("Paper towels", "", "household")
        pickMeal(recipes!!.meals.first { it.id == "pasta" }); addMealToGroceries()
        groceries.state.value.items.first { it.name == "Bananas" }.let { groceries.setChecked(it, true) }
        enterStoreMode("publix-town-park")
    })
    @Test fun storePrompt() = snap("store-prompt", model {
        addGrocery("Bananas", "1 bunch", "produce")
        storeMode.onLocation(28.567814, -81.196284)
    })
    @Test fun groceries() = snap("groceries", model {
        selectTab("groceries")
        addGrocery("Bananas", "1 bunch", "produce"); addGrocery("Paper towels", "", "household")
        pickMeal(recipes!!.meals.first { it.id == "pasta" }); addMealToGroceries(); addMealToGroceries()
    })
}
