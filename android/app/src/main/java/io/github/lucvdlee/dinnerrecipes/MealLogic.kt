package io.github.lucvdlee.dinnerrecipes

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/* The same rules as the script in index.html, so the app and the website agree. */

typealias Answers = Map<String, Map<String, String>>

fun condOk(answers: Answers, cid: String, cond: Map<String, String>?): Boolean {
    if (cond.isNullOrEmpty()) return true
    val c = answers[cid] ?: emptyMap()
    return cond.all { (k, v) -> c[k] == v }
}

fun condAnswered(answers: Answers, cid: String, cond: Map<String, String>?): Boolean {
    if (cond.isNullOrEmpty()) return true
    val c = answers[cid] ?: emptyMap()
    return cond.keys.all { !c[it].isNullOrEmpty() }
}

data class PendingChoice(val component: Component, val choice: Choice)

fun pendingChoices(r: Recipes, parts: List<String>, answers: Answers): List<PendingChoice> =
    parts.mapNotNull { r.componentById[it] }.flatMap { c ->
        c.choices.filter { answers[c.id]?.get(it.id).isNullOrEmpty() }.map { PendingChoice(c, it) }
    }

/** Merged shopping list: shared ingredients appear once, in the order first used. */
fun mergeShop(r: Recipes, parts: List<String>, answers: Answers): List<ShopLine> {
    val order = LinkedHashMap<String, MutableList<ShopUse>>()
    parts.mapNotNull { r.componentById[it] }.forEach { c ->
        c.uses.forEach { u ->
            if (!condOk(answers, c.id, u.cond) || r.itemById[u.item] == null) return@forEach
            order.getOrPut(u.item) { mutableListOf() }.add(ShopUse(c, u.amount, u.optional))
        }
    }
    return order.map { (k, uses) -> ShopLine(r.itemById.getValue(k), uses, uses.all { it.optional }) }
}

