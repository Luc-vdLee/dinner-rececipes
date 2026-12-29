package io.github.lucvdlee.dinnerrecipes

/* A dinner is a main with at most one side, one bread and one sauce. Swiping changes one of them. */

enum class Slot(val label: String, val tone: String) {
    Main("Main", "plum"), Side("Side", "yellow"), Bread("Bread", "sky"), Sauce("Sauce", "green");
    val word get() = label.lowercase()
    val plural get() = label + "s"
}

/** For a main that has no color in pictures.json yet: any of these, but always the same one. */
private val MAIN_TONES = listOf("plum", "red", "lilac", "indigo", "rust", "coral", "pink")

fun slotOf(c: Component, p: Pictures?): Slot = when {
    c.kind == "Main" -> Slot.Main
    else -> p?.components?.get(c.id)?.slot?.let { s -> Slot.entries.firstOrNull { it.word == s && it != Slot.Main } } ?: Slot.Side
}

/** The color of a part, by name: from pictures.json, or else the one of its slot. */
fun toneName(c: Component, p: Pictures?): String {
    p?.components?.get(c.id)?.tone?.takeIf { it in TONE_NAMES }?.let { return it }
    val slot = slotOf(c, p)
    return if (slot != Slot.Main) slot.tone else MAIN_TONES[Math.floorMod(c.id.hashCode(), MAIN_TONES.size)]
}

fun Recipes.inSlot(slot: Slot, p: Pictures?): List<Component> = components.filter { slotOf(it, p) == slot }

/** The parts from top to bottom: main, side, bread, sauce. Parts this copy of the recipes doesn't know are left out. */
fun Recipes.stack(parts: List<String>, p: Pictures?): List<String> = parts.mapNotNull { componentById[it] }.sortedBy { slotOf(it, p).ordinal }.map { it.id }

/** A dish on the Dinners tab: a planned dinner (entry), or one from the list that isn't planned yet, maybe with other parts swiped in. */
data class Dinner(val key: String, val parts: List<String>, val entry: PlanEntry? = null)

fun Recipes.leadSlot(d: Dinner, p: Pictures?): Slot = d.parts.firstOrNull()?.let(componentById::get)?.let { slotOf(it, p) } ?: Slot.Main

/**
 * Every dish there is, each one once: mains with what they are usually served with (the saved meals), then the
 * sides, breads and sauces by themselves. Quickest first within each kind.
 */
fun dishes(r: Recipes, p: Pictures?): List<Dinner> {
    val meals = r.meals.map { Dinner("idea-" + it.id, r.stack(it.parts, p)) }.filter { it.parts.isNotEmpty() }
    // What already leads a saved meal is found there.
    val alone = r.components.filter { c -> meals.none { it.parts == listOf(c.id) || (slotOf(c, p) == Slot.Main && it.parts[0] == c.id) } }.map { Dinner("dish-" + it.id, listOf(it.id)) }
    return (meals + alone).sortedWith(compareBy({ r.leadSlot(it, p).ordinal }, { r.minutesOf(it.parts) }))
}

/** The planned dinners, in the order they were added, then every dish. */
fun dinners(r: Recipes, p: Pictures?, queue: List<PlanEntry>, swaps: Map<String, List<String>>): List<Dinner> =
    queue.map { Dinner(it.id, r.stack(it.parts, p), it) } + dishes(r, p).map { d -> swaps[d.key]?.let { d.copy(parts = r.stack(it, p)) } ?: d }

/** A dish in the list. why: what the search found, when the name doesn't say it. */
data class Found(val d: Dinner, val why: String = "")

private val MARKS = Regex("\\p{M}+")
private val BREAKS = Regex("[^a-z0-9]+")
private val SMALL = setOf("a", "and", "the", "with", "or", "of", "en", "met")
private fun words(s: String): List<String> = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, "").lowercase().split(BREAKS).filter { it.isNotEmpty() }

/** "tom" finds tomatoes, "tomatoes" finds tomato, "worst" finds rookworst; short words only count at the start of a word. */
private fun hit(q: String, text: String): Boolean {
    val one = normName(q)
    return words(text).any { it.startsWith(q) || it.startsWith(one) || (one.length >= 4 && one in it) }
}

/**
 * Dishes that fit everything that was typed: by name first, then by a part that comes with it, then by ingredient.
 * Only when there are none, those that mention it in their steps ("soup").
 */
fun Recipes.find(all: List<Dinner>, typed: String): List<Found> {
    val q = words(typed).let { l -> l.filter { it !in SMALL }.ifEmpty { l } }
    if (q.isEmpty()) return all.map { Found(it) }
    val ranked = all.mapNotNull { d ->
        val parts = d.parts.mapNotNull(componentById::get)
        val name = listOfNotNull(nameOf(d.parts), matchMeal(this, d.parts)?.name, parts.firstOrNull()?.name, d.entry?.name.takeIf { parts.isEmpty() }).joinToString(" ")
        val left = q.filter { !hit(it, name) }
        val with = left.mapNotNull { w -> parts.drop(1).firstOrNull { hit(w, it.name) }?.let { w to low(plain(it.name)) } }.toMap()
        val items = parts.flatMap { it.uses }.mapNotNull { itemById[it.item] }
        val uses = (left - with.keys).associateWith { w -> (items.firstOrNull { hit(w, it.label) } ?: items.firstOrNull { hit(w, it.name) })?.let { low(it.label) } ?: return@mapNotNull null }
        val why = listOfNotNull(with.values.distinct().takeIf { it.isNotEmpty() }?.let { "With " + sentence(it) }, uses.values.distinct().takeIf { it.isNotEmpty() }?.let { "Uses " + sentence(it) })
        Found(d, why.joinToString(". ")) to if (uses.isNotEmpty()) 2 else if (with.isNotEmpty()) 1 else 0
    }
    if (ranked.isEmpty()) return all.filter { d -> d.parts.mapNotNull(componentById::get).any { c -> c.steps.joinToString(" ") { s -> s.title + " " + s.p.joinToString(" ") { plain(it.html) } }.let { t -> q.all { hit(it, t) } } } }.map { Found(it) }
    return ranked.sortedBy { it.second }.map { it.first }
}

/** Questions that still need an answer for these parts. */
fun Recipes.unanswered(parts: List<String>, answers: Answers): List<Question> = questions(parts).filter { q -> q.parts.any { answers[it]?.get(q.id) == null } }

/** Answers for these parts, from the ones given before. Parts that ask the same thing (a stand mixer) share one answer. */
fun Recipes.fillAnswers(parts: List<String>, known: Answers): Answers {
    val out = known.filterKeys { it in parts }.toMutableMap()
    questions(parts).forEach { q ->
        val v = q.parts.firstNotNullOfOrNull { known[it]?.get(q.id) }?.takeIf { v -> q.options.any { it.value == v } } ?: return@forEach
        q.parts.forEach { c -> if (out[c]?.get(q.id) == null) out[c] = out[c].orEmpty() + (q.id to v) }
    }
    return out
}

/** What one part uses, for the page where you get everything out. */
fun Recipes.needsOf(c: Component, answers: Answers): List<Need> = c.uses.filter { condOk(answers, c.id, it.cond) }.mapNotNull { u ->
    val item = itemById[u.item] ?: return@mapNotNull null
    Need((u.short ?: u.amount).takeIf { it.length <= 24 } ?: "", item.label + if (u.optional) " (optional)" else "")
}
