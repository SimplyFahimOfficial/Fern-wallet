package com.ivy.uitests

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.legacy.Theme
import com.ivy.budgets.BudgetModal
import com.ivy.budgets.BudgetModalData
import com.ivy.legacy.IvyWalletPreview
import com.ivy.ui.R
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** INT-03: Save explains what is missing, focuses the first such field, and saves nothing until it is fixed. */
@RunWith(AndroidJUnit4::class)
class InlineValidationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = rule.activity.getString(id)

    private var created = 0

    private fun openBudgetEditor() = rule.setContent {
        IvyWalletPreview(Theme.LIGHT) {
            BudgetModal(
                modal = BudgetModalData(
                    budget = null,
                    baseCurrency = "USD",
                    categories = emptyList(),
                    accounts = emptyList(),
                    autoFocusKeyboard = false,
                ),
                onCreate = { created++ },
                onEdit = {},
                onDelete = {},
                dismiss = {},
            )
        }
    }

    @Test
    fun nothingIsSaidUntilSaveIsTapped() {
        openBudgetEditor()

        rule.onNodeWithText(text(R.string.form_error_name_required)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.save_enter_amount)).assertDoesNotExist()
    }

    @Test
    fun saveOnAnEmptyBudgetSaysWhatIsMissingAndFocusesTheName() {
        openBudgetEditor()

        rule.onNodeWithText(text(R.string.add)).performClick()

        rule.onNodeWithText(text(R.string.form_error_name_required)).assertExists()
        rule.onNodeWithText(text(R.string.save_enter_amount)).assertExists()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        created shouldBe 0
    }

    @Test
    fun aMessageGoesAwayAsSoonAsItsFieldIsFixedAndTheOtherStaysUntilSaved() {
        openBudgetEditor()
        rule.onNodeWithText(text(R.string.add)).performClick()

        rule.onNode(hasSetTextAction()).performTextInput("Food")

        rule.onNodeWithText(text(R.string.form_error_name_required)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.save_enter_amount)).assertExists()
        created shouldBe 0
    }
}