fun usageText(line: ShopLine): String =
    if (line.uses.size == 1) line.uses[0].amount.takeIf { it.isNotEmpty() }?.let { "You need $it" } ?: ""
    else line.uses.joinToString(" · ") { u ->
        u.component.short + ": " + u.amount.ifEmpty { "some" } + if (u.optional && !line.allOptional) " (optional)" else ""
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

fun mealSubtitle(r: Recipes, parts: List<String>): String {
    val comps = parts.mapNotNull { r.componentById[it] }
    if (comps.isEmpty()) return "Tick the components you want to cook together."
    val serves = comps.map { it.serves }.distinct().sorted()
    val servesText = if (serves.size == 1) "Serves ${serves[0]}" else "Serves ${serves.first()} to ${serves.last()}"
    return "$servesText. Ready in about ${comps.maxOf { it.minutes }} minutes."
}

data class PlanLine(val component: Component, val text: String)

/** "Game plan": the longest component starts first so everything finishes together. */
fun gamePlan(comps: List<Component>): List<PlanLine> {
    val max = comps.maxOfOrNull { it.minutes } ?: 0
    return comps.map { c ->
        val shared = comps.firstNotNullOfOrNull { o -> if (o !== c) o.with.firstOrNull { it.component == c.id }?.plan else null }
        val off = max - c.minutes
        PlanLine(c, shared ?: if (off <= 0) "start right away" else "start about $off minutes in")
    }
}

/** Components in cooking order: longest first. */
fun cookOrder(r: Recipes, parts: List<String>): List<Component> =
    parts.mapNotNull { r.componentById[it] }.sortedByDescending { it.minutes }

data class ShownStep(val step: Step, val index: Int)

/** Steps for the current answers. index is the step's place in the full list (keeps check marks stable). */
fun shownSteps(c: Component, answers: Answers): Pair<List<ShownStep>, Boolean> {
    var hiddenUnanswered = false
    val shown = c.steps.mapIndexedNotNull { i, st ->
        when {
            condOk(answers, c.id, st.cond) -> ShownStep(st, i)
            !condAnswered(answers, c.id, st.cond) -> { hiddenUnanswered = true; null }
            else -> null
        }
    }
    return shown to hiddenUnanswered
}

/** Paragraph html for the current answers; null entries are hidden. One "answer the question" note at most. */
fun shownParas(c: Component, paras: List<Para>, answers: Answers): List<Pair<String, Boolean>> {
    var asked = false
    return paras.mapNotNull { p ->
        when {
            condOk(answers, c.id, p.cond) -> p.html to false
            !condAnswered(answers, c.id, p.cond) && !asked -> { asked = true; "Answer the question at the top of the page to see this part." to true }
            else -> null
        }
    }
}

data class PriceSummary(
    val head: String,
    val buy: Double = 0.0,
    val perPortion: Double = 0.0,
    val stapleBuy: Double = 0.0,
    val staplePortion: Double = 0.0,
    val missing: List<String> = emptyList(),
    val ageDays: Long = 0,
    val message: String? = null,
)

fun money(n: Double) = "$" + String.format(Locale.US, "%.2f", n)

fun priceSummary(r: Recipes, prices: Prices?, storeId: String, parts: List<String>, answers: Answers): PriceSummary? {
    if (prices == null || prices.stores.isEmpty() || parts.isEmpty()) return null
    val store = r.store(storeId)
    val sp = prices.stores[store.id]
    if (sp == null) {
        val names = r.stores.filter { prices.stores.containsKey(it.id) }.joinToString(", ") { it.name }
        return PriceSummary(head = "", message = "No prices for ${store.name}. The price check covers $names.")
    }
    if (pendingChoices(r, parts, answers).isNotEmpty()) return PriceSummary(head = "", message = "Answer the question above to see prices.")
    var buy = 0.0; var used = 0.0; var sBuy = 0.0; var sUsed = 0.0
    val missing = mutableListOf<String>(); val counted = HashSet<String>()
    parts.mapNotNull { r.componentById[it] }.forEach { c ->
        c.uses.forEach { u ->
            if (u.optional || !condOk(answers, c.id, u.cond)) return@forEach
            val it = sp.items[u.item]
            val price = it?.price
            if (it == null || price == null) {
                val name = r.itemById[u.item]?.name ?: u.item
                if (name !in missing) missing += name
                return@forEach
            }
            val per = (sp.used[c.id]?.get(u.item) ?: price) / c.serves
            if (counted.add(u.item)) { if (it.staple) sBuy += price else buy += price }
            if (it.staple) sUsed += per else used += per
        }
    }
    var whenText = ""; var age = 0L
    prices.checkedAt?.let { s ->
        runCatching {
            val t = OffsetDateTime.parse(s)
            whenText = " · checked " + t.atZoneSameInstant(java.time.ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US))
            age = ChronoUnit.DAYS.between(t.toInstant(), java.time.Instant.now())
        }
    }
    return PriceSummary("${store.name} prices$whenText", buy, used, sBuy, sUsed, missing, age)
}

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

fun fmtSeconds(s: Long): String = "${s / 60}:" + (s % 60).toString().padStart(2, '0')

/** Takes one planned meal's amounts out of a grocery note, keeping parts other meals also added. */
fun removeFragment(note: String, fragment: String, keep: Collection<String>): String {
    val kept = keep.flatMap { it.split(" · ") }.map { it.trim() }.toSet()
    val drop = fragment.split(" · ").map { it.trim() }.filter { it.isNotEmpty() && it !in kept }.toMutableList()
    return note.split(" · ").map { it.trim() }.filter { part -> if (part in drop) { drop.remove(part); false } else true }
        .filter { it.isNotEmpty() }.joinToString(" · ")
}

/** Today as a plan day: 0 = Monday ... 6 = Sunday. */
fun todayIndex(): Int = java.time.LocalDate.now().dayOfWeek.value - 1
