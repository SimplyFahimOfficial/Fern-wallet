package com.fernwallet.uitests

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.home.HomeEvent
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h900dp-xhdpi")
class HomeHeaderHeightTest {
    @get:Rule
    val rule = createComposeRule()

    private var expanded by mutableStateOf(true)

    @Test
    fun `the collapsed header's balance can be tapped where it is drawn`() {
        val events = mutableListOf<HomeEvent>()
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) { HomeSampleUi(headerExpanded = false, onEvent = events::add) }
        }
        rule.waitForIdle()
        val balance = rule.onAllNodes(hasClickAction() and hasText("11,918.65", substring = true))
            .onFirst()

        balance.performTouchInput { click(Offset(centerX, 1f)) }
        balance.performTouchInput { click(Offset(centerX, height - 1f)) }

        events shouldBe listOf(HomeEvent.BalanceClick, HomeEvent.BalanceClick)
    }

    @Test
    fun `tapping the name asks for the other of light and dark`() {
        val events = mutableListOf<HomeEvent>()
        rule.setContent { FernWalletPreview(Theme.LIGHT) { HomeSampleUi(onEvent = events::add) } }

        rule.onNodeWithTag("home_greeting_text").performClick()

        events shouldBe listOf(HomeEvent.SetDarkMode(dark = true))
    }

    @Test
    fun `the faded greeting of a collapsed header offers nothing to tap`() {
        rule.setContent { FernWalletPreview(Theme.LIGHT) { HomeSampleUi(headerExpanded = false) } }

        rule.onAllNodes(hasClickAction() and hasTestTag("home_greeting_text")).assertCountEquals(0)
    }

    @Test
    fun `collapsing the header doesn't move the list under the finger`() {
        rule.setContent { FernWalletPreview(Theme.LIGHT) { HomeSampleUi(headerExpanded = expanded) } }
        fun listTop() = rule.onNodeWithTag("home_lazy_column").getUnclippedBoundsInRoot().top
        rule.waitForIdle()
        val atRest = listTop()
        fun amounts() = rule.onAllNodes(hasText("11,918.65", substring = true)).fetchSemanticsNodes().size
        val amountsAtRest = amounts()

        rule.mainClock.autoAdvance = false
        expanded = false
        repeat(60) {
            rule.mainClock.advanceTimeByFrame()
            listTop() shouldBe atRest
        }
        amounts() shouldBe amountsAtRest + 1 // it did collapse: the header now shows the balance too
    }
}
