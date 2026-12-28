package io.github.lucvdlee.dinnerrecipes

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/* The first half follows the same rules as the script in index.html, so the app and the website agree
   about the shared list. The second half is the app's own: names, cooking order, amounts. */

typealias Answers = Map<String, Map<String, String>>

fun condOk(answers: Answers, cid: String, cond: Map<String, String>?): Boolean {
    if (cond.isNullOrEmpty()) return true
    val c = answers[cid] ?: emptyMap()
    return cond.all { (k, v) -> c[k] == v }
}

/** Merged shopping list: shared ingredients appear once, in the order first used. */
fun mergeShop(r: Recipes, parts: List<String>, answers: Answers): List<ShopLine> {
    val order = LinkedHashMap<String, MutableList<ShopUse>>()
    parts.mapNotNull { r.componentById[it] }.forEach { c ->
        c.uses.forEach { u ->
            if (!condOk(answers, c.id, u.cond) || r.itemById[u.item] == null) return@forEach
            order.getOrPut(u.item) { mutableListOf() }.add(ShopUse(c, u.amount, u.short ?: u.amount, u.optional))
        }
    }
    return order.map { (k, uses) -> ShopLine(r.itemById.getValue(k), uses, uses.all { it.optional }) }
}

/** The note a meal's ingredient gets on the grocery list (non-optional uses only). */
fun groceryNote(line: ShopLine): String =
    line.uses.filter { !it.optional }.joinToString(" · ") { it.component.short + if (it.amount.isNotEmpty()) ": " + it.amount else "" }

fun matchMeal(r: Recipes, parts: List<String>): Meal? {
    val key = parts.sorted()
    return r.meals.firstOrNull { it.parts.sorted() == key }
}

fun mealTitle(r: Recipes, parts: List<String>): String =
    matchMeal(r, parts)?.name
        ?: if (parts.isEmpty()) "Build your own meal"
        else r.components.filter { it.id in parts }.joinToString(" + ") { it.name }

fun money(n: Double) = "$" + String.format(Locale.US, "%.2f", n)

/* Grocery list helpers, same as the website's normName / mergeNote */

fun normName(s: String): String {
    var n = s.lowercase().replace(Regex("\\s+"), " ").trim()
    if (n.length > 3) n = n.replace(Regex("oes$"), "o").replace(Regex("s$"), "")
    return n
}

fun mergeNote(old: String?, extra: String?): String {
    val o = (old ?: "").trim(); val e = (extra ?: "").trim()
    if (e.isEmpty() || o.lowercase().contains(e.lowercase())) return o
    return if (o.isNotEmpty()) "$o · $e" else e
}

