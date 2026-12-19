package com.fernwallet.uitests

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.ui.component.ignoreSwipesFromEdges
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * INT-05: a sideways swipe that starts in the system-gesture strip is left to the system, anywhere else it is a
 * row swipe, and a vertical or diagonal drag that starts in the strip still scrolls the list.
 *
 * The row sits in a scrolling list, 300 dp down, on a 400 px wide window with 40 px strips at both edges.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h800dp-mdpi")
class EdgeSwipeGuardTest {
    @get:Rule
    val rule = createComposeRule()

    private var edits = 0
    private var deletes = 0
    private var clicks = 0
    private var consumedMoves = 0
    private val scroll = ScrollHolder()

    private class ScrollHolder {
        var value: () -> Int = { 0 }
    }

    private fun list() = rule.setContent {
        val scrollState = rememberScrollState()
        scroll.value = { scrollState.value }
        val state = rememberSwipeToDismissBoxState(
            confirmValueChange = {
                when (it) {
                    SwipeToDismissBoxValue.StartToEnd -> edits++
                    SwipeToDismissBoxValue.EndToStart -> deletes++
                    SwipeToDismissBoxValue.Settled -> Unit
                }
                false
            },
        )
        Column(Modifier.height(600.dp).testTag("list").verticalScroll(scrollState)) {
            Box(Modifier.height(300.dp))
            SwipeToDismissBox(
                modifier = Modifier.ignoreSwipesFromEdges({ STRIP }, { STRIP }),
                state = state,
                backgroundContent = {},
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .testTag("row")
                        // Deeper than the guard, so on the way back up it sees what the guard consumed.
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.any { it.isConsumed }) consumedMoves++
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .clickable { clicks++ },
                )
            }
            Box(Modifier.height(2000.dp))
        }
    }

    // Coordinates are the list's: the row is at y 300 to 380.
    private fun drag(from: Offset, to: Offset) {
        rule.onNodeWithTag("list").performTouchInput { swipe(start = from, end = to, durationMillis = 200) }
        rule.waitForIdle()
    }

    @Test
    fun aRightwardSwipeFromTheLeftStripDoesNotEdit() {
        list()
        drag(Offset(10f, 340f), Offset(310f, 340f))
        edits shouldBe 0
        (consumedMoves > 0) shouldBe true
    }

    @Test
    fun aLeftwardSwipeFromTheRightStripDoesNotDelete() {
        list()
        drag(Offset(395f, 340f), Offset(95f, 340f))
        deletes shouldBe 0
    }

    @Test
    fun aSidewaysSwipeFromInsideTheRowEditsOrDeletes() {
        list()
        drag(Offset(80f, 340f), Offset(380f, 340f))
        (edits > 0) shouldBe true
        drag(Offset(320f, 340f), Offset(20f, 340f))
        (deletes > 0) shouldBe true
    }

    @Test
    fun aMostlySidewaysDiagonalFromTheStripIsStillNotARowSwipe() {
        list()
        drag(Offset(10f, 350f), Offset(310f, 310f))
        edits shouldBe 0
        deletes shouldBe 0
        (consumedMoves > 0) shouldBe true
    }

    @Test
    fun aVerticalDragFromTheStripScrollsTheListAndSwipesNothing() {
        list()
        drag(Offset(10f, 360f), Offset(10f, 100f))
        (scroll.value() > 0) shouldBe true
        edits shouldBe 0
        deletes shouldBe 0
        consumedMoves shouldBe 0
    }

    @Test
    fun aMostlyVerticalDiagonalFromTheStripScrollsToo() {
        list()
        drag(Offset(10f, 360f), Offset(60f, 100f))
        (scroll.value() > 0) shouldBe true
        edits shouldBe 0
        // Nothing of a scroll is consumed before the list sees it, however far sideways the finger drifts.
        consumedMoves shouldBe 0
    }

    @Test
    fun aVerticalDragFromInsideTheRowScrolls() {
        list()
        drag(Offset(200f, 360f), Offset(200f, 100f))
        (scroll.value() > 0) shouldBe true
        edits shouldBe 0
        deletes shouldBe 0
    }

    @Test
    fun aTapInEitherStripStillClicks() {
        list()
        rule.onNodeWithTag("list").performTouchInput { click(Offset(10f, 340f)) }
        rule.onNodeWithTag("list").performTouchInput { click(Offset(395f, 340f)) }
        rule.waitForIdle()
        clicks shouldBe 2
    }

    private companion object {
        const val STRIP = 40
    }
}
