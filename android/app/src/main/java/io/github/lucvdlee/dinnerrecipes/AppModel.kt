package io.github.lucvdlee.dinnerrecipes

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the duplicate prompt asks: merge amounts, add anyway or skip (like the website's askDup). */
data class DupPrompt(val text: String, val canMerge: Boolean, val merge: () -> Unit, val addAnyway: () -> Unit, val skip: () -> Unit)

/** The short message at the bottom of the screen, with at most one thing to tap. */
data class Toast(val text: String, val action: String? = null, val run: () -> Unit = {})

/** Pages that open on top of the tabs. */
sealed interface Page {
    /** Recipe questions, one at a time, before a dinner is added or cooked. key is the dinner's page. */
    data class Ask(val key: String, val parts: List<String>, val questions: List<Question>, val at: Int, val answers: Answers) : Page
    data class Cook(val id: String) : Page
}

/** The list to pick one part of a dinner from. band is the part it replaces; null adds one. */
data class PartSheet(val key: String, val slot: Slot, val band: Int?)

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

    /** "meals", "groceries" or "settings". The app never opens on Settings. */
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
    /** Other parts swiped into the dish that is open, while it isn't planned yet: its key to its parts now. */
    private var swaps by mutableStateOf(mapOf<String, List<String>>())
    /** The dish that fills the Dinners tab; null shows the list. */
    var focus by mutableStateOf<String?>(null)
        private set
    /** What is typed in the search box above the list, and which kind of dish it shows; null is all of them. */
    var query by mutableStateOf("")
    var only by mutableStateOf<Slot?>(null)
    /** Goes up each time the list has to start at the top again. */
    var fresh by mutableIntStateOf(0)
        private set
    /** The planned dinners and then every dish. */
    val dinners by derivedStateOf { recipes?.let { dinners(it, pictures, queue, swaps) } ?: emptyList() }
    /** Answers given for each planned dinner, so swiping a part away and back doesn't ask again. */
    private val answered = HashMap<String, Answers>()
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
    var adding by mutableStateOf(false)
    var showBasics by mutableStateOf(false)
    var partSheet by mutableStateOf<PartSheet?>(null)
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

    fun selectTab(t: String) {
        // Tapping Dinners while you're there goes back to the whole list.
        if (t == "meals" && tab == t && page == null) { if (focus != null) closeDinner() else clearSearch() }
        tab = t; prefs.tab = t; page = null; toast = null
        groceryDup = null; editing = false; pickStore = false; adding = false; partSheet = null; detailOf = null
    }
    /** From an empty grocery list. */
    fun openDishes() { selectTab("meals"); closeDinner(); clearSearch() }
    /** Tapped a dish in the list. It opens the way it was saved. */
    fun openDinner(key: String) { swaps = emptyMap(); focus = key }
    /** Back to the list, which is still where it was. */
    fun closeDinner() { focus = null; swaps = emptyMap() }
    fun clearSearch() { query = ""; only = null; fresh++ }
    fun openSettings() = selectTab("settings")
    fun openCook(id: String) { toast = null; focus = id; page = Page.Cook(id); touchCook() }
    /** Tapped a running timer: opens the step it belongs to. */
    fun openTimer(t: TimerState) {
        val (id, part, step) = t.key.split("|").takeIf { it.size == 3 } ?: return
        val e = queue.firstOrNull { it.id == id } ?: return
        val i = recipes?.cookSteps(e)?.indexOfFirst { it.id == "$part|$step" } ?: return
        // The part this timer was for has been swiped away.
        if (i <= 0) { if (t.finished) timers.stop(t.key) else say("${t.label} timer, from ${low(recipes?.componentById?.get(part)?.let { plain(it.name) } ?: "another dinner")}.", "Stop it") { timers.stop(t.key) }; return }
        if (t.finished) timers.stop(t.key)
        openCook(id); setCookAt(id, i)
    }
    /** The back arrow and the phone's back button. */
    fun back() {
        val p = page
        detailOf = null
        page = if (p is Page.Ask && p.at > 0) p.copy(at = p.at - 1) else null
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

    // ---------- Dinners ----------

    private fun dinner(key: String) = dinners.firstOrNull { it.key == key }

    /** Swiped a part sideways: the next (1) or previous (-1) one of its kind takes its place, the rest stays. */
    fun turn(key: String, band: Int, dir: Int) {
        val r = recipes ?: return
        val d = dinner(key) ?: return
        val now = d.parts.getOrNull(band) ?: return
        val options = r.inSlot(slotOf(r.componentById.getValue(now), pictures), pictures).map { it.id }.filter { it == now || it !in d.parts }
        if (options.size < 2) return
        setParts(d, d.parts.toMutableList().also { it[band] = options[Math.floorMod(options.indexOf(now) + dir, options.size)] })
    }

    fun openParts(key: String, slot: Slot, band: Int?) { toast = null; focus = key; partSheet = PartSheet(key, slot, band) }

    /** Picked from the list: id replaces the part the list was opened for, or is added. Null takes it off. */
    fun pickPart(id: String?) {
        val s = partSheet ?: return
        partSheet = null
        val d = dinner(s.key) ?: return
        val old = s.band?.let(d.parts::getOrNull)
        if (id != old) setParts(d, d.parts.filter { it != old && it != id } + listOfNotNull(id))
    }

    private fun setParts(d: Dinner, parts: List<String>) {
        val r = recipes ?: return
        val new = r.stack(parts, pictures)
        toast = null; focus = d.key
        val e = d.entry
        if (e == null) { swaps = mapOf(d.key to new); return }
        val known = (answered[e.id].orEmpty()) + e.answers
        answered[e.id] = known
        val step = cookAt[e.id] ?: 0
        change(e, new, r.fillAnswers(new, known))
        if (step > 0) {
            setCookAt(e.id, 0)
            say("Cooking starts from the beginning again.", "Undo") { queue.firstOrNull { it.id == e.id }?.let { change(it, e.parts, e.answers); setCookAt(e.id, step) } }
        }
    }

    /** Gives a planned dinner other parts or answers. Its groceries follow, if they were on the list. */
    private fun change(e: PlanEntry, parts: List<String>, answers: Answers) {
        val r = recipes ?: return
        val new = e.copy(parts = parts, answers = answers.filterKeys { it in parts }, name = mealTitle(r, parts))
        queue = queue.map { if (it.id == e.id) new else it }
        groceries.savePlan(new)
        val items = groceries.state.value.items
        if (!e.onList && items.none { e.id in it.plan }) return
        fitList(r, e, new, items)
        // The shared list answers a moment later, so a second quick swipe can work with an old copy. Look once more when it's quiet.
        fitLater += e.id
        fitJob?.cancel()
        fitJob = viewModelScope.launch {
            delay(1_000)
            queue.filter { it.id in fitLater }.forEach { fitList(r, it, it, groceries.state.value.items) }
            fitLater.clear()
        }
    }
    private val fitLater = mutableSetOf<String>()
    private var fitJob: Job? = null


    /** What still has to be answered before a planned dinner can be cooked. */
    fun open(d: Dinner): Boolean = d.entry != null && recipes?.unanswered(d.parts, d.entry.answers)?.isNotEmpty() == true

    /** Adds a dish to the planned dinners. Asks the recipe's questions first, if it has any. */
    fun choose(d: Dinner) {
        val r = recipes ?: return
        val known = r.fillAnswers(d.parts, d.entry?.answers.orEmpty())
        val qs = r.unanswered(d.parts, known)
        toast = null; focus = d.key
        if (qs.isNotEmpty()) page = Page.Ask(d.key, d.parts, qs, 0, known) else if (d.entry == null) addMeal(d.parts, known, d.key)
    }

    fun answer(value: String) {
        val p = page as? Page.Ask ?: return
        val q = p.questions[p.at]
        val answers = p.answers + q.parts.associateWith { (p.answers[it] ?: emptyMap()) + (q.id to value) }
        if (p.at + 1 < p.questions.size) { page = p.copy(at = p.at + 1, answers = answers); return }
        val e = queue.firstOrNull { it.id == p.key }
        if (e == null) { addMeal(p.parts, answers, p.key); return }
        page = null
        answered[e.id] = answered[e.id].orEmpty() + answers
        change(e, p.parts, answers)
        say("Saved." + if (e.onList) " ${count(stillToBuy(e.id), "thing", "things")} to buy." else "")
    }

    /** What a planned dinner needs, without what's already in the cart for it. */
    private fun stillToBuy(id: String): Int {
        val r = recipes ?: return 0
        val got = groceries.state.value.items.filter { it.checked && id in it.plan }.map { r.listKey(it.name) }.toSet()
        return bought(r, queue.firstOrNull { it.id == id } ?: return 0).count { it.item.id !in got }
    }

    /** What goes on the grocery list for a dinner: everything except optional ingredients and pantry basics. */
    private fun bought(r: Recipes, parts: List<String>, answers: Answers) = mergeShop(r, parts, answers).filter { !it.allOptional && !isBasic(it.item, prices) }
    private fun bought(r: Recipes, e: PlanEntry) = bought(r, e.parts, e.answers)

    /** For a dish that isn't planned: how many things it needs, and how many of those aren't on the grocery list yet. */
    fun wouldBuy(d: Dinner, items: List<Grocery>): Pair<Int, Int> {
        val r = recipes ?: return 0 to 0
        val need = bought(r, d.parts, r.fillAnswers(d.parts, emptyMap())).map { it.item.id }
        val here = items.filter { !it.checked }.map { r.listKey(it.name) }.toSet()
        return need.size to need.count { it !in here }
    }

    /** Plans a dinner and puts what it needs on the grocery list. from is the dish in the list it was made from. */
    fun addMeal(parts: List<String>, answers: Answers, from: String? = null) {
        val r = recipes ?: return
        // The website still shows a week, so the next dinners land on today, tomorrow and so on.
        val e = PlanEntry(groceries.newPlanId(), (todayIndex() + queue.size) % 7, mealTitle(r, parts), parts,
            answers.filterKeys { it in parts }, System.currentTimeMillis(), onList = true)
        val before = swaps
        groceries.savePlan(e)
        if (queue.none { it.id == e.id }) queue = queue + e
        val n = putOnList(e)
        // It stays on screen, now as a planned dinner. Back in the list it is on top, so the search is done.
        swaps = emptyMap(); clearSearch()
        focus = e.id; page = null; tab = "meals"; prefs.tab = "meals"
        say("Added. ${count(n, "thing", "things")} to buy.", "Undo") {
            queue = queue.filter { it.id != e.id }
            if (focus == e.id) { swaps = before; focus = from }
            groceries.removePlan(listOf(e.id), withGroceries = true)
        }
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
        val lines = bought(r, e)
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

    /**
     * A planned dinner got another part. Things only the old part used go off the list, new ones are added, and
     * amounts follow. What is already ticked stays: it's in the cart. So do basics someone chose to buy, while they're used.
     */
    private fun fitList(r: Recipes, old: PlanEntry, e: PlanEntry, items: List<Grocery>) {
        val need = bought(r, e)
        val had = bought(r, old).map { it.item.id }.toSet()
        val all = (mergeShop(r, e.parts, e.answers).filter { it.item.id !in had } + need).associateBy { it.item.id }
        val mine = items.filter { e.id in it.plan }.groupBy { r.listKey(it.name) }
        mine.forEach { (id, l) ->
            val line = all[id]
            l.filter { !it.checked }.forEach { g -> if (line == null) groceries.unlink(g, e.id) else groceries.setAmount(g, e.id, noteFor(line)) }
        }
        need.filter { it.item.id !in mine }.forEachIndexed { i, l -> putLine(r, l, e.id, i) }
    }

    private fun noteFor(l: ShopLine) = groceryNote(l).ifEmpty { groceryNote(l.copy(uses = l.uses.map { it.copy(optional = false) })) }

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
        queue = queue.filter { it.id != e.id }
        page = null; partSheet = null; focus = null
        say("Removed $name" + if (before.isEmpty()) "." else " and its groceries.", "Undo") { groceries.savePlan(e); groceries.restore(before); focus = e.id }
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
        queue = queue.filter { it.id != e.id }
        page = null; focus = null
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
            e.id to (mergeShop(r, e.parts, e.answers).firstOrNull { it.item.id == b.item.id }?.let(::noteFor) ?: "")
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
