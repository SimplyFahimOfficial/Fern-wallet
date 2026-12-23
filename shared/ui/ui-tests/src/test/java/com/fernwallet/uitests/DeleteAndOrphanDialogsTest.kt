package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.R
import com.fernwallet.ui.transfers.OrphanTransfersDialog
import com.fernwallet.ui.transfers.OrphanTransfersSummary
import com.fernwallet.wallet.ui.theme.modal.DeleteConfirmationModal
import com.fernwallet.wallet.ui.theme.modal.DeleteModal
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * TST-03: the account delete modals and the orphan-transfer question as rendered composables. Paparazzi can't
 * draw dialog windows, so these assert behaviour: what is disabled until the user has answered, and that
 * dismissing changes nothing.
 */
@RunWith(AndroidJUnit4::class)
class DeleteAndOrphanDialogsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = rule.activity.getString(id)

    private fun orphanDialog(
        settled: Int,
        onConfirm: (Boolean) -> Unit = {},
        onDismiss: () -> Unit = {},
    ) = rule.setContent {
        OrphanTransfersDialog(
            title = "Delete account",
            message = "Transfers touch other accounts.",
            summary = OrphanTransfersSummary(
                settled = settled,
                planned = 0,
                stranded = 0,
                balanceChangesIfDeleted = persistentListOf(),
            ),
            confirmText = "Continue",
            dismissText = "Cancel",
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }

    @Test
    fun theTransferQuestionPreselectsNothingAndContinueWaitsForAnAnswer() {
        var answer: Boolean? = null
        orphanDialog(settled = 2, onConfirm = { answer = it })

        rule.onNodeWithText("Continue").assertIsNotEnabled()
        rule.onNodeWithText("Continue").performClick()
        answer shouldBe null

        rule.onNodeWithText(text(R.string.orphan_transfers_keep)).performClick()
        rule.onNodeWithText("Continue").assertIsEnabled().performClick()
        rule.waitForIdle() // the exit plays before the answer is given
        answer shouldBe true
    }

    @Test
    fun choosingToDeleteAnswersFalse() {
        var answer: Boolean? = null
        orphanDialog(settled = 1, onConfirm = { answer = it })

        rule.onNodeWithText(text(R.string.orphan_transfers_delete)).performClick()
        rule.onNodeWithText("Continue").performClick()
        rule.waitForIdle()
        answer shouldBe false
    }

    @Test
    fun withNothingToKeepThereIsNoChoiceAndContinueIsEnabled() {
        var answer: Boolean? = null
        orphanDialog(settled = 0, onConfirm = { answer = it })

        rule.onNodeWithText(text(R.string.orphan_transfers_keep)).assertDoesNotExist()
        rule.onNodeWithText("Continue").assertIsEnabled().performClick()
        rule.waitForIdle()
        answer shouldBe false
    }

    @Test
    fun dismissingAsksNothingAndConfirmsNothing() {
        var answer: Boolean? = null
        var dismissed = 0
        orphanDialog(settled = 2, onConfirm = { answer = it }, onDismiss = { dismissed++ })

        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        dismissed shouldBe 1
        answer shouldBe null
    }

    @Test
    fun theDeleteModalDoesNothingWhileItIsLoading() {
        var deleted = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                DeleteModal(
                    title = "Delete Savings?",
                    description = "This can't be undone.",
                    visible = true,
                    dismiss = {},
                    buttonText = "Remove it",
                    enabled = false,
                    onDelete = { deleted++ },
                )
            }
        }

        rule.onNodeWithText("Remove it").assertIsNotEnabled().performClick()
        deleted shouldBe 0
    }

    @Test
    fun theDeleteModalDeletesOnceWhenEnabled() {
        var deleted = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                DeleteModal(
                    title = "Delete Savings?",
                    description = "This can't be undone.",
                    visible = true,
                    dismiss = {},
                    buttonText = "Remove it",
                    onDelete = { deleted++ },
                )
            }
        }

        rule.onNodeWithText("Remove it").assertIsEnabled().performClick()
        deleted shouldBe 1
    }

    @Test
    fun theNameConfirmationFollowsTheEnableFlagAndReportsWhatIsTyped() {
        var enabled by mutableStateOf(false)
        var deleted = 0
        val typed = mutableListOf<String>()
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                DeleteConfirmationModal(
                    title = "Type the name",
                    description = "Delete Savings for good.",
                    visible = true,
                    enableDeletionButton = enabled,
                    onAccountNameChange = { typed += it },
                    dismiss = {},
                    buttonText = "Remove it",
                    onDelete = { deleted++ },
                )
            }
        }

        rule.onNodeWithText("Remove it").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("Savings")
        typed.last() shouldBe "Savings"

        enabled = true
        rule.waitForIdle()
        rule.onNodeWithText("Remove it").assertIsEnabled().performClick()
        deleted shouldBe 1
    }
}
