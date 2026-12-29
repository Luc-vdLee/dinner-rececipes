package io.github.lucvdlee.dinnerrecipes

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Taps through the real app, from picking a meal to finishing it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h880dp-xhdpi")
class FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as DinnerApp
    private val list get() = app.groceries.state.value.items
    private val queue get() = app.groceries.state.value.plan

    private fun tap(text: String) = tap(text, hasText(text) and hasClickAction())
    private fun tapIcon(label: String) = tap(label, hasContentDescription(label) and hasClickAction())
    /** When there are more of them: the one on the sheet comes last. */
    private fun tapIcon(label: String, at: Int) { rule.onAllNodes(hasContentDescription(label) and hasClickAction())[at].performClick(); rule.waitForIdle() }
    private fun tap(what: String, node: SemanticsMatcher) {
        val all = rule.onAllNodes(node); val n = all.fetchSemanticsNodes().size
        // Pages that were swiped away may still be there, out of sight.
        val seen = (0 until n).filter { all[it].isDisplayed() }.ifEmpty { (0 until n).toList() }
        assertEquals("Buttons called \"$what\". On screen: " + onScreen(), 1, seen.size)
        all[seen[0]].performScrollToIfNeeded().performClick(); rule.waitForIdle()
    }
    /** Taps only land on what is on screen, so bring it into view first. */
    private fun SemanticsNodeInteraction.performScrollToIfNeeded() = apply { if (!isDisplayed()) runCatching { performScrollTo() } }
    /** At least one thing on screen says this. */
    private fun sees(text: String) {
        val nodes = rule.onAllNodesWithText(text, substring = true)
        val n = nodes.fetchSemanticsNodes().size
        assertTrue("\"$text\" isn't on screen. There is: " + onScreen(), (0 until n).any { nodes[it].isDisplayed() })
    }
    private fun onScreen() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
        .flatMap { it.config[SemanticsProperties.Text] }.joinToString(" | ") { it.text }
    private fun back() { rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private val pages get() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and SemanticsMatcher.keyIsDefined(SemanticsActions.PageUp).let { p -> SemanticsMatcher("pager") { p.matches(it) || it.config.contains(SemanticsActions.PageDown) } }).onFirst()
    private fun swipeUp() { pages.performTouchInput { swipeUp(startY = height * .7f, endY = height * .2f, durationMillis = 150) }; rule.waitForIdle() }
    private fun swipeDown() { pages.performTouchInput { swipeDown(startY = height * .3f, endY = height * .8f, durationMillis = 150) }; rule.waitForIdle() }
    /** Sideways over the part whose button says "Change the side, now ...". */
    private fun swipePart(slot: String, left: Boolean) {
        rule.onNode(hasContentDescription("Change the $slot", substring = true) and hasClickAction()).performTouchInput { if (left) swipeLeft(durationMillis = 150) else swipeRight(durationMillis = 150) }
        rule.waitForIdle()
    }

    private val search get() = rule.onNode(hasSetTextAction())
    private fun gone(text: String) = assertFalse("\"$text\" is still on screen", rule.onAllNodesWithText(text, substring = true).let { l -> l.fetchSemanticsNodes().indices.any { l[it].isDisplayed() } })

    /** Someone else in the household plans a dinner, or the shared plan arrives after the app has opened. */
    @Test fun dinnersFromElsewhere() {
        tap("Not now"); sees("Garlic noodles"); sees("Nothing planned yet")
        fun plan(id: String, part: String) { rule.runOnUiThread { app.groceries.savePlan(PlanEntry(id, 0, part, listOf(part), createdAt = id.length.toLong(), onList = true)) }; rule.waitForIdle() }
        // The list starts at the top, so a dinner that arrives later is in view
        plan("a", "chicken"); sees("Planned"); sees("Bacon-wrapped chicken"); gone("Nothing planned yet")
        // Looking at a dish: it stays on screen when the plan changes
        tap("Garlic noodles"); sees("Creamy ginger-garlic noodles"); plan("bb", "sausage"); sees("Add dinner"); sees("Creamy ginger-garlic noodles")
        // Someone removes the dinner you're looking at: back to the list
        tap("All dishes"); tap("Crispy Italian sausage"); sees("Cook")
        rule.runOnUiThread { app.groceries.removePlan(listOf("a", "bb"), withGroceries = true) }; rule.waitForIdle(); sees("Nothing planned yet"); sees("Garlic noodles")
    }

    @Test fun findADish() {
        tap("Not now"); sees("Mains"); listOf("Garlic noodles", "Sausage pasta", "Beef crunchwraps", "Smashburgers", "Bacon chicken and mash", "Pita gyros", "Erwtensoep").forEach(::sees)
        // The kinds
        tap("Sides"); sees("Oven fries"); sees("Mashed potatoes"); gone("Sausage pasta"); tap("Breads"); sees("Pita bread"); gone("Oven fries"); tap("Sauces"); sees("Tzatziki"); tap("All"); sees("Sausage pasta")
        // By ingredient, and back to the results after looking at one
        search.performTextInput("sour cream"); sees("Beef crunchwraps"); sees("Uses sour cream"); gone("Sausage pasta")
        tap("Beef crunchwraps"); sees("Add dinner"); back(); sees("Uses sour cream"); back(); sees("Sausage pasta")
        // Nothing there, or not of this kind
        search.performTextInput("salmon"); sees("No dishes with “salmon”."); tap("Clear the search"); sees("Sausage pasta")
        tap("Sides"); search.performTextInput("gyros"); sees("No sides with “gyros”."); tap("Search all dishes"); sees("Pita gyros"); tapIcon("Clear the search"); sees("Sausage pasta")
        // The end of the list, and Dinners goes back to its top
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Bacon jam")); sees("Bacon jam"); gone("Garlic noodles")
        tap("Bacon jam"); sees("Add dinner"); tap("Dinners"); sees("Tzatziki"); gone("Garlic noodles"); tap("Dinners"); sees("Garlic noodles")
        // A planned dish is found once, marked as planned, and opens that dinner
        tap("Garlic noodles"); tap("Add dinner"); back(); sees("Planned"); sees("6 to buy"); search.performTextInput("noodles"); tap("Garlic noodles"); sees("Cook"); assertEquals(1, queue.size)
    }

    @Test fun planShopAndCook() {
        tap("Not now") // the store mode question on the first launch
        sees("Nothing planned yet"); tap("Beef crunchwraps"); sees("Crunchy beef crunchwraps")

        // A dinner with a question
        tap("Add dinner"); sees("Deglaze the beef with beer"); back(); sees("Crunchy beef crunchwraps"); assertTrue(queue.isEmpty())
        tap("Add dinner"); tap("Broth only")
        sees("Added. 11 things to buy."); sees("35 min, serves 4, 11 to buy"); sees("Crunchy beef crunchwraps")
        tap("Undo"); sees("Add dinner"); sees("Crunchy beef crunchwraps"); assertTrue(list.isEmpty())
        tap("Add dinner"); tap("Broth only"); assertEquals(1, queue.size)

        // Sideways for another main: the soup asks something first, and swiping back doesn't ask again
        val before = list.map { it.name }.toSet()
        swipePart("main", left = true); sees("Erwtensoep"); assertEquals(listOf("erwtensoep"), queue[0].parts); tap("One question first"); sees("peas"); back()
        swipePart("main", left = false); sees("Crunchy beef crunchwraps"); assertEquals(before, list.map { it.name }.toSet()); sees("Cook")

        // A side from the list, then the next one with the button and by swiping
        tapIcon("Add a side"); tap("Oven fries"); assertEquals(listOf("crunchwrap", "fries"), queue[0].parts); sees("Oven fries")
        tapIcon("Next side"); assertEquals(listOf("crunchwrap", "pasta"), queue[0].parts)
        swipePart("side", left = false); assertEquals(listOf("crunchwrap", "fries"), queue[0].parts)
        tapIcon("Change the side, now oven fries"); tap("No side"); assertEquals(listOf("crunchwrap"), queue[0].parts)

        // The second look at the list, a moment later, changes nothing
        val then = list.toSet(); shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS); rule.waitForIdle(); assertEquals(then, list.toSet()); assertEquals(before, list.map { it.name }.toSet())

        // A second dinner
        back(); sees("11 to buy"); tap("Garlic noodles"); sees("Creamy ginger-garlic noodles"); tap("Add dinner"); sees("Cook"); sees("Creamy ginger-garlic noodles")
        assertEquals(listOf("crunchwrap", "noodles"), queue.map { it.parts[0] })

        // Shopping
        tap("Groceries"); tap("Add an item")
        rule.onNode(hasSetTextAction()).performTextInput("2 lb onions"); rule.onNode(hasSetTextAction()).performImeAction()
        assertEquals("Onions" to "2 lb", list.last().let { it.name to it.note })
        rule.onNode(hasSetTextAction()).performTextInput("onions"); tap("Add")
        sees("Onions is already on your list (2 lb)."); tap("Skip"); tap("Done")
        val line = hasText("Tomatoes") and hasClickAction()
        rule.onNode(line).performScrollTo().assertIsOff().performClick(); rule.onNode(line).assertIsOn()
        assertTrue(list.first { it.name == "Tomatoes" }.checked)
        tapIcon("Store: Walmart. Tap to change."); tap("Publix"); sees("Publix")
        // Every aisle has its strip in view, wherever the list is
        val strips = rule.onAllNodes(hasContentDescription(" to get", substring = true)).fetchSemanticsNodes().size
        assertTrue("$strips", strips >= 4); (0 until strips).forEach { rule.onAllNodes(hasContentDescription(" to get", substring = true))[it].assertIsDisplayed() }
        rule.onNode(hasText("Check you have", substring = true) and hasClickAction()).performScrollTo().performClick(); rule.waitForIdle()
        tapIcon("Buy Soy sauce"); assertTrue(list.any { it.name == "Soy sauce" })
        // Everything ticked: the aisles fold up
        rule.runOnUiThread { list.filter { !it.checked }.forEach { app.groceries.setChecked(it, true) } }; rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNode(hasText("You have everything")).performScrollTo(); assertEquals(0, rule.onAllNodes(line).fetchSemanticsNodes().size)
        tapIcon("Produce, all in the cart"); rule.onNode(line).performScrollTo().assertIsOn()

        // Cooking, with a timer that keeps running on the next step and on the Dinners tab
        tap("Dinners"); sees("Creamy ginger-garlic noodles"); tap("All dishes"); sees("Ready to cook"); tap("Beef crunchwraps"); sees("35 min, serves 4, ready to cook"); tap("Cook")
        sees("Ground beef"); sees("Serves 4"); swipeUp()
        sees("1 of 8"); sees("Mix the spices in a small bowl"); tapIcon("Next: Brown the beef")
        sees("2 of 8"); tapIcon("Start the timer, 5 min"); rule.onNode(hasContentDescription("Pause the timer")).assertIsDisplayed(); swipeUp()
        sees("Wait for the beef timer")
        tap("More detail"); tapIcon("Close", 1); swipeDown(); sees("2 of 8"); swipeUp(); sees("3 of 8"); tapIcon("Back one step"); sees("2 of 8"); swipeUp()
        back(); sees("on step 3 of 8"); sees("Continue"); back(); sees("On step 3 of 8"); tap("Beef timer", hasText("Beef") and hasClickAction())
        sees("2 of 8"); tapIcon("Pause the timer"); assertFalse(app.timers.state.value.values.single().running); tapIcon("Resume the timer"); tapIcon("Pause the timer")
        for (n in 3..8) { swipeUp(); sees("$n of 8") }

        // The last step finishes the dinner: what was bought only for it goes, what is shared stays
        val had = list.size
        tap("Finish"); sees("Planned"); sees("Garlic noodles"); sees("Ready to cook"); assertEquals(1, queue.size); assertTrue(app.timers.state.value.isEmpty())
        assertTrue(list.size < had); assertTrue(list.none { it.name == "Ground beef" }); assertTrue(list.any { it.name == "Garlic" })

        // Remove a dinner, and look at Settings
        tap("Garlic noodles"); tap("Cook"); tap("Remove dinner"); assertTrue(queue.isEmpty()); sees("Nothing planned yet")
        tap("Settings"); sees("Offer store mode at my stores"); back(); sees("Nothing planned yet")
    }
}
