package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.wallet.ui.theme.modal.LoanModal
import com.fernwallet.wallet.ui.theme.modal.LoanModalData
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import com.fernwallet.wallet.ui.theme.modal.edit.CategoryModal
import com.fernwallet.wallet.ui.theme.modal.edit.CategoryModalData
import io.kotest.matchers.floats.shouldBeGreaterThan
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * ICO-04: the picker's search through the screens that really open it, with real touches (not semantic clicks):
 * the category, loan and account editors. The editor under the picker has its own close and save row, which used to
 * be drawn above the picker's bottom edge, so the search bar could be neither tapped nor cleared.
 */
@RunWith(AndroidJUnit4::class)
class IconPickerEntryPointsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun inputIsEmpty() = SemanticsMatcher("the search field is empty") {
        it.config[SemanticsProperties.EditableText].text.isEmpty()
    }

    private fun open(content: @Composable BoxWithConstraintsScope.() -> Unit) {
        rule.setContent { FernWalletPreview(Theme.LIGHT, content = content) }
        rule.waitForIdle()
        tap("modal_item_icon")
        rule.onNodeWithText("Select an icon", useUnmergedTree = true).assertIsDisplayed()
    }

    /** Everything a user does with the search, by touch, from the editor that opened the picker. */
    private fun searchByTouch() {
        tap("icon_search_pill") // the button, bottom end
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertIsFocused()

        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).performTextInput("pizza")
        rule.waitForIdle()
        rule.onNodeWithTag("icon_search_results", useUnmergedTree = true).assertIsDisplayed()

        // The clear button sits on the bar's right end: a layer above the picker would swallow this touch.
        tap("icon_search_clear")
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assert(inputIsEmpty())

        // A tap in the middle of the bar puts the cursor in the field instead of hitting whatever is under it.
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).performTextInput("burger")
        rule.waitForIdle()
        val bar = rule.onNodeWithTag("icon_search_pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        // The bar is on the bottom edge, with nothing else drawn over it: the picker's own Save row is hidden.
        (root.bottom.value - bar.bottom.value) shouldBeGreaterThan -0.5f
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertDoesNotExist()

        tap("ic_vue_tabler_burger") // a result
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("choose_icon_save", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("ic_vue_tabler_burger", useUnmergedTree = true).assertDoesNotExist() // categories again

        tap("choose_icon_save") // reachable above the editor's own Save
        rule.onNodeWithText("Select an icon", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun `the category editor's picker search works by touch`() {
        open {
            CategoryModal(
                modal = CategoryModalData(category = null),
                onCreateCategory = {},
                onEditCategory = {},
                dismiss = {},
            )
        }
        searchByTouch()
    }

    @Test
    fun `the loan editor's picker search works by touch`() {
        open {
            LoanModal(
                modal = LoanModalData(loan = null, baseCurrency = "USD"),
                dateTime = Instant.parse("2025-03-14T12:00:00Z"),
                onSetDate = {},
                onSetTime = {},
                onCreateLoan = {},
                onEditLoan = { _, _ -> },
                dismiss = {},
            )
        }
        searchByTouch()
    }

    @Test
    fun `the account editor's picker search works by touch`() {
        open {
            AccountModal(
                modal = AccountModalData(account = null, baseCurrency = "USD", balance = 0.0),
                onCreateAccount = {},
                onEditAccount = { _, _ -> },
                dismiss = {},
            )
        }
        searchByTouch()
    }
}
