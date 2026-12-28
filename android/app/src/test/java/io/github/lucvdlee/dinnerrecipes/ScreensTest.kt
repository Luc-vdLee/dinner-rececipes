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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Pictures of each screen, rendered on the computer, and what the taps behind them do. Recipes come from the repo. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScreensTest {
    private val phone = DeviceConfig.PIXEL_5.copy(screenWidth = 800, screenHeight = 1760, density = Density.XHIGH, softButtons = false)
    @get:Rule val paparazzi = Paparazzi(deviceConfig = phone, snapshotHandler = FullSizeSaver(File("build/screens")), useDeviceResolution = true)

    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "recipes.json").exists() }

    private inner class RepoSite(c: Context) : SiteData(c) {
        override fun localRecipes() = json.decodeFromString<Recipes>(File(repo, "recipes.json").readText())
        override fun localPrices() = json.decodeFromString<Prices>(File(repo, "prices.json").readText())
        override fun localPictures() = json.decodeFromString<Pictures>(File(repo, "pictures.json").readText())
        override suspend fun fetchRecipes(): Recipes? = null
        override suspend fun fetchPrices(): Prices? = null
        override suspend fun fetchPictures(): Pictures? = null
    }

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun reset() = Dispatchers.resetMain()

    private fun model(setup: AppModel.() -> Unit = {}): AppModel {
        val c = paparazzi.context
        val prefs = Prefs(MemoryKV())
        return AppModel(prefs, Timers(c, MemoryKV()), Groceries(c, prefs), RepoSite(c)).apply(setup)
    }

    private fun snap(name: String, m: AppModel, dark: Boolean = false, scale: Float = 1f, height: Int = 1760, width: Int = 800) {
        paparazzi.unsafeUpdateConfig(phone.copy(screenHeight = height, screenWidth = width))
        paparazzi.snapshot(name) { KitchenTheme(dark, scale) { DinnerScreen(m) {} } }
    }

    private val soup = mapOf("erwtensoep" to mapOf("peas" to "split", "meat" to "rookworst"))
    private val bread = listOf("pita", "buns", "classic-buns").associateWith { mapOf("mixer" to "hand", "potato" to "flour") }

    private fun AppModel.add(id: String, answers: Answers = soup + bread + mapOf("crunchwrap" to mapOf("deglaze" to "beer"))): PlanEntry {
        addMeal(recipes!!.meals.first { it.id == id }.parts, answers)
        closeToast()
        return queue.last()
    }
    private val AppModel.list get() = groceries.state.value.items
    private fun AppModel.item(id: String) = list.first { it.name == recipes!!.itemById.getValue(id).name }
    private fun AppModel.tick(vararg ids: String) = ids.forEach { groceries.setChecked(item(it), true) }

    // ---------- Pictures ----------

    @Test fun empty() = snap("1-meals-empty", model())
    @Test fun meals() = snap("1-meals", model { add("chicken"); add("pasta") })
    @Test fun mealsDark() = snap("1-meals-dark", model { add("gyros"); add("noodles"); add("erwtensoep") }, dark = true)
    @Test fun mealsReady() = snap("1-meals-ready-toast", model {
        add("pasta"); list.forEach { groceries.setChecked(it, true) }
        choose(listOf("smashburger", "classic-buns", "bacon-jam")); answer("mixer")
    })
    @Test fun mealsFromSite() = snap("1-meals-from-site", model {
        groceries.savePlan(PlanEntry("site", 3, "Smashburgers", listOf("smashburger", "buns"), bread, 5))
        groceries.savePlan(PlanEntry("site2", 4, "Chicken", listOf("chicken"), bread, 6))
    })
    @Test fun small() = snap("1-meals-small-phone-large-text", model { add("chicken"); add("smashburgers") }, scale = 1.3f, width = 640)
    @Test fun addMeal() = snap("2-add", model { add("pasta"); openAdd(); toggleCombo("chicken"); toggleCombo("fries") }, height = 3200)
    @Test fun addDark() = snap("2-add-dark", model { openAdd() }, dark = true, height = 3000)
    @Test fun ask() = snap("2-ask", model { choose(listOf("smashburger", "buns")) })
    @Test fun cookStart() = snap("3-cook-start", model { val e = add("chicken"); openCook(e.id) }, height = 2400)
    @Test fun cookStartBuns() = snap("3-cook-start-buns", model { val e = add("buns"); openCook(e.id) }, height = 2600)
    @Test fun cookWaiting() = snap("3-cook-waiting", model {
        val e = add("chicken"); openCook(e.id); setCookAt(e.id, 7)
        timers.start("${e.id}|chicken|3", 660, "Oven", "Bake covered"); timers.start("${e.id}|mashed|1", 252, "Potatoes", "Boil the potatoes")
        timers.ring("${e.id}|mashed|1")
    })
    @Test fun cookTimer() = snap("3-cook-timer", model {
        val e = add("gyros"); openCook(e.id); setCookAt(e.id, 5)
        timers.start("${e.id}|gyros|0", 1711, "Marinade", "Marinate the chicken"); timers.start("${e.id}|pita|3", 3540, "Pita dough", "Let it rise")
    })
    @Test fun cookDark() = snap("3-cook-dark", model {
        val e = add("pasta"); openCook(e.id); setCookAt(e.id, 7); timers.start("${e.id}|pasta|2", 432, "Pasta", "Cook the pasta")
        timers.start("${e.id}|pasta|3", 133, "Garlic", "Soften the shallot and garlic")
    }, dark = true)
    @Test fun cookLast() = snap("3-cook-last", model { val e = add("erwtensoep"); openCook(e.id); setCookAt(e.id, 99) })
    @Test fun groceriesList() = snap("4-groceries", model {
        add("chicken"); add("pasta"); addGrocery("Paper towels"); addGrocery("2 cartons oat milk"); tick("potatoes", "chicken")
        selectTab("groceries"); addGrocery("1 lb bacon")
    }, height = 2900)
    @Test fun groceriesDark() = snap("4-groceries-dark", model { add("gyros"); add("chicken"); tick("feta"); selectTab("groceries") }, dark = true, height = 3000)
    @Test fun groceriesOpen() = snap("4-groceries-open", model { add("pasta"); addGrocery("Paper towels"); selectTab("groceries"); showBasics = true; pickStore = true }, height = 3000)
    @Test fun groceriesEdit() = snap("4-groceries-edit", model { add("pasta"); addGrocery("Paper towels"); tick("garlic"); selectTab("groceries"); editing = true }, height = 2500)
    @Test fun cookDetail() = snap("3-cook-detail", model { val e = add("gyros"); openCook(e.id); setCookAt(e.id, 4); detailOf = "${e.id}|gyros|0" }, height = 2800)
    @Test fun groceriesEmpty() = snap("4-groceries-empty", model { selectTab("groceries") })
    @Test fun settings() = snap("5-settings", model { openSettings() }, height = 3400)
    @Test fun settingsDark() = snap("5-settings-dark", model { openSettings(); changeTheme("dark") }, dark = true, scale = 1.15f, height = 3800)
    @Test fun storeMode() = snap("6-store-mode", model {
        add("pasta"); addGrocery("Bananas"); addGrocery("Paper towels"); tick("garlic"); enterStoreMode("publix-town-park")
    }, height = 2200)
    @Test fun storePrompt() = snap("6-store-prompt", model { addGrocery("Bananas"); storeMode.onLocation(28.567814, -81.196284) })

    // ---------- What the taps do ----------

    @Test fun addingAMealFillsTheList() {
        val m = model { addGrocery("1 gallon milk") }
        val e = m.add("chicken")
        assertEquals(setOf("Boneless, skinless chicken breasts", "Bacon, regular cut", "Yukon Gold potatoes", "Butter", "Milk"), m.list.map { it.name }.toSet())
        assertEquals(5, m.toBuy(e, m.list))
        val milk = m.recipes!!.listRow(m.item("milk"), m.queue)
        assertEquals("½ cup", milk.amount); assertEquals("Bacon chicken and mash, plus 1 gallon", milk.about)
        // The basics are only a reminder until someone taps Buy.
        val oil = m.basics(m.list).first { it.item.id == "olive-oil" }
        m.buyBasic(oil)
        assertEquals(6, m.toBuy(e, m.list)); assertTrue(m.basics(m.list).none { it.item.id == "olive-oil" })
        // Taking the meal off takes its things along, but not the milk someone wrote down.
        m.removeMeal(e)
        assertEquals(listOf("Milk" to "1 gallon"), m.list.map { it.name to it.note })
        m.toast!!.run()
        assertEquals(6, m.list.size); assertEquals(1, m.queue.size); assertEquals(6, m.toBuy(m.queue[0], m.list))
    }

    @Test fun mealsShareGroceries() {
        val m = model(); val a = m.add("pasta"); val b = m.add("noodles")
        assertEquals("7 cloves", m.recipes!!.listRow(m.item("garlic"), m.queue).amount)
        m.removeMeal(a)
        assertEquals("4 cloves", m.recipes!!.listRow(m.item("garlic"), m.queue).amount)
        m.toast!!.run()
        assertEquals("7 cloves", m.recipes!!.listRow(m.item("garlic"), m.queue).amount)
        assertEquals(listOf(a.id, b.id), m.queue.map { it.id })
    }

    @Test fun undoAdding() {
        val m = model { addMeal(listOf("sausage", "pasta"), emptyMap()) }
        assertEquals("Added sausage pasta, with 5 groceries.", m.toast!!.text)
        m.toast!!.run()
        assertTrue(m.list.isEmpty() && m.queue.isEmpty())
    }

    @Test fun finishing() {
        val m = model(); val a = m.add("pasta"); m.add("noodles")
        m.list.filter { a.id in it.plan }.forEach { m.groceries.setChecked(it, true) }
        assertEquals(0, m.toBuy(a, m.list))
        m.finishMeal(a)
        // What was bought for the pasta is gone; the garlic the noodles share stays.
        assertEquals(1, m.queue.size); assertTrue(m.list.none { it.name.startsWith("Pasta") }); assertTrue(m.item("garlic").checked)
        val n = m.queue[0]; m.finishMeal(n)
        assertTrue(m.toast!!.text, m.toast!!.text.startsWith("Enjoy! 5 things for it are still"))
        assertEquals(5, m.list.size); m.toast!!.run(); assertTrue(m.list.isEmpty())
    }

    @Test fun questionsAreAskedOnce() {
        val m = model { choose(listOf("pita", "buns", "chicken")) }
        assertEquals(listOf("mixer", "potato"), (m.page as Page.Ask).questions.map { it.id })
        m.answer("hand"); m.back(); m.answer("hand"); m.answer("flakes")
        assertEquals(mapOf("pita" to mapOf("mixer" to "hand"), "buns" to mapOf("mixer" to "hand", "potato" to "flakes")), m.queue[0].answers)
        assertEquals("Bacon-wrapped chicken + Pita bread + Potato burger buns", m.queue[0].name)
    }

    @Test fun addingByHandAsksAboutDoubles() {
        val m = model { add("pasta"); addGrocery("2 heads garlic") }
        // "Pasta" is the same thing as "Pasta, 1 lb box".
        model { add("pasta"); addGrocery("pasta"); assertEquals("Pasta is already on your list (Pasta: about 14 oz).", groceryDup!!.text) }
        assertTrue(m.groceryDup!!.canMerge); m.groceryDup!!.merge()
        assertEquals("Sausage pasta, plus 2 heads", m.recipes!!.listRow(m.item("garlic"), m.queue).about)
        m.removeMeal(m.queue[0])
        assertEquals(listOf("Garlic" to "2 heads"), m.list.map { it.name to it.note })
    }

    @Test fun timerPauses() {
        val m = model(); m.timers.start("a|pasta|2", 600, "Pasta", "Cook the pasta"); m.timers.pause("a|pasta|2")
        val t = m.timers.state.value.getValue("a|pasta|2")
        assertTrue(!t.running && t.secondsLeft(System.currentTimeMillis() + 100_000) == 600L)
        m.timers.resume("a|pasta|2"); assertTrue(m.timers.state.value.getValue("a|pasta|2").running)
    }
}
