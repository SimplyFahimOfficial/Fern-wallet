package com.fernwallet.uitests

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.home.HomeEvent
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import io.kotest.matchers.shouldBe
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Swipe to delete, Undo and a failed delete, with real swipes on Home's real list. The stand-in for the ViewModel
 * is the `deleted` set: a delete adds the transaction's id (or does nothing, to play a failure) and Undo removes it
 * again.
 *
 * What broke: a lazy list keeps the saved state of a row that left it, by its key. Undo brings the same key back, and
 * the swipe state came back with it, in the swiped-away position: an empty gap where the card had been.
 */
@RunWith(AndroidJUnit4::class)
class SwipeDeleteUndoTest {
    @get:Rule
    val rule = createComposeRule()

    private var deleted by mutableStateOf(emptySet<UUID>())
    private val events = mutableListOf<UUID>()
    private var deleteWorks = true

    private val groceries = UUID(2L, 1L)

    private fun home() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                HomeSampleUi(
                    deleted = deleted,
                    onEvent = { event ->
                        if (event is HomeEvent.DeleteTransaction) {
                            events += event.transaction.id
                            if (deleteWorks) deleted = deleted + event.transaction.id
                        }
                    },
                )
            }
        }
        rule.waitForIdle()
        // The sample's first rows start below the fold of the small test window: bring them into view.
        rule.onNodeWithTag("home_lazy_column").performScrollToNode(hasText("Groceries", substring = true))
        rule.waitForIdle()
    }

    private fun card(title: String): SemanticsNodeInteraction {
        val titled = hasAnyDescendant(hasText(title, substring = true))
        return rule.onNode(hasTestTag("swipeable_transaction") and titled)
    }

    private fun bounds(title: String): DpRect = card(title).getUnclippedBoundsInRoot()

    private fun swipeAway(title: String) {
        card(title).performTouchInput { swipeLeft(startX = right - 2f, endX = left + 2f) }
        rule.waitForIdle()
    }

    private fun undo() {
        rule.runOnUiThread { deleted = emptySet() }
        rule.waitForIdle()
    }

    @Test
    fun `swiping a card away deletes that transaction once`() {
        home()
        swipeAway("Groceries")
        events shouldBe listOf(groceries)
        rule.onAllNodesWithText("Groceries").assertCountEquals(0)
        rule.onNodeWithText("Coffee").assertIsDisplayed()
    }

    @Test
    fun `Undo brings the whole card back in its place, ready to be swiped again, three times over`() {
        home()
        val original = bounds("Groceries")
        repeat(3) { round ->
            swipeAway("Groceries")
            rule.onAllNodesWithText("Groceries").assertCountEquals(0)
            undo()
            card("Groceries").assertIsDisplayed()
            // The card, not a gap: its title and its amount are on screen, at the place it had.
            rule.onNodeWithText("Groceries").assertIsDisplayed()
            bounds("Groceries") shouldBe original
            rule.onAllNodesWithText("Groceries").assertCountEquals(1)
            events.size shouldBe round + 1
        }
        events.distinct() shouldBe listOf(groceries)
    }

    @Test
    fun `Undo straight after the swipe, before anything settled, still restores the card`() {
        home()
        val original = bounds("Groceries")
        card("Groceries").performTouchInput { swipeLeft(startX = right - 2f, endX = left + 2f) }
        // No waiting: the list changes twice within the same frames.
        rule.runOnUiThread { deleted = emptySet() }
        rule.waitForIdle()
        card("Groceries").assertIsDisplayed()
        bounds("Groceries") shouldBe original
        rule.onAllNodesWithText("Groceries").assertCountEquals(1)
    }

    @Test
    fun `a delete that fails leaves the card in place and it can be swiped again`() {
        deleteWorks = false
        home()
        val original = bounds("Groceries")
        swipeAway("Groceries")
        events.size shouldBe 1
        // The row never left the list: after the settle time the card comes back instead of leaving a gap.
        // Frame by frame, so the list recomposes between the card starting back and arriving.
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(com.fernwallet.legacy.ui.component.transaction.DeleteSettleMillis + 20)
        repeat(60) { rule.mainClock.advanceTimeByFrame() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        card("Groceries").assertIsDisplayed()
        bounds("Groceries") shouldBe original
        deleteWorks = true
        swipeAway("Groceries")
        events.size shouldBe 2
        rule.onAllNodesWithText("Groceries").assertCountEquals(0)
    }

    @Test
    fun `swiping right edits and springs back without deleting`() {
        home()
        card("Groceries").performTouchInput { swipeRight(startX = left + 2f, endX = right - 2f) }
        rule.waitForIdle()
        // Editing opens the editor (a screen of its own); nothing is deleted.
        events shouldBe emptyList()
    }

    @Test
    fun `a screen reader's delete action right after a swipe does not delete twice`() {
        home()
        val node = card("Groceries").fetchSemanticsNode()
        val action = node.config[SemanticsActions.CustomActions].first { it.label == "Delete" }
        card("Groceries").performTouchInput { swipeLeft(startX = right - 2f, endX = left + 2f) }
        rule.runOnUiThread { action.action() }
        rule.waitForIdle()
        events shouldBe listOf(groceries)
    }

    @Test
    fun `scrolling after a delete and an Undo leaves no duplicate and no gap`() {
        home()
        swipeAway("Groceries")
        undo()
        rule.onAllNodesWithTag("home_lazy_column").assertCountEquals(1)
        rule.onNodeWithText("Coffee").performTouchInput { swipeUp() }
        rule.waitForIdle()
        rule.onNodeWithText("Coffee").performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onAllNodesWithText("Groceries").assertCountEquals(1)
        rule.onAllNodesWithText("Coffee").assertCountEquals(1)
        card("Groceries").assertIsDisplayed()
    }

    @Test
    fun `the card carries no leftover swipe offset after Undo`() {
        home()
        swipeAway("Groceries")
        undo()
        // A card at rest has the same left edge as one never swiped.
        bounds("Groceries").left shouldBe bounds("Coffee").left
    }
}
