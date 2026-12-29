package io.github.lucvdlee.dinnerrecipes

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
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
        paparazzi.snapshot(name) { CompositionLocalProvider(LocalInspectionMode provides true) { KitchenTheme(dark, scale) { DinnerScreen(m) {} } } }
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

    private fun AppModel.idea(id: String) = dinners.first { it.key == "idea-$id" }
    private fun AppModel.now() = dinners.first { it.key == focus }

    // ---------- Pictures ----------

    @Test fun empty() = snap("1-list-empty", model())
    @Test fun list() = snap("1-list", model { add("chicken"); add("pasta"); closeDinner() })
    @Test fun listDark() = snap("1-list-dark", model { add("gyros"); add("noodles"); setCookAt(queue[1].id, 3); closeDinner() }, dark = true)
    @Test fun listWhole() = snap("1-list-whole", model { add("chicken"); closeDinner() }, height = 2700)
    @Test fun listSmall() = snap("1-list-small-phone", model { add("chicken"); closeDinner() }, width = 640, height = 1280)
    @Test fun listLargeText() = snap("1-list-small-phone-large-text", model { add("chicken"); closeDinner() }, scale = 1.3f, width = 640, height = 1280)
    @Test fun listMains() = snap("1-list-mains", model { add("pasta"); closeDinner(); only = Slot.Main })
    @Test fun listSides() = snap("1-list-sides", model { only = Slot.Side })
    @Test fun search() = snap("1-search", model { add("gyros"); closeDinner(); query = "chicken" })
    @Test fun searchIngredient() = snap("1-search-ingredient-dark", model { query = "garlic" }, dark = true)
    @Test fun searchNothing() = snap("1-search-nothing", model { query = "salmon" })
    @Test fun searchNothingHere() = snap("1-search-nothing-in-sides", model { query = "beef"; only = Slot.Side })
    @Test fun dinnersPlanned() = snap("1-dinners", model { add("chicken"); add("pasta"); openDinner(queue[0].id) })
    @Test fun dinnersDark() = snap("1-dinners-dark", model { add("gyros"); add("noodles"); openDinner(queue[0].id) }, dark = true)
    @Test fun dishAlone() = snap("1-dinners-side-alone", model { openDinner("dish-fries") })
    @Test fun ideaGyros() = snap("1-dinners-idea", model { add("chicken"); add("pasta"); openDinner("idea-gyros") })
    @Test fun ideaLast() = snap("1-dinners-idea-last", model { openDinner("idea-buns") })
    @Test fun ideaBigParts() = snap("1-dinners-idea-swapped", model { openDinner("idea-crunchwrap"); openParts("idea-crunchwrap", Slot.Side, null); pickPart("pasta"); openParts("idea-crunchwrap", Slot.Bread, null); pickPart("classic-buns") })
    @Test fun dinnerQuestion() = snap("1-dinners-question", model { val e = add("noodles"); openParts(e.id, Slot.Main, 0); pickPart("crunchwrap") })
    @Test fun dinnerToast() = snap("1-dinners-added", model { choose(idea("pasta")) })
    @Test fun dinnerCooking() = snap("1-dinners-cooking", model {
        val e = add("chicken"); setCookAt(e.id, 6); timers.start("${e.id}|chicken|3", 660, "Oven", "Bake covered"); timers.start("${e.id}|mashed|1", 252, "Potatoes", "Boil"); timers.ring("${e.id}|mashed|1")
    })
    @Test fun dinnerFromSite() = snap("1-dinners-from-site", model { groceries.savePlan(PlanEntry("site", 3, "Smashburgers", listOf("smashburger", "buns"), bread, 5)) })
    @Test fun small() = snap("1-dinners-small-phone-large-text", model { add("gyros"); add("smashburgers"); openDinner(queue[0].id) }, scale = 1.3f, width = 640, height = 1280)
    @Test fun smallIdea() = snap("1-dinners-small-phone", model { add("chicken"); openDinner("idea-crunchwrap") }, width = 640, height = 1280)
    @Test fun partSheet() = snap("2-pick-a-side", model { val e = add("chicken"); openParts(e.id, Slot.Side, 1) })
    @Test fun partSheetMain() = snap("2-pick-a-main-dark", model { val e = add("chicken"); openParts(e.id, Slot.Main, 0) }, dark = true)
    @Test fun ask() = snap("2-ask", model { choose(idea("smashburgers")) })
    @Test fun askLong() = snap("2-ask-crunchwrap-large-text", model { choose(idea("crunchwrap")) }, scale = 1.3f, width = 640, height = 1280)
    @Test fun cookStart() = snap("3-cook-start", model { val e = add("chicken"); openCook(e.id) })
    @Test fun cookStartBuns() = snap("3-cook-start-smashburgers", model { val e = add("smashburgers"); openCook(e.id) })
    @Test fun cookStep() = snap("3-cook-step", model {
        val e = add("chicken"); openCook(e.id); setCookAt(e.id, 5); timers.start("${e.id}|chicken|3", 660, "Oven", "Bake covered")
    })
    @Test fun cookWaiting() = snap("3-cook-waiting", model {
        val e = add("chicken"); openCook(e.id); setCookAt(e.id, 7)
        timers.start("${e.id}|chicken|3", 660, "Oven", "Bake covered"); timers.start("${e.id}|mashed|1", 252, "Potatoes", "Boil the potatoes")
        timers.ring("${e.id}|mashed|1")
    })
    @Test fun cookTimer() = snap("3-cook-timer", model {
        val e = add("gyros"); openCook(e.id); setCookAt(e.id, 5)
        val s = recipes!!.cookSteps(e); s.indices.first { it > 0 && s[it].timer != null }.let { i -> setCookAt(e.id, i); timers.start("${e.id}|${s[i].id}", 1711, "Marinade", "Marinate the chicken") }
        timers.start("${e.id}|pita|3", 3540, "Pita dough", "Let it rise")
    })
    @Test fun cookDone() = snap("3-cook-timer-done", model {
        val e = add("pasta"); openCook(e.id); val s = recipes!!.cookSteps(e); val i = s.indices.last { s[it].timer != null }
        setCookAt(e.id, i); timers.start("${e.id}|${s[i].id}", 60, "Pasta", "x"); timers.ring("${e.id}|${s[i].id}")
    })
    @Test fun cookDark() = snap("3-cook-dark", model {
        val e = add("pasta"); openCook(e.id); setCookAt(e.id, 6); timers.start("${e.id}|pasta|3", 133, "Garlic", "Soften the shallot and garlic")
    }, dark = true)
    @Test fun cookLongest() = snap("3-cook-small-phone-large-text", model {
        val e = add("smashburgers"); openCook(e.id); val s = recipes!!.cookSteps(e); setCookAt(e.id, s.indices.maxBy { i -> s[i].brief.sumOf { it.length } + s[i].need.sumOf { it.name.length + 10 } })
    }, scale = 1.3f, width = 640, height = 1280)
    @Test fun cookLast() = snap("3-cook-last", model { val e = add("erwtensoep"); openCook(e.id); setCookAt(e.id, 99) })
    @Test fun cookDetail() = snap("3-cook-detail", model { val e = add("gyros"); openCook(e.id); setCookAt(e.id, 4); detailOf = "${e.id}|gyros|0" })
    @Test fun groceriesList() = snap("4-groceries", model {
        add("chicken"); add("pasta"); tick("potatoes", "chicken"); selectTab("groceries")
    })
    @Test fun groceriesLong() = snap("4-groceries-all", model {
        add("chicken"); add("pasta"); addGrocery("Paper towels"); addGrocery("2 cartons oat milk"); tick("potatoes", "chicken", "bacon"); selectTab("groceries")
    }, height = 3200)
    @Test fun groceriesMany() = snap("4-groceries-many-aisles", model {
        add("chicken"); add("gyros"); add("crunchwrap"); addGrocery("Paper towels"); addGrocery("Shampoo"); addGrocery("Frozen peas"); addGrocery("Birthday candles"); selectTab("groceries")
    })
    @Test fun groceriesDark() = snap("4-groceries-dark", model { add("gyros"); add("chicken"); tick("feta"); selectTab("groceries") }, dark = true)
    @Test fun groceriesAdd() = snap("4-groceries-add", model { add("pasta"); addGrocery("2 heads garlic"); selectTab("groceries"); adding = true; addGrocery("1 lb parmesan") })
    @Test fun groceriesStores() = snap("4-groceries-stores", model { add("pasta"); selectTab("groceries"); pickStore = true })
    @Test fun groceriesOpen() = snap("4-groceries-basics", model { add("pasta"); selectTab("groceries"); showBasics = true }, height = 2600)
    @Test fun groceriesEdit() = snap("4-groceries-edit", model { add("pasta"); addGrocery("Paper towels"); tick("garlic"); selectTab("groceries"); editing = true })
    @Test fun groceriesDone() = snap("4-groceries-done", model { add("pasta"); list.forEach { groceries.setChecked(it, true) }; selectTab("groceries") })
    @Test fun groceriesEmpty() = snap("4-groceries-empty", model { selectTab("groceries") })
    @Test fun settings() = snap("5-settings", model { openSettings() }, height = 3400)
    @Test fun settingsDark() = snap("5-settings-dark", model { openSettings(); changeTheme("dark") }, dark = true, scale = 1.15f, height = 3800)
    @Test fun storeMode() = snap("6-store-mode", model {
        add("pasta"); addGrocery("Bananas"); addGrocery("Paper towels"); tick("garlic"); enterStoreMode("publix-town-park")
    })
    @Test fun storePrompt() = snap("6-store-prompt", model { addGrocery("Bananas"); storeMode.onLocation(28.567814, -81.196284) })

    // ---------- What the taps do ----------

    @Test fun addingAMealFillsTheList() {
        val m = model { addGrocery("1 gallon milk") }
        val e = m.add("chicken")
        assertEquals(setOf("Boneless, skinless chicken breasts", "Bacon, regular cut", "Yukon Gold potatoes", "Butter", "Milk"), m.list.map { it.name }.toSet())
        assertEquals(5, m.toBuy(e, m.list))
        val milk = m.recipes!!.listRow(m.item("milk"), m.queue)
        assertEquals("½ cup", milk.amount); assertEquals("Bacon chicken and mash, plus 1 gallon", milk.about); assertEquals("plus 1 gallon", milk.extra)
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
        assertEquals("Added. 5 things to buy.", m.toast!!.text)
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
        val m = model()
        // Pita asks for the mixer; swapping it for the buns only asks what's new.
        m.openParts("idea-chicken", Slot.Bread, null); m.pickPart("buns"); m.choose(m.idea("chicken"))
        assertEquals(listOf("mixer", "potato"), (m.page as Page.Ask).questions.map { it.id })
        m.answer("hand"); m.back(); m.answer("hand"); m.answer("flakes")
        val e = m.queue.single()
        assertEquals(mapOf("buns" to mapOf("mixer" to "hand", "potato" to "flakes")), e.answers)
        assertEquals("Bacon-wrapped chicken + Mashed potatoes + Potato burger buns", e.name)
        // It stays on screen as a planned dinner, and the idea is itself again.
        assertEquals(e.id, m.focus); assertEquals(listOf("chicken", "mashed"), m.idea("chicken").parts)
        // Another bread has its own question; swiping back doesn't ask again.
        m.turn(e.id, 2, 1); assertEquals("classic-buns", m.queue[0].parts[2]); assertTrue(m.open(m.now()))
        m.turn(e.id, 2, -1); assertEquals("buns", m.queue[0].parts[2]); assertTrue(!m.open(m.now()))
        m.turn(e.id, 2, 1); m.choose(m.now()); m.answer("stand"); assertTrue(!m.open(m.now())); assertTrue(m.toast!!.text, m.toast!!.text.startsWith("Saved. "))
        assertEquals("stand", m.queue[0].answers.getValue("classic-buns")["mixer"])
    }

    @Test fun swipingKeepsTheListRight() {
        val m = model { addGrocery("1 gallon milk") }
        val e = m.add("chicken"); m.add("pasta")
        val start = m.list.map { Triple(it.name, it.note, it.plan) }.toSet()
        m.tick("bacon")
        // The next main: chicken goes, bacon is in the cart and stays, potatoes and butter stay for the mash.
        m.turn(e.id, 0, 1)
        assertEquals(listOf("sausage", "mashed"), m.queue[0].parts); assertEquals("Crispy Italian sausage + Mashed potatoes", m.queue[0].name)
        assertTrue(m.list.none { it.name.startsWith("Boneless") }); assertTrue(m.item("bacon").checked)
        assertEquals(2, m.item("sausage").plan.size) // shared with the pasta
        assertEquals("½ cup", m.recipes!!.listRow(m.item("milk"), m.queue).amount)
        // Another side: the milk someone wrote down stays, without the mash's half cup.
        m.openParts(e.id, Slot.Side, 1); m.pickPart("fries")
        assertEquals("1 gallon", m.item("milk").note)
        m.openParts(e.id, Slot.Side, 1); m.pickPart(null); assertEquals(listOf("sausage"), m.queue[0].parts)
        // And all the way back.
        m.openParts(e.id, Slot.Side, null); m.pickPart("mashed"); m.turn(e.id, 0, -1)
        m.groceries.setChecked(m.item("bacon"), false)
        assertEquals(start, m.list.map { Triple(it.name, it.note, it.plan) }.toSet())
        assertEquals(e.parts, m.queue[0].parts); assertEquals(e.name, m.queue[0].name)
    }

    @Test fun everySwipeRoundTrips() {
        val m = model(); val r = m.recipes!!
        m.dinners.forEach { d -> d.parts.indices.forEach { band ->
            val slot = slotOf(r.componentById.getValue(d.parts[band]), m.pictures); val n = r.inSlot(slot, m.pictures).size
            val seen = (1..n).map { m.turn(d.key, band, 1); m.dinners.first { it.key == d.key }.parts[band] }
            assertEquals("${d.key} $band", n, seen.toSet().size); assertEquals(d.parts, m.dinners.first { it.key == d.key }.parts)
        } }
        // The same for a planned dinner, whose groceries come and go.
        val e = m.add("chicken"); val list = m.list.map { it.name to it.note }.toSet()
        repeat(r.inSlot(Slot.Main, m.pictures).size) { m.turn(e.id, 0, 1); assertTrue(m.list.all { e.id in it.plan }) }
        assertEquals(list, m.list.map { it.name to it.note }.toSet())
    }

    @Test fun changingWhileCookingCanBeUndone() {
        val m = model(); val e = m.add("chicken"); m.setCookAt(e.id, 4)
        m.turn(e.id, 1, 1); assertEquals(null, m.cookAt[e.id]); assertEquals("Undo", m.toast!!.action)
        m.toast!!.run(); assertEquals(4, m.cookAt[e.id]); assertEquals(e.parts, m.queue[0].parts)
    }

    private fun AppModel.found(q: String) = recipes!!.find(dinners, q).map { recipes!!.nameOf(it.d.parts) to it.why }

    @Test fun everyDishIsInTheListOnce() {
        val m = model(); val r = m.recipes!!; val a = m.add("pasta")
        assertEquals(a.id, m.dinners[0].key)
        val all = m.dinners.drop(1)
        assertEquals(all.size, all.map { it.key }.toSet().size)
        // Every saved meal and every part can be found, mains first, then sides, breads and sauces
        r.meals.forEach { meal -> assertEquals(meal.id, 1, all.count { it.parts.toSet() == meal.parts.toSet() }) }
        r.components.forEach { c -> assertEquals(c.id, 1, all.count { it.parts.first() == c.id }) }
        assertEquals(all.map { r.leadSlot(it, m.pictures) }.sorted(), all.map { r.leadSlot(it, m.pictures) })
        Slot.entries.forEach { s -> all.filter { r.leadSlot(it, m.pictures) == s }.map { r.minutesOf(it.parts) }.let { assertEquals(it.sorted(), it) } }
        m.finishMeal(a); assertEquals(null, m.focus)
    }

    @Test fun searching() {
        val m = model()
        // By name, then by what comes with it, then by ingredient; the line under the name says why it is there
        val c = m.found("chicken")
        assertEquals(setOf("Bacon chicken and mash", "Pita gyros"), c.filter { it.second.isEmpty() }.map { it.first }.toSet())
        assertTrue("$c", c.dropWhile { it.second.isEmpty() }.let { l -> l.isNotEmpty() && l.all { it.second.startsWith("Uses ") } })
        assertEquals(listOf("Tzatziki" to "", "Pita gyros" to "With tzatziki"), m.found("tzat"))
        assertEquals("Mashed potatoes", m.found("Potatoes").first { it.second.isEmpty() && it.first.startsWith("Mash") }.first)
        // More words narrow it down, small words, accents and capitals don't matter
        assertEquals("Bacon chicken and mash", m.found("Bacon and CHICKEN")[0].first); assertTrue(m.found("bacon chicken").size < c.size)
        assertEquals("Erwtensoep", m.found("érwten").single().first); assertTrue(m.found("worst").any { it.first == "Erwtensoep" })
        assertTrue(m.found("soup").any { it.first == "Erwtensoep" })
        assertTrue(m.found("salmon").isEmpty()); assertEquals(m.dinners.size, m.found("  ").size)
        // Every dish finds itself
        val r = m.recipes!!; m.dinners.forEach { d -> assertTrue(r.find(m.dinners, r.nameOf(d.parts)).any { it.d.key == d.key && it.why.isEmpty() }) }
    }

    @Test fun openingADishStartsFromTheSavedOne() {
        val m = model { openDinner("idea-chicken") }; m.turn("idea-chicken", 1, 1)
        val mixed = m.now().parts; assertTrue(mixed != listOf("chicken", "mashed"))
        m.closeDinner(); m.openDinner("idea-chicken"); assertEquals(listOf("chicken", "mashed"), m.now().parts)
        // A side by itself, with a main picked for it
        m.openDinner("dish-fries"); m.openParts("dish-fries", Slot.Main, null); m.pickPart("sausage"); assertEquals(listOf("sausage", "fries"), m.now().parts)
        m.query = "fries"; m.choose(m.now()); assertEquals(listOf("sausage", "fries"), m.queue.single().parts); assertEquals("", m.query); assertEquals(m.queue[0].id, m.focus)
        m.toast!!.run(); assertEquals("dish-fries", m.focus); assertEquals(listOf("sausage", "fries"), m.now().parts)
        // Undo from the list leaves you there
        m.choose(m.now()); m.closeDinner(); m.toast!!.run(); assertEquals(null, m.focus); assertTrue(m.queue.isEmpty())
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
