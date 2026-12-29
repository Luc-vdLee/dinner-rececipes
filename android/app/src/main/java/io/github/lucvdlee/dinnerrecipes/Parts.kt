package io.github.lucvdlee.dinnerrecipes

/* A dinner is a main with at most one side, one bread and one sauce. Swiping changes one of them. */

enum class Slot(val label: String, val tone: String) {
    Main("Main", "plum"), Side("Side", "yellow"), Bread("Bread", "sky"), Sauce("Sauce", "green");
    val word get() = label.lowercase()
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

/** One page on the Dinners tab: a planned dinner, or an idea (a saved meal that isn't planned, maybe with other parts swiped in). */
data class Dinner(val key: String, val parts: List<String>, val entry: PlanEntry? = null, val idea: String? = null)

/**
 * The planned dinners, in the order they were added, then the ideas, quickest first. An idea keeps its place while its
 * parts change. Saved recipes without a main (buns, bacon jam) come last.
 */
fun dinners(r: Recipes, p: Pictures?, queue: List<PlanEntry>, swaps: Map<String, List<String>>): List<Dinner> {
    val taken = queue.mapNotNull { matchMeal(r, it.parts)?.id }.toSet()
    return queue.map { Dinner(it.id, r.stack(it.parts, p), it) } +
        r.meals.filter { it.id !in taken && it.parts.any(r.componentById::containsKey) }
            .sortedWith(compareBy({ m -> m.parts.none { r.componentById[it]?.kind == "Main" } }, { r.minutesOf(it.parts) }))
            .map { Dinner("idea-" + it.id, r.stack(swaps[it.id] ?: it.parts, p), idea = it.id) }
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
