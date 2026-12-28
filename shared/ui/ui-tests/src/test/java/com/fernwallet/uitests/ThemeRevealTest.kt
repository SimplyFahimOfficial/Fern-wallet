package com.fernwallet.uitests

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.ui.LocalThemeReveal
import com.fernwallet.ui.ThemeReveal
import com.fernwallet.ui.ThemeRevealHost
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w200dp-h400dp-mdpi")
class ThemeRevealTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the new colours grow from the origin over the old ones`() {
        var colour by mutableStateOf(Color.White)
        lateinit var reveal: ThemeReveal
        rule.setContent {
            ThemeRevealHost(Modifier.testTag("host")) {
                reveal = LocalThemeReveal.current
                Box(Modifier.fillMaxSize().background(colour))
            }
        }
        // One picture per look: taking it advances the clock.
        fun picture() = rule.onNodeWithTag("host").captureToImage().toPixelMap()
        rule.waitForIdle()

        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { reveal.reveal(Offset.Zero) { colour = Color.Black } }
        picture() // draws the screen once, which the reveal waits for
        repeat(10) { rule.mainClock.advanceTimeByFrame() } // part of the way

        val midway = picture()
        midway[2, 2] shouldBe Color.Black // at the origin
        midway[197, 397] shouldBe Color.White // the far corner still shows the old picture

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        picture()[197, 397] shouldBe Color.Black
    }
}
