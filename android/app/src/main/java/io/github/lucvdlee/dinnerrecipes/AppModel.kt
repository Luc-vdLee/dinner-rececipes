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

/** The short message at the bottom of the screen, with at most one thing to tap. */
data class Toast(val text: String, val action: String? = null, val run: () -> Unit = {})

/** Pages that open on top of the two tabs. */
sealed interface Page {
    data object Add : Page
    /** Recipe questions, one at a time, before a meal is added. */
    data class Ask(val parts: List<String>, val questions: List<Question>, val at: Int, val answers: Answers) : Page
    data class Cook(val id: String) : Page
    data object Settings : Page
}

/** A pantry basic, or an optional ingredient, that the planned meals use and that isn't on the list. */
data class Basic(val item: Item, val optional: Boolean, val meals: List<PlanEntry>)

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
    var pictures by mutableStateOf(site.localPictures())
        private set
    private var refreshing = false

    /** "meals" or "groceries". */
    var tab by mutableStateOf(if (prefs.tab == "groceries") "groceries" else "meals")
        private set
    var page by mutableStateOf<Page?>(null)
        private set
    var toast by mutableStateOf<Toast?>(null)
        private set
    var storeId by mutableStateOf(prefs.store)
        private set

    /** The planned meals (shared when signed in), in the order they were added. */
    var queue by mutableStateOf(listOf<PlanEntry>())
        private set
    /** Parts ticked under "Or combine parts". */
    var combo by mutableStateOf(listOf<String>())
        private set
    /** How far each meal is in its cooking steps, on this phone. */
    var cookAt by mutableStateOf(prefs.cookSteps)
        private set

    // Settings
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

    var groceryDup by mutableStateOf<DupPrompt?>(null)
    // What is folded open.
    var pickStore by mutableStateOf(false)
    var showBasics by mutableStateOf(false)
    var editing by mutableStateOf(false)
    /** The cooking step that shows its full text. */
    var detailOf by mutableStateOf<String?>(null)

    /** Last time the cooking steps were touched, for keeping the screen on. */
    var lastCookTouch by mutableLongStateOf(0L)
        private set

    init {
        val r = recipes
        if (r != null && r.stores.none { it.id == storeId }) storeId = r.stores.first().id
        viewModelScope.launch {
            groceries.state.collect { s ->
                val q = s.plan.sortedWith(compareBy({ it.createdAt }, { it.id }))
                if (q != queue) queue = q
            }
        }
        refresh()
    }

    fun refresh() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            site.fetchRecipes()?.let { recipes = it }
            site.fetchPictures()?.let { pictures = it }
            site.fetchPrices()?.let { prices = it }
            refreshing = false
        }
    }

    // ---------- Getting around ----------

    fun selectTab(t: String) { tab = t; prefs.tab = t; page = null; toast = null; groceryDup = null; editing = false; pickStore = false }
    fun openAdd() { combo = emptyList(); toast = null; page = Page.Add }
    fun openSettings() { toast = null; page = Page.Settings }
    fun openCook(id: String) { toast = null; page = Page.Cook(id); touchCook() }
    /** Tapped a running timer: opens the step it belongs to. */
    fun openTimer(t: TimerState) {
        val (id, part, step) = t.key.split("|").takeIf { it.size == 3 } ?: return
        val e = queue.firstOrNull { it.id == id } ?: return
        val i = recipes?.cookSteps(e, prices)?.indexOfFirst { it.id == "$part|$step" } ?: return
        if (i > 0) { openCook(id); setCookAt(id, i) }
    }
    /** The back arrow and the phone's back button. */
    fun back() {
        val p = page
        page = if (p is Page.Ask) { if (p.at > 0) p.copy(at = p.at - 1) else Page.Add } else null
    }
    fun say(text: String, action: String? = null, run: () -> Unit = {}) { toast = Toast(text, action, run) }
    fun closeToast(t: Toast? = null) { if (t == null || toast === t) toast = null }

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

    // ---------- Meals ----------

    fun toggleCombo(id: String) { combo = if (id in combo) combo - id else combo + id }

    /** Asks the recipe's questions first, if it has any, then adds the meal. */
    fun choose(parts: List<String>) {
        val qs = recipes?.questions(parts) ?: return
        if (qs.isEmpty()) addMeal(parts, emptyMap()) else page = Page.Ask(parts, qs, 0, emptyMap())
    }

    fun answer(value: String) {
        val p = page as? Page.Ask ?: return
        val q = p.questions[p.at]
        val answers = p.answers + q.parts.associateWith { (p.answers[it] ?: emptyMap()) + (q.id to value) }
        if (p.at + 1 < p.questions.size) page = p.copy(at = p.at + 1, answers = answers) else addMeal(p.parts, answers)
    }

    /** Plans a meal and puts what it needs on the grocery list. */
    fun addMeal(parts: List<String>, answers: Answers) {
        val r = recipes ?: return
        // The website still shows a week, so the next meals land on today, tomorrow and so on.
        val e = PlanEntry(groceries.newPlanId(), (todayIndex() + queue.size) % 7, mealTitle(r, parts), parts,
            answers.filterKeys { it in parts }, System.currentTimeMillis(), onList = true)
        groceries.savePlan(e)
        val n = putOnList(e)
        combo = emptyList(); page = null; tab = "meals"; prefs.tab = "meals"
        say("Added ${low(r.nameOf(e))}, with ${count(n, "grocery", "groceries")}.", "Undo") { groceries.removePlan(listOf(e.id), withGroceries = true) }
    }

    /** For a meal planned on the website, which leaves its groceries off until someone adds them. */
    fun addGroceriesOf(e: PlanEntry) {
        val n = putOnList(e)
        groceries.setOnList(listOf(e.id))
        say("Added ${count(n, "grocery", "groceries")} for ${low(recipes?.nameOf(e) ?: e.name)}.")
    }

    /**
     * Puts a meal's ingredients on the list, except optional ones and pantry basics. An item that's already on it
     * gets this meal's amount added, and remembers both, so taking a meal off only takes its own amount along.
     */
    private fun putOnList(e: PlanEntry): Int {
        val r = recipes ?: return 0
        val lines = mergeShop(r, e.parts, e.answers).filter { !it.allOptional && !isBasic(it.item, prices) }
        lines.forEachIndexed { i, l -> putLine(r, l, e.id, i) }
        return lines.size
    }

    private fun putLine(r: Recipes, l: ShopLine, id: String, offset: Int) {
        val note = groceryNote(l)
        val listed = groceries.findListed(l.item.name, r::listKey)
        if (listed == null) {
            groceries.add(l.item.name, note, if (r.sectionById.containsKey(l.item.section)) l.item.section else "other", System.currentTimeMillis() + offset, mapOf(id to note))
        } else {
            val own = if (listed.plan.isEmpty()) mapOf(OWN to listed.note) else emptyMap()
            groceries.mergeInto(listed, mergeNote(listed.note, note), own + (id to note))
        }
    }

    /** Things this meal still needs from the store; null when its groceries were never put on the list. */
    fun toBuy(e: PlanEntry, items: List<Grocery>): Int? {
        val linked = items.filter { e.id in it.plan }
        return if (linked.isEmpty() && !e.onList) null else linked.count { !it.checked }
    }

    fun removeMeal(e: PlanEntry) {
        val name = low(recipes?.nameOf(e) ?: e.name)
        val before = groceries.state.value.items.filter { !it.checked && e.id in it.plan }
        timers.stopAll(e.id + "|")
        groceries.removePlan(listOf(e.id), withGroceries = true)
        page = null
        say("Removed $name" + if (before.isEmpty()) "." else " and its groceries.", "Undo") { groceries.savePlan(e); groceries.restore(before) }
    }

    /**
     * The last cooking step is done: the meal leaves the page, and so do the groceries that were bought for it.
     * Groceries that were never ticked stay, because they may still be needed; the message offers to remove them.
     */
    fun finishMeal(e: PlanEntry) {
        val name = recipes?.nameOf(e) ?: e.name
        val items = groceries.state.value.items.filter { e.id in it.plan }
        val bought = items.filter { it.checked && it.plan.keys.none { k -> k != e.id && k != OWN && queue.any { q -> q.id == k } } }
        val left = items.count { !it.checked }
        timers.stopAll(e.id + "|")
        groceries.removePlan(listOf(e.id), withGroceries = false)
        groceries.remove(bought.map { it.id })
        setCookAt(e.id, 0)
        page = null
        if (left == 0) say("Enjoy! $name is off the list.", "Undo") { groceries.savePlan(e); groceries.restore(bought) }
        else say("Enjoy! ${count(left, "thing", "things")} for it ${if (left == 1) "is" else "are"} still on the grocery list.", "Remove") { groceries.unlinkPlan(e.id) }
    }

    fun setCookAt(id: String, step: Int) {
        cookAt = (cookAt - id).filterKeys { k -> queue.any { it.id == k } } + if (step > 0) mapOf(id to step) else emptyMap()
        prefs.cookSteps = cookAt
        touchCook()
    }

    // ---------- Groceries ----------

    /** What the planned meals use that isn't on the list by itself. */
    fun basics(items: List<Grocery>): List<Basic> {
        val r = recipes ?: return emptyList()
        val here = items.filter { !it.checked || it.plan.keys.any { k -> queue.any { q -> q.id == k } } }.map { r.listKey(it.name) }.toSet()
        val found = LinkedHashMap<String, Basic>()
        queue.forEach { e ->
            mergeShop(r, e.parts, e.answers).filter { it.allOptional || isBasic(it.item, prices) }.forEach { l ->
                if (l.item.id in here) return@forEach
                val b = found[l.item.id]
                found[l.item.id] = Basic(l.item, l.allOptional && b?.optional != false, (b?.meals ?: emptyList()) + e)
            }
        }
        return found.values.sortedBy { it.optional }
    }

    fun buyBasic(b: Basic) {
        val r = recipes ?: return
        val notes = b.meals.associate { e ->
            e.id to (mergeShop(r, e.parts, e.answers).firstOrNull { it.item.id == b.item.id }?.let { l -> groceryNote(l).ifEmpty { groceryNote(l.copy(uses = l.uses.map { it.copy(optional = false) })) } } ?: "")
        }
        groceries.add(b.item.name, notes.values.fold("") { a, n -> mergeNote(a, n) }, if (r.sectionById.containsKey(b.item.section)) b.item.section else "other", plan = notes)
    }

    /** Adding by hand: "Bananas" or "2 lb onions". Asks first if it's already on the list unchecked. */
    fun addGrocery(typed: String) {
        val r = recipes ?: return
        val (note, name) = splitAmount(typed)
        if (name.isEmpty()) return
        val section = r.itemByName[normName(name)]?.section ?: r.guessSection(name)
        val listed = groceries.findListed(name, r::listKey)
        if (listed == null) { groceryDup = null; groceries.add(name, note, section); return }
        groceryDup = DupPrompt(
            text = "$name is already on your list" + (if (listed.note.isNotEmpty()) " (${listed.note})" else "") + ".",
            canMerge = note.isNotEmpty(),
            merge = {
                // On an item a meal put there, the amount added by hand is kept apart, so it stays when the meal goes.
                if (listed.plan.isEmpty()) groceries.setNote(listed, mergeNote(listed.note, note))
                else groceries.mergeInto(listed, mergeNote(listed.note, note), mapOf(OWN to mergeNote(listed.plan[OWN], note)))
                groceryDup = null
            },
            addAnyway = { groceries.add(name, note, section); groceryDup = null },
            skip = { groceryDup = null },
        )
    }

    fun removeGroceries(items: List<Grocery>) {
        if (items.isEmpty()) return
        groceries.remove(items.map { it.id })
        say("Removed " + (if (items.size == 1) low(recipes?.listRow(items[0], queue)?.name ?: items[0].name) else "${items.size} things") + ".", "Undo") { groceries.restore(items) }
    }

    private fun count(n: Int, one: String, many: String) = "$n " + if (n == 1) one else many
}
