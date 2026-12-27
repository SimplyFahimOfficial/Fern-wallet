package com.fernwallet.uitests

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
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
    fun `collapsing the header doesn't move the list under the finger`() {
        rule.setContent { FernWalletPreview(Theme.LIGHT) { HomeSampleUi(headerExpanded = expanded) } }
        fun listTop() = rule.onNodeWithTag("home_lazy_column").getUnclippedBoundsInRoot().top
        rule.waitForIdle()
        val atRest = listTop()

        rule.mainClock.autoAdvance = false
        expanded = false
        repeat(60) {
            rule.mainClock.advanceTimeByFrame()
            listTop() shouldBe atRest
        }
    }
}
