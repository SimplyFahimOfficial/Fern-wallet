package com.ivy.uitests

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.legacy.Theme
import com.ivy.legacy.IvyWalletPreview
import com.ivy.wallet.ui.theme.modal.DeleteConfirmationModal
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
        IvyWalletPreview(Theme.LIGHT) {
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
    fun otherKeysDoNotDismiss() {
        open()
        rule.onNode(hasSetTextAction()).performClick()

        rule.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.A) }

        dismissed shouldBe 0
    }
}
