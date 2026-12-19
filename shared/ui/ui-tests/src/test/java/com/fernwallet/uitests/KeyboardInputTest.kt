package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.wallet.ui.theme.modal.DeleteConfirmationModal
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** INT-07: Escape on a hardware keyboard closes the sheet the focus is in, like back does. */
@RunWith(AndroidJUnit4::class)
class KeyboardInputTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var dismissed = 0

    private fun open() = rule.setContent {
        // Buttons take focus only in keyboard mode, which is where a hardware Escape comes from.
        val inputMode = LocalInputModeManager.current
        SideEffect { inputMode.requestInputMode(InputMode.Keyboard) }
        FernWalletPreview(Theme.LIGHT) {
            DeleteConfirmationModal(
                title = "Type the name",
                description = "Delete Savings for good.",
                visible = true,
                enableDeletionButton = false,
                onAccountNameChange = {},
                dismiss = { dismissed++ },
                onDelete = {},
            )
        }
    }

    @Test
    fun escapeInAFieldOfASheetDismissesIt() {
        open()
        rule.onNode(hasSetTextAction()).performClick()

        rule.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Escape) }

        dismissed shouldBe 1
    }

    @Test
    fun escapeWithTheFocusOnAnActionButtonDismissesIt() {
        open()
        // The close button is in the actions row, a sibling of the sheet's content.
        val close = rule.onNodeWithTag("modal_close_button")
        close.performSemanticsAction(SemanticsActions.RequestFocus)
        close.assertIsFocused()

        close.performKeyInput { pressKey(Key.Escape) }

        dismissed shouldBe 1
    }

    @Test
    fun otherKeysDoNotDismiss() {
        open()
        rule.onNode(hasSetTextAction()).performClick()

        rule.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.A) }

        dismissed shouldBe 0
    }
}
