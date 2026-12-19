package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.SearchInput
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.BackButton
import com.fernwallet.wallet.ui.theme.components.CircleButtonFilled
import com.fernwallet.wallet.ui.theme.components.CloseButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertEquals

/**
 * PR-10 Part C, names and roles of the legacy icon buttons every secondary screen uses: a button role and a real
 * label (the default used to be the English word "icon"). Compose already extends their touch target to 48 dp for
 * hit testing, so no layout change is needed; that is asserted here so it stays true.
 */
@RunWith(AndroidJUnit4::class)
class CircleButtonAccessibilityTest {
    @get:Rule
    val rule = createComposeRule()

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun `back, close and filled circle buttons are 48 dp buttons with their label`() {
        var clicked = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                Column {
                    BackButton { clicked++ }
                    CloseButton { clicked++ }
                    CircleButtonFilled(
                        icon = R.drawable.ic_filter_xs,
                        contentDescription = "Filter",
                        onClick = { clicked++ },
                    )
                }
            }
        }

        listOf("Back", "Close", "Filter").forEach { label ->
            rule.onNodeWithContentDescription(label)
                .assert(isButton)
                .assertTouchWidthIsEqualTo(48.dp)
                .assertTouchHeightIsEqualTo(48.dp)
                .performClick()
        }
        assertEquals(3, clicked)
    }

    @Test
    fun `the search clear icon is a labelled button that clears`() {
        val query = mutableStateOf(TextFieldValue("rent"))
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                SearchInput(
                    searchQueryTextFieldValue = query.value,
                    hint = "Search",
                    focus = false,
                    onSetSearchQueryTextField = { query.value = it },
                )
            }
        }

        rule.onNodeWithContentDescription("Clear").assert(isButton).performClick()
        assertEquals("", query.value.text)
    }
}
