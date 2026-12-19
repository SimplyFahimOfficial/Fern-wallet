package com.fernwallet.uitests

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.ui.CenteredContentColumn
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** DSN-08 step 1: the app is a phone-width column on wide windows and the whole window on a phone. */
@RunWith(AndroidJUnit4::class)
class WideWindowTest {
    @get:Rule
    val rule = createComposeRule()

    private fun content() = rule.setContent {
        CenteredContentColumn { Box(Modifier.fillMaxSize().testTag("content")) }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun tabletLandscapeKeepsACenteredColumn() {
        content()

        rule.onNodeWithTag("content")
            .assertWidthIsEqualTo(600.dp)
            .assertHeightIsEqualTo(800.dp)
            .assertLeftPositionInRootIsEqualTo(340.dp)
    }

    @Test
    @Config(qualifiers = "w840dp-h1280dp")
    fun foldableOrTabletPortraitKeepsItToo() {
        content()

        rule.onNodeWithTag("content").assertWidthIsEqualTo(600.dp).assertLeftPositionInRootIsEqualTo(120.dp)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aPhoneUsesTheWholeWindow() {
        content()

        rule.onNodeWithTag("content").assertWidthIsEqualTo(411.dp).assertLeftPositionInRootIsEqualTo(0.dp)
    }
}
