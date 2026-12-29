package io.github.lucvdlee.dinnerrecipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The rules behind the pages, checked for every recipe, every answer and every pair of parts. */
class MealLogicTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "recipes.json").exists() }
    private val r = json.decodeFromString<Recipes>(File(repo, "recipes.json").readText())
    private val prices = json.decodeFromString<Prices>(File(repo, "prices.json").readText())
    private val pictures = json.decodeFromString<Pictures>(File(repo, "pictures.json").readText())

    /** Every way to answer a meal's questions. */
    private fun answers(parts: List<String>): List<Answers> = r.questions(parts).fold(listOf(emptyMap())) { all, q ->
        all.flatMap { a -> q.options.map { o -> a + q.parts.associateWith { (a[it] ?: emptyMap()) + (q.id to o.value) } } }
    }

    @Test fun everyMealCanBeCooked() {
        val pairs = r.components.flatMap { a -> r.components.filter { it.id != a.id }.map { listOf(a.id, it.id) } }
        var n = 0
        (r.meals.map { it.parts } + r.components.map { listOf(it.id) } + pairs + listOf(r.components.map { it.id })).forEach { parts ->
            answers(parts).forEach { a ->
                n++
                val e = PlanEntry("e", 0, "", parts, a)
                val steps = r.cookSteps(e)
                val want = r.partsOf(e).flatMap { c -> c.steps.indices.filter { condOk(a, c.id, c.steps[it].cond) }.map { "${c.id}|$it" } }
                assertEquals("$parts $a", want.sorted(), steps.drop(1).map { it.id }.sorted())
                // Within a part the steps stay in order.
                r.partsOf(e).forEach { c -> val i = steps.filter { it.part?.id == c.id }.map { it.index }; assertEquals("$parts $a ${c.id}", i.sorted(), i) }
                steps.drop(1).forEach { s ->
                    assertTrue("no text: $parts $a ${s.id}", s.brief.isNotEmpty())
                    (s.brief + s.need.map { it.name + it.amount }).forEach { assertTrue("$it in ${s.id}", "undefined" !in it && "**" !in it) }
                    s.need.forEach { assertTrue("${it.name} in ${s.id}", it.name.isNotBlank() && '<' !in it.name && '&' !in it.name.replace(" & ", "")) }
                }
                r.partsOf(e).forEach { c -> assertTrue(r.needsOf(c, a).let { l -> l.isNotEmpty() && l.all { it.amount.length <= 24 } }) }
            }
        }
        println("$n combinations of parts and answers")
        assertTrue(n > 300)
    }

    @Test fun everyPartHasAPicture() = r.components.forEach { c ->
        val p = pictures.components[c.id]
        assertTrue("no picture for ${c.id}", p != null && pictures.pictures[p.picture]!!.isNotEmpty())
    }

    @Test fun everyPartHasASlotAndAColor() {
        assertEquals(listOf("mashed", "pasta", "fries").sorted(), r.inSlot(Slot.Side, pictures).map { it.id }.sorted())
        assertEquals(listOf("pita", "buns", "classic-buns"), r.inSlot(Slot.Bread, pictures).map { it.id })
        assertEquals(listOf("tzatziki", "bacon-jam"), r.inSlot(Slot.Sauce, pictures).map { it.id })
        r.components.forEach { c ->
            assertTrue(c.id, toneName(c, pictures) in TONE_NAMES)
            assertTrue("no color for ${c.id} in pictures.json", pictures.components[c.id]?.tone in TONE_NAMES)
        }
        // A recipe that isn't in this copy of pictures.json yet still gets one.
        val new = r.components.first().copy(id = "something-new")
        assertTrue(toneName(new, null) in TONE_NAMES); assertEquals("yellow", toneName(new.copy(kind = "Side"), null))
    }

    @Test fun amounts() {
        assertEquals("5 cloves", sumAmounts(listOf("3 cloves", "2 cloves")))
        assertEquals("1½ cups", sumAmounts(listOf("½ cup", "1 cup")))
        assertEquals("¾ cup", sumAmounts(listOf("¼ cup", "½ cup")))
        assertEquals("3 lb", sumAmounts(listOf("1½ lb", "1½ lb")))
        assertEquals("8 to 12 slices + 7 oz", sumAmounts(listOf("8 to 12 slices", "7 oz")))
        assertEquals("2 tbsp", sumAmounts(listOf("to taste", "2 tbsp")))
        assertEquals("to taste", sumAmounts(listOf("to taste", "to taste")))
        assertEquals("3", sumAmounts(listOf("1", "2")))
        assertEquals("", sumAmounts(listOf("", "")))
    }

    @Test fun typedAmounts() {
        mapOf("bananas" to ("" to "Bananas"), "2 lb onions" to ("2 lb" to "Onions"), "3 lemons" to ("3" to "Lemons"), "½ cup of sour cream" to ("½ cup" to "Sour cream"),
            "1 ½ lb ground beef" to ("1 ½ lb" to "Ground beef"), "7 Up" to ("" to "7 Up"), "a bunch of dill" to ("" to "A bunch of dill"), "2 bags chips" to ("2 bags" to "Chips"),
            "1 lime" to ("1" to "Lime"), "2% milk" to ("" to "2% milk"), "12 eggs" to ("12" to "Eggs"), "2 large pizzas" to ("2" to "Large pizzas"), "" to ("" to ""))
            .forEach { (typed, want) -> assertEquals(typed, want, splitAmount(typed)) }
    }

    @Test fun times() {
        assertEquals(listOf("40 min", "1 hr", "1 hr 50", "2½ hr", "3 hr", "4 hr"), listOf(40, 60, 110, 150, 185, 225).map(::duration))
        assertEquals(listOf("15 min", "2:30", "1 hr 15", "2 hr"), listOf(900, 150, 4500, 7200).map(::timerLength))
        assertEquals(listOf("4:12", "0:05", "1:59:03"), listOf(252L, 5L, 7143L).map(::clock))
    }

    @Test fun basicsAreTheStaples() {
        val basics = r.items.filter { isBasic(it, prices) }.map { it.id }
        assertTrue(basics.containsAll(listOf("olive-oil", "salt-pepper", "flour", "soy-sauce")))
        assertTrue(basics.none { it in listOf("butter", "milk", "garlic", "chicken", "parmesan") })
    }

    @Test fun oldRecipesFileStillReads() {
        // A recipes.json without the new fields (the website before this version).
        val text = File(repo, "recipes.json").readText().replace(Regex("\"brief\": \\[[^\\]]*\\],"), "").replace("\"format\": 2", "\"format\": 1")
        val old = json.decodeFromString<Recipes>(text)
        assertEquals(1, old.format)
        assertTrue(old.cookSteps(PlanEntry("e", 0, "", listOf("chicken"))).drop(1).all { it.brief.isNotEmpty() })
    }
}
