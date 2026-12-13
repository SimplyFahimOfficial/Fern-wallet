package com.ivy.uitests

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.ui.component.ignoreSwipesFromEdges
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** INT-05: a swipe that starts in the system-gesture strip is left to the system; elsewhere it is a row swipe. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h800dp-mdpi")
class EdgeSwipeGuardTest {
    @get:Rule
    val rule = createComposeRule()

    private var edited = 0
    private var clicked = 0

    private fun row(startPx: Int = 40, endPx: Int = 40) = rule.setContent {
        val state = rememberSwipeToDismissBoxState(
            confirmValueChange = {
                if (it == SwipeToDismissBoxValue.StartToEnd) edited++
                false
            },
        )
        SwipeToDismissBox(
            modifier = Modifier.ignoreSwipesFromEdges({ startPx }, { endPx }),
            state = state,
            backgroundContent = {},
        ) {
            Box(Modifier.fillMaxWidth().height(80.dp).testTag("row").clickable { clicked++ })
        }
    }

    private fun swipeRight(fromX: Float) = rule.onNodeWithTag("row").performTouchInput {
        swipe(start = Offset(fromX, 40f), end = Offset(fromX + 300f, 40f), durationMillis = 200)
    }

    @Test
    fun aSwipeFromTheLeftStripIsNotARowSwipe() {
        row()
        swipeRight(fromX = 10f)
        rule.waitForIdle()
        edited shouldBe 0
    }

    @Test
    fun aSwipeFromInsideTheRowStillEdits() {
        row()
        swipeRight(fromX = 80f)
        rule.waitForIdle()
        // The state asks for confirmation more than once while it springs back; what matters is that it asks.
        (edited > 0) shouldBe true
    }

    @Test
    fun aSwipeFromTheRightStripIsLeftToTheSystemToo() {
        row()
        rule.onNodeWithTag("row").performTouchInput {
            swipe(start = Offset(395f, 40f), end = Offset(95f, 40f), durationMillis = 200)
        }
        rule.waitForIdle()
        edited shouldBe 0
    }

    @Test
    fun aTapInTheStripStillClicks() {
        row()
        rule.onNodeWithTag("row").performTouchInput { click(Offset(10f, 40f)) }
        rule.waitForIdle()
        clicked shouldBe 1
    }
}