/** Takes one planned meal's amounts out of a grocery note, keeping parts other meals also added. */
fun removeFragment(note: String, fragment: String, keep: Collection<String>): String {
    val kept = keep.flatMap { it.split(" · ") }.map { it.trim() }.toSet()
    val drop = fragment.split(" · ").map { it.trim() }.filter { it.isNotEmpty() && it !in kept }.toMutableList()
    return note.split(" · ").map { it.trim() }.filter { part -> if (part in drop) { drop.remove(part); false } else true }
        .filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Today as a plan day: 0 = Monday ... 6 = Sunday. */
fun todayIndex(): Int = java.time.LocalDate.now().dayOfWeek.value - 1

// ---------- The app's own ----------

/** Words that keep their capital in the middle of a sentence. */
private val PROPER = setOf("Italian", "American", "Yukon", "Greek", "English", "Doritos", "Parmesan")
fun low(s: String): String = if (s.substringBefore(' ') in PROPER) s else s.replaceFirstChar { it.lowercase() }
fun cap(s: String): String = s.replaceFirstChar { it.uppercase() }
fun sentence(names: List<String>): String = if (names.size < 2) names.joinToString("") else names.dropLast(1).joinToString(", ") + " and " + names.last()

/** "40 min", "1 hr 50", "2½ hr". */
fun duration(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes < 120 -> "1 hr" + if (minutes % 60 > 0) " ${minutes % 60}" else ""
    else -> floor((minutes / 60.0 + .25) * 2).toInt().let { "${it / 2}" + (if (it % 2 == 1) "½" else "") + " hr" }
}

/** "4:12", "1:59:03". */
fun clock(s: Long): String =
    (if (s >= 3600) "${s / 3600}:" + (s % 3600 / 60).toString().padStart(2, '0') else "${s / 60}") + ":" + (s % 60).toString().padStart(2, '0')

/** The length on a timer button: "15 min", "2:30". */
fun timerLength(seconds: Int): String = if (seconds % 60 == 0) duration(seconds / 60) else clock(seconds.toLong())

private val FRACTIONS = mapOf("½" to .5, "¼" to .25, "¾" to .75, "⅓" to 1 / 3.0, "⅔" to 2 / 3.0)
private val AMOUNT = Regex("^(\\d*)([½¼¾⅓⅔]?)(?: (.*))?$")
private val PLURAL = setOf("cup", "clove", "slice", "breast", "pack", "square", "sheet")

/** Adds up amounts of one ingredient: "2 cloves" and "3 cloves" is "5 cloves"; different units stay apart with a plus. */
fun sumAmounts(all: List<String>): String {
    val x = all.filter { it.isNotEmpty() && "to taste" !in it }
    if (x.isEmpty()) return all.firstOrNull { it.isNotEmpty() } ?: ""
    if (x.size == 1) return x[0]
    val m = x.map { AMOUNT.find(it)?.groupValues?.takeIf { g -> g[1].isNotEmpty() || g[2].isNotEmpty() } }
    val unit = m[0]?.get(3)?.removeSuffix("s") ?: ""
    if (m.any { it == null || it[3].removeSuffix("s") != unit }) return x.distinct().joinToString(" + ")
    val n = m.sumOf { (it!![1].toDoubleOrNull() ?: 0.0) + (FRACTIONS[it[2]] ?: 0.0) }
    val whole = floor(n + .01).toInt()
    val rest = FRACTIONS.entries.firstOrNull { abs(it.value - (n - whole)) < .02 }?.key ?: ""
    if (n - whole > .02 && rest.isEmpty()) return x.joinToString(" + ")
    return (if (whole > 0) "$whole" else "") + rest + if (unit.isEmpty()) "" else " $unit" + if (n > 1 && unit in PLURAL) "s" else ""
}

fun Recipes.partsOf(e: PlanEntry): List<Component> = e.parts.mapNotNull { componentById[it] }

/** "Bacon chicken and mash", or "Chicken gyros and oven fries" for a combination. */
fun Recipes.nameOf(parts: List<String>): String {
    matchMeal(this, parts)?.let { return it.label }
    val names = parts.mapNotNull { componentById[it] }.map { plain(it.name) }
    return sentence(names.mapIndexed { i, n -> if (i > 0) low(n) else n })
}
fun Recipes.nameOf(e: PlanEntry): String = nameOf(e.parts).ifEmpty { e.name }
fun Recipes.minutesOf(parts: List<String>): Int = parts.mapNotNull { componentById[it]?.minutes }.maxOrNull() ?: 0

/** A question to answer before a meal can be added. Parts that ask the same thing (a stand mixer) share one answer. */
data class Question(val id: String, val text: String, val options: List<ChoiceOption>, val parts: List<String>)
fun Recipes.questions(parts: List<String>): List<Question> =
    parts.mapNotNull { componentById[it] }.flatMap { c -> c.choices.map { it to c.id } }.groupBy { it.first.id }
        .map { (id, l) -> Question(id, plain(l[0].first.question), l[0].first.options, l.map { it.second }) }

/** Pantry basics (oil, spices, flour): most kitchens have them, so they aren't put on the list by themselves. */
fun isBasic(item: Item, prices: Prices?): Boolean {
    val known = prices?.stores?.values?.mapNotNull { it.items[item.id] }.orEmpty()
    return if (known.isNotEmpty()) known.any { it.staple } else item.section == "spices"
}

data class Need(val amount: String, val name: String)

/** One ingredient of a meal with its amount added up over the parts. Empty when it doesn't add up to something short. */
fun ShopLine.short(): String = sumAmounts(uses.filter { allOptional || !it.optional }.map { it.short }).takeIf { it.length <= 24 } ?: ""

/** Everything a meal uses: the things you bought first, then the basics, then what's optional. */
fun Recipes.everything(e: PlanEntry, prices: Prices?): List<Need> =
    mergeShop(this, e.parts, e.answers).sortedBy { if (it.allOptional) 2 else if (isBasic(it.item, prices)) 1 else 0 }
        .map { Need(it.short(), it.item.label + if (it.allOptional) " (optional)" else "") }

private val AMT = Regex("<span class=\"amt\">(.*?)</span>\\s*(.*)")
private fun need(p: Para): Need = AMT.matchEntire(p.html.trim())?.let { Need(plain(it.groupValues[1]).removePrefix("about "), cap(plain(it.groupValues[2]))) } ?: Need("", cap(plain(p.html)))

/** One step on the cooking page. The first one, "Get everything out", has no part. */
data class CookStep(
    val title: String, val part: Component? = null, val index: Int = 0, val step: Step? = null,
    val need: List<Need> = emptyList(), val brief: List<String> = emptyList(), val full: List<String> = emptyList(),
) {
    val id get() = if (part == null) "" else "${part.id}|$index"
    val timer get() = step?.timer
}

/**
 * The order to cook a meal in, across its parts. Saved meals carry their own. For other combinations each part's
 * steps are cut into blocks that end where you wait for a timer, and the blocks are sorted by when they have to
 * start for everything to finish together.
 */
fun Recipes.cookOrder(e: PlanEntry): List<StepRef> {
    fun shown(ref: StepRef) = componentById[ref.component]?.steps?.getOrNull(ref.step)?.let { condOk(e.answers, ref.component, it.cond) } == true
    matchMeal(this, e.parts)?.order?.takeIf { it.isNotEmpty() }?.let { return it.filter(::shown) }
    val comps = partsOf(e)
    val max = comps.maxOfOrNull { it.minutes } ?: 0
    data class Block(val at: Double, val steps: MutableList<StepRef>)
    return comps.flatMap { c ->
        val st = c.steps.indices.map { StepRef(c.id, it) }.filter(::shown)
        fun length(s: StepRef) = c.steps[s.step].let { it.timer?.let { t -> t.seconds / 60.0 } ?: (2 + it.need.size * .4) }
        val fit = c.minutes / st.sumOf { length(it) }.coerceAtLeast(1.0)
        var t = (max - c.minutes).toDouble()
        var block: Block? = null
        val blocks = mutableListOf<Block>()
        st.forEach { s ->
            (block ?: Block(t, mutableListOf()).also { blocks += it; block = it }).steps += s
            t += length(s) * fit
            if (c.steps[s.step].timer != null) block = null
        }
        blocks
    }.sortedBy { it.at }.flatMap { it.steps }
}

fun Recipes.cookSteps(e: PlanEntry, prices: Prices?): List<CookStep> {
    val comps = partsOf(e)
    // Hints about cooking two parts together; a saved meal's order already takes care of them.
    val hints = if (matchMeal(this, e.parts)?.order.isNullOrEmpty())
        comps.flatMap { c -> c.with.filter { w -> w.component in e.parts }.mapNotNull { it.note } } else emptyList()
    val first = CookStep("Get everything out", need = everything(e, prices), brief = hints + comps.mapNotNull { it.note })
    return listOf(first) + cookOrder(e).map { ref ->
        val c = componentById.getValue(ref.component); val s = c.steps[ref.step]
        fun ok(l: List<Para>) = l.filter { condOk(e.answers, c.id, it.cond) }
        val extra = s.extra.filter { it.component in e.parts }.map { it.html }
        val full = ok(s.p).map { it.html }
        CookStep(plain(s.title), c, ref.step, s, ok(s.need).map(::need), ok(s.brief).map { it.html }.ifEmpty { full } + extra,
            if (s.brief.isEmpty()) listOfNotNull(s.tip) else full + listOfNotNull(s.tip))
    }
}

/** Splits "2 lb onions" into the amount and the name. */
private val TYPED = Regex("^((?:\\d+(?:[.,/]\\d+)?)?\\s?[½¼¾⅓⅔]?(?:\\s?(?:lbs?|oz|kg|g|ml|l|liters?|gallons?|cups?|tbsp|tsp|packs?|packets?|cans?|jars?|bunch(?:es)?|bags?|box(?:es)?|bottles?|cartons?|dozen|heads?|rolls?)\\b\\.?)?)\\s+(?:of )?(\\p{L}.{2,})$", RegexOption.IGNORE_CASE)
fun splitAmount(typed: String): Pair<String, String> {
    val s = typed.trim().replace(Regex("\\s+"), " ")
    val m = TYPED.find(s)?.takeIf { it.groupValues[1].any { c -> c.isDigit() || c.toString() in FRACTIONS } } ?: return "" to cap(s)
    return m.groupValues[1].trim() to cap(m.groupValues[2])
}

/** One line on the Groceries tab: a list document, put in the words of the meals it's for. */
data class ListRow(val g: Grocery, val name: String, val amount: String, val about: String)

const val OWN = "own" // plan key on an item someone had already added by hand before a meal needed it too

fun Recipes.listRow(g: Grocery, queue: List<PlanEntry>): ListRow {
    val item = itemByName[normName(g.name)]
    val name = item?.label ?: cap(g.name)
    val own = g.plan[OWN].orEmpty()
    val meals = queue.filter { it.id in g.plan }
    if (item != null && meals.isNotEmpty()) {
        val amount = sumAmounts(meals.flatMap { e -> mergeShop(this, e.parts, e.answers).filter { it.item.id == item.id }.map { it.short() } })
        val who = sentence(meals.map { nameOf(it) }.distinct().mapIndexed { i, n -> if (i > 0) low(n) else n })
        return ListRow(g, name, amount, who + if (own.isNotEmpty()) ", plus $own" else "")
    }
    val by = g.addedBy?.takeIf { it.isNotEmpty() && g.plan.keys.all { k -> k == OWN } }?.let { "Added by $it" }.orEmpty()
    val short = g.note.isNotEmpty() && g.note.length <= 14 && ": " !in g.note && " · " !in g.note
    return ListRow(g, name, if (short) g.note else "", listOf(if (short) "" else g.note, by).filter { it.isNotEmpty() }.joinToString(". "))
}

/** What the meals' items on the list cost at a store; null when there's nothing to price or a price is missing. */
fun Recipes.listTotal(items: List<Grocery>, prices: Prices?, storeId: String): Double? {
    val shelf = prices?.stores?.get(storeId)?.items ?: return null
    val ids = items.filter { it.plan.keys.any { k -> k != OWN } }.mapNotNull { itemByName[normName(it.name)]?.id }.distinct()
    if (ids.isEmpty()) return null
    return ids.sumOf { shelf[it]?.price ?: return null }
}

/** What one portion of a meal costs at a store, basics included; null when a price is missing. */
fun Recipes.portionPrice(e: PlanEntry, prices: Prices?, storeId: String): Double? {
    val sp = prices?.stores?.get(storeId) ?: return null
    return partsOf(e).sumOf { c ->
        c.uses.filter { !it.optional && condOk(e.answers, c.id, it.cond) }.sumOf { u -> sp.used[c.id]?.get(u.item) ?: sp.items[u.item]?.price ?: return null } / c.serves
    }
}
