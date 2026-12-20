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
    var parts by mutableStateOf(listOf<String>())
        private set
    var answers by mutableStateOf(prefs.answers)
        private set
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

    init {
        val r = recipes
        if (r != null) {
            parts = prefs.parts?.filter { r.componentById.containsKey(it) } ?: r.meals.first().parts
            if (r.stores.none { it.id == storeId }) storeId = r.stores.first().id
        }
        refresh()
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            site.fetchRecipes()?.let { r ->
                val first = recipes == null
                recipes = r
                parts = if (first) prefs.parts?.filter { r.componentById.containsKey(it) } ?: r.meals.first().parts
                else parts.filter { r.componentById.containsKey(it) }
            }
            site.fetchPrices()?.let { prices = it }
            refreshing = false
        }
    }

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

    fun changeParts(newParts: List<String>) {
        val r = recipes ?: return
        // Keep the catalog order, like the website's chips.
        parts = r.components.map { it.id }.filter { it in newParts }
        prefs.parts = parts
        // Forget answers for components that are no longer picked, so picking one again asks again.
        answers = answers.filterKeys { it in parts }
        prefs.answers = answers
        timers.stopAll()
        mealStatus = ""; mealDup = null
    }

    fun toggleComponent(id: String) = changeParts(if (id in parts) parts - id else parts + id)
    fun pickMeal(m: Meal) = changeParts(m.parts)

    fun answer(cid: String, choiceId: String, value: String) {
        answers = answers + (cid to ((answers[cid] ?: emptyMap()) + (choiceId to value)))
        prefs.answers = answers
        mealStatus = ""
    }

    fun setShopCheck(key: String, on: Boolean) { shopChecks = shopChecks + (key to on); prefs.setChecks("shop-checks-v2", shopChecks) }
    fun setCookCheck(key: String, on: Boolean) { cookChecks = cookChecks + (key to on); prefs.setChecks("cook-checks-v2", cookChecks); touchCook() }
    fun resetShop(keys: List<String>) { shopChecks = shopChecks - keys.toSet(); prefs.setChecks("shop-checks-v2", shopChecks) }
    fun resetCook(keys: List<String>) { cookChecks = cookChecks - keys.toSet(); prefs.setChecks("cook-checks-v2", cookChecks); timers.stopAll() }

    private fun count(n: Int) = "$n " + if (n == 1) "item" else "items"

    /** "Add this meal to my grocery list": non-optional ingredients, asking about ones already listed. */
    fun addMealToGroceries() {
        val r = recipes ?: return
        if (pendingChoices(r, parts, answers).isNotEmpty()) {
            mealStatus = "Answer the question above first, so the list gets the right ingredients."
            return
        }
        val lines = mergeShop(r, parts, answers)
        val skippedOpt = lines.any { it.allOptional }
        val optText = if (skippedOpt) " Optional items were left off." else ""
        val base = System.currentTimeMillis()
        data class New(val name: String, val note: String, val section: String, val at: Long)
        val fresh = mutableListOf<New>(); val dups = mutableListOf<Pair<New, Grocery>>()
        lines.filter { !it.allOptional }.forEachIndexed { i, l ->
            val section = if (r.sectionById.containsKey(l.item.section)) l.item.section else "other"
            val n = New(l.item.name, groceryNote(l), section, base + i)
            val listed = groceries.findListed(l.item.name)
            if (listed != null) dups += n to listed else fresh += n
        }
        mealDup = null
        fresh.forEach { groceries.add(it.name, it.note, it.section, it.at) }
        mealStatus = when {
            fresh.isNotEmpty() -> "Added ${count(fresh.size)} to your grocery list.$optText"
            dups.isEmpty() -> "This meal only has optional items, so nothing was added."
            else -> ""
        }
        if (dups.isEmpty()) return
        val names = dups.joinToString(", ") { it.second.name }
        val already = if (fresh.isNotEmpty()) "Added ${count(fresh.size)}. " else ""
        mealDup = DupPrompt(
            text = (if (dups.size == 1) "Already on your grocery list: " else "${count(dups.size)} are already on your grocery list: ") + "$names.",
            canMerge = true,
            merge = {
                dups.forEach { (n, g) -> groceries.setNote(g, mergeNote(g.note, n.note)) }
                mealStatus = "${already}Merged the amounts for ${count(dups.size)}.$optText"; mealDup = null
            },
            addAnyway = {
                dups.forEach { (n, _) -> groceries.add(n.name, n.note, n.section, n.at) }
                mealStatus = "${already}Added ${count(dups.size)} again.$optText"; mealDup = null
            },
            skip = { mealStatus = "${already}Skipped ${count(dups.size)} already on your list.$optText"; mealDup = null },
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
