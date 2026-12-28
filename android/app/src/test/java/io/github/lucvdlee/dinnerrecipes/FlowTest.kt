package io.github.lucvdlee.dinnerrecipes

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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    private fun tap(what: String, node: SemanticsMatcher) {
        val n = rule.onAllNodes(node).fetchSemanticsNodes().size
        assertEquals("Buttons called \"$what\". On screen: " + onScreen(), 1, n)
        rule.onNode(node).performScrollToIfNeeded().performClick(); rule.waitForIdle()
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
    private fun scrollTo(text: String) { rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true)); rule.waitForIdle() }
    private fun back() { rule.activity.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    @Test fun planShopAndCook() {
        tap("Not now") // the store mode question on the first launch
        sees("Pick your next meal or two")

        // A meal with a question
        tap("Pick a meal"); tap("Beef crunchwraps"); sees("Deglaze the beef with beer")
        back(); sees("Add a meal")
        tap("Beef crunchwraps"); tap("Broth only")
        sees("Next up"); sees("Added beef crunchwraps, with 11 groceries."); sees("35 min, 11 to buy")
        tap("Undo"); sees("Pick your next meal or two"); assertTrue(list.isEmpty())
        tap("Pick a meal"); tap("Beef crunchwraps"); tap("Broth only")

        // A suggestion, and two parts combined
        sees("Add another"); tapIcon("Add Smashburgers"); tap("By hand"); tap("Potato flour"); assertEquals(2, queue.size)
        tap("See all"); scrollTo("Oven fries"); tap("Bacon-wrapped chicken"); tap("Oven fries"); tap("Add bacon-wrapped chicken and oven fries")
        scrollTo("Bacon-wrapped chicken and oven fries"); assertEquals(3, queue.size)

        // Shopping
        tap("Groceries"); sees("left, about $")
        rule.onNode(hasSetTextAction()).performTextInput("2 lb onions"); rule.onNode(hasSetTextAction()).performImeAction()
        assertEquals("Onions" to "2 lb", list.last().let { it.name to it.note })
        rule.onNode(hasSetTextAction()).performTextInput("onions"); tapIcon("Add it to the list")
        sees("Onions is already on your list (2 lb)."); tap("Skip")
        val line = hasText("Tomatoes") and hasClickAction()
        rule.onNode(line).assertIsOff().performClick(); rule.onNode(line).assertIsOn()
        assertTrue(list.first { it.name == "Tomatoes" }.checked)
        tapIcon("Pick a store"); tap("Publix"); sees("Publix")
        scrollTo("Check you have"); rule.onNode(hasText("Check you have", substring = true) and hasClickAction()).performClick()
        scrollTo("Olive oil"); tapIcon("Buy Olive oil"); assertTrue(list.any { it.name == "Olive oil" })
        rule.runOnUiThread { list.filter { !it.checked }.forEach { app.groceries.setChecked(it, true) } }; rule.waitForIdle()
        scrollTo("You have everything.")

        // Cooking, with a timer that keeps running on the next step and on the Meals tab
        tap("Meals"); scrollTo("35 min, ready to cook")
        tap("Start cooking")
        sees("Get everything out"); tap("Start cooking")
        sees("1 of 8"); sees("Mix the spices in a small bowl"); tap("Done")
        sees("Brown the beef"); tapIcon("Start the timer, 5 min"); sees("Pause"); tap("Done")
        sees("Wait for the beef timer")
        tap("More detail"); tap("Show less")
        back(); sees("Next up"); sees("Keep cooking"); tap("Beef timer", hasText("Beef") and hasClickAction())
        sees("2 of 8"); tap("Pause"); sees("Resume"); assertFalse(app.timers.state.value.values.single().running)
        for (n in 3..8) { tap("Done"); sees("$n of 8") }

        // The last step finishes the meal: what was bought only for it goes, what is shared stays
        val before = list.size
        tap("Finish"); sees("Next up"); assertEquals(2, queue.size); assertTrue(app.timers.state.value.isEmpty())
        assertTrue(list.size < before); assertTrue(list.any { it.name == "Ground beef" })

        // Remove a meal, and look at Settings
        scrollTo("Smashburgers"); tap("Smashburgers", hasText("Smashburgers") and hasClickAction()); tap("Remove this meal"); assertEquals(1, queue.size)
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Settings")); tapIcon("Settings"); sees("Store mode")
        back(); sees("Next up")
    }
}
