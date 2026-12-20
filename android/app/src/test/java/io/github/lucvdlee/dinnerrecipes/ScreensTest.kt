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

    private fun AppModel.plan(id: String, day: Int = todayIndex(), answers: Answers = emptyMap()) =
        recipes!!.meals.first { it.id == id }.let { planMeal(day, it.name, it.parts, answers) }

    private val soup = mapOf("erwtensoep" to mapOf("peas" to "split", "meat" to "rookworst"))

    @Test fun mealsShop() = snap("meals-shop", model { plan("pasta") })
    @Test fun mealsCook() = snap("meals-cook", model { plan("pasta"); selectView("cook") })
    @Test fun mealsEmpty() = snap("meals-empty", model())
    @Test fun gyrosCook() = snap("gyros-cook", model { plan("gyros"); selectView("cook") })
    @Test fun soupAnswered() = snap("soup-answered", model { plan("erwtensoep", answers = soup); selectView("cook") })
    @Test fun planner() = snap("planner", model {
        selectTab("planner")
        plan("pasta", 0); plan("buns", 1); plan("smashburgers", 2); plan("erwtensoep", 3, soup); plan("gyros", 4); plan("chicken", 5)
        addPlannedToGroceries(this.plan.filter { it.day == 0 })
    })
    @Test fun plannerAfterRemove() = snap("planner-removed-groceries", model {
        plan("pasta", 0); plan("chicken", 1)
        addPlannedToGroceries(this.plan)
        removePlanned(this.plan.first { it.day == 0 })
        selectTab("groceries")
    })
    @Test fun settings() = snap("settings", model { selectTab("settings") })
    @Test fun settingsDark() = paparazzi.snapshot("settings-dark") {
        val m = model { selectTab("settings"); changeTheme("dark"); changeTextScale(1.15f) }
        KitchenTheme(dark = true, textScale = m.textScale) { DinnerScreen(m) {} }
    }
    @Test fun storeMode() = snap("store-mode", model {
        addGrocery("Bananas", "1 bunch", "produce"); addGrocery("Paper towels", "", "household")
        plan("pasta", 0); addPlannedToGroceries(this.plan)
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
        plan("pasta", 0); plan("sausage-pasta-again".let { "pasta" }, 2)
        addPlannedToGroceries(this.plan.filter { it.day == 0 }); addPlannedToGroceries(this.plan.filter { it.day == 2 })
    })
}
