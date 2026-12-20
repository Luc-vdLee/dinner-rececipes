package io.github.lucvdlee.dinnerrecipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/** What the duplicate prompt asks: merge amounts, add anyway or skip (like the website's askDup). */
data class DupPrompt(val text: String, val canMerge: Boolean, val merge: () -> Unit, val addAnyway: () -> Unit, val skip: () -> Unit)

class AppModel(
    private val prefs: Prefs,
    val timers: Timers,
    val groceries: Groceries,
    private val site: SiteData,
    val storeMode: StoreMode = StoreMode(prefs),
) : ViewModel() {

    var recipes by mutableStateOf(site.localRecipes())
        private set
    var prices by mutableStateOf(site.localPrices())
        private set
    var refreshing by mutableStateOf(false)
        private set

    var tab by mutableStateOf(prefs.tab)
        private set
    var view by mutableStateOf(prefs.view)
        private set
    var storeId by mutableStateOf(prefs.store)
        private set
    /** The week plan (shared when signed in). */
    var plan by mutableStateOf(listOf<PlanEntry>())
        private set
    /** The day the Meals tab shows: today unless another day is picked. */
    var day by mutableStateOf(todayIndex())
        private set

    /** The picked day's planned meals, oldest first. */
    val dayEntries: List<PlanEntry> get() = plan.filter { it.day == day }.sortedBy { it.createdAt }
    /** Components of the day's meals, combined into one shopping list and game plan. */
    val parts: List<String>
        get() {
            val r = recipes ?: return emptyList()
            val picked = dayEntries.flatMap { it.parts }.toSet()
            return r.components.map { it.id }.filter { it in picked }
        }
    /** Recipe answers given when the meals were planned. */
    val answers: Answers
        get() = dayEntries.fold(mapOf()) { acc, e -> acc + e.answers.filterKeys { it !in acc } }
    var shopChecks by mutableStateOf(prefs.checks("shop-checks-v2"))
        private set
    var cookChecks by mutableStateOf(prefs.checks("cook-checks-v2"))
        private set
    // Settings tab
    var theme by mutableStateOf(prefs.theme)
        private set
    var textScale by mutableStateOf(prefs.textScale)
        private set
    var storeModeOn by mutableStateOf(prefs.storeModeOn)
        private set
    var storeModeWhen by mutableStateOf(prefs.storeModeWhen)
        private set
    var enterMeters by mutableStateOf(prefs.enterMeters)
        private set
    var exitMeters by mutableStateOf(prefs.exitMeters)
        private set
    /** A short note under the store mode settings, e.g. why a permission is needed. */
    var settingsNote by mutableStateOf("")
    /** First launch: explain store mode before Android asks for location. */
    var showLocationIntro by mutableStateOf(false)
    fun locationIntroDone(allowed: Boolean) {
        showLocationIntro = false; prefs.askedLocation = true
        if (!allowed) changeStoreModeOn(false)
    }

    var mealStatus by mutableStateOf("")
    var mealDup by mutableStateOf<DupPrompt?>(null)
    var groceryDup by mutableStateOf<DupPrompt?>(null)

    /** Last time the cooking steps were touched, for keeping the screen on. */
    var lastCookTouch by mutableLongStateOf(0L)

    var plannerStatus by mutableStateOf("")
    var plannerDup by mutableStateOf<DupPrompt?>(null)

    init {
        val r = recipes
        if (r != null && r.stores.none { it.id == storeId }) storeId = r.stores.first().id
        viewModelScope.launch { groceries.state.collect { if (it.plan != plan) plan = it.plan } }
        refresh()
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            site.fetchRecipes()?.let { recipes = it }
            site.fetchPrices()?.let { prices = it }
            refreshing = false
        }
    }

    fun selectDay(d: Int) { day = d.coerceIn(0, 6) }
    fun goToToday() { day = todayIndex() }

    fun selectTab(t: String) { tab = t; prefs.tab = t; if (t == "meals" && view == "cook") touchCook() }
    fun selectView(v: String) { view = v; prefs.view = v; if (v == "cook") touchCook() }
    fun selectStore(id: String) { storeId = id; prefs.store = id }
    fun touchCook() { lastCookTouch = System.currentTimeMillis() }

    fun changeTheme(v: String) { theme = v; prefs.theme = v }
    fun changeTextScale(v: Float) { textScale = v; prefs.textScale = v }
    fun changeStoreModeOn(v: Boolean) { storeModeOn = v; prefs.storeModeOn = v; if (!v) storeMode.end(); storeMode.onChanged() }
    fun changeStoreModeWhen(v: String) { storeModeWhen = v; prefs.storeModeWhen = v; storeMode.onChanged() }
    fun setDistances(enter: Int, exit: Int) {
        enterMeters = enter; exitMeters = exit.coerceAtLeast(enter + 50)
        prefs.enterMeters = enterMeters; prefs.exitMeters = exitMeters; storeMode.onChanged()
    }

    /** Store mode on: the list switches to that store's layout. */
    fun enterStoreMode(id: String) {
        val s = storeMode.store(id) ?: return
        storeMode.enter(id)
        if (recipes?.stores?.any { it.id == s.chain } == true) selectStore(s.chain)
    }

    fun setShopCheck(key: String, on: Boolean) { shopChecks = shopChecks + (key to on); prefs.setChecks("shop-checks-v2", shopChecks) }
    fun setCookCheck(key: String, on: Boolean) { cookChecks = cookChecks + (key to on); prefs.setChecks("cook-checks-v2", cookChecks); touchCook() }
    fun resetShop(keys: List<String>) { shopChecks = shopChecks - keys.toSet(); prefs.setChecks("shop-checks-v2", shopChecks) }
    fun resetCook(keys: List<String>) { cookChecks = cookChecks - keys.toSet(); prefs.setChecks("cook-checks-v2", cookChecks); timers.stopAll() }

    private fun count(n: Int) = "$n " + if (n == 1) "item" else "items"

    // ---------- Meal planner ----------

    fun planMeal(day: Int, name: String, parts: List<String>, answers: Answers) {
        groceries.addPlan(day, name, parts, answers.filterKeys { it in parts })
        plannerStatus = ""
    }

    fun removePlanned(e: PlanEntry) { groceries.removePlan(listOf(e.id), withGroceries = true); plannerStatus = "" }

    /** "Start new week": clears the plan. Grocery items stay. */
    fun startNewWeek() { groceries.removePlan(plan.map { it.id }, withGroceries = false); plannerStatus = ""; plannerDup = null }

    /**
     * Puts planned meals' non-optional ingredients on the grocery list, merged across the meals, each item
     * remembering which meals it's for (so removing a meal can take them off). Asks about items already listed.
     */
    fun addPlannedToGroceries(entries: List<PlanEntry>) {
        val r = recipes ?: return
        val todo = entries.filter { !it.onList }
        if (todo.isEmpty()) return
        data class Line(val name: String, val section: String, var note: String, val plan: MutableMap<String, String>)
        val lines = LinkedHashMap<String, Line>()
        var skippedOpt = false
        todo.forEach { e ->
            mergeShop(r, e.parts, e.answers).forEach { l ->
                if (l.allOptional) { skippedOpt = true; return@forEach }
                val section = if (r.sectionById.containsKey(l.item.section)) l.item.section else "other"
                val note = groceryNote(l)
                val line = lines.getOrPut(l.item.id) { Line(l.item.name, section, "", mutableMapOf()) }
                line.note = mergeNote(line.note, note)
                line.plan[e.id] = note
            }
        }
        val optText = if (skippedOpt) " Optional items were left off." else ""
        val base = System.currentTimeMillis()
        val fresh = mutableListOf<Line>(); val dups = mutableListOf<Pair<Line, Grocery>>()
        lines.values.forEach { l -> groceries.findListed(l.name)?.let { dups += l to it } ?: fresh.add(l) }
        fresh.forEachIndexed { i, l -> groceries.add(l.name, l.note, l.section, base + i, l.plan) }
        groceries.setOnList(todo.map { it.id })
        val what = if (todo.size == 1) todo[0].name else "${todo.size} meals"
        plannerDup = null
        plannerStatus = if (fresh.isNotEmpty()) "Added ${count(fresh.size)} for $what to your grocery list.$optText" else if (dups.isEmpty()) "Nothing to add for $what." else ""
        if (dups.isEmpty()) return
        val names = dups.joinToString(", ") { it.second.name }
        val already = if (fresh.isNotEmpty()) "Added ${count(fresh.size)}. " else ""
        plannerDup = DupPrompt(
            text = (if (dups.size == 1) "Already on your grocery list: " else "${count(dups.size)} are already on your grocery list: ") + "$names.",
            canMerge = true,
            merge = {
                dups.forEach { (l, g) -> groceries.mergeInto(g, mergeNote(g.note, l.note), l.plan) }
                plannerStatus = "${already}Merged the amounts for ${count(dups.size)}.$optText"; plannerDup = null
            },
            addAnyway = {
                dups.forEachIndexed { i, (l, _) -> groceries.add(l.name, l.note, l.section, base + fresh.size + i, l.plan) }
                plannerStatus = "${already}Added ${count(dups.size)} again.$optText"; plannerDup = null
            },
            skip = { plannerStatus = "${already}Skipped ${count(dups.size)} already on your list.$optText"; plannerDup = null },
        )
    }

    /** Adding by hand; asks first if it's already on the list unchecked. */
    fun addGrocery(name: String, note: String, section: String) {
        val listed = groceries.findListed(name)
        if (listed == null) { groceryDup = null; groceries.add(name, note, section); return }
        groceryDup = DupPrompt(
            text = "“${listed.name}” is already on your list" + (if (listed.note.isNotEmpty()) " (${listed.note})" else "") + ".",
            canMerge = note.isNotEmpty(),
            merge = { groceries.setNote(listed, mergeNote(listed.note, note)); groceryDup = null },
            addAnyway = { groceries.add(name, note, section); groceryDup = null },
            skip = { groceryDup = null },
        )
    }
}
