package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.component.TransactionTypeSelector
import com.fernwallet.ui.dialog.FernConfirmDialog
import com.fernwallet.ui.sheet.FernSheet
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The shared sheet, the confirmation dialog and the inline transaction type selector on the JVM: a dismissal
 * runs once and only when the user committed to it, a confirmation runs once however often it is tapped, and
 * switching the type keeps what was entered.
 */
@RunWith(AndroidJUnit4::class)
class SheetDialogAndTypeTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun reset() {
        MotionPreferences.reduceMotion = false
    }

    @Test
    fun `a sheet shows its content and closes once on a tap outside`() {
        var shown by mutableStateOf(true)
        var dismissed = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) {
                    FernSheet(onDismissRequest = {
                        dismissed++
                        shown = false
                    }) {
                        Text("Sheet content", modifier = Modifier.testTag("sheet_content"))
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Sheet content").assertIsDisplayed()
        dismissed shouldBe 0

        // The top of the screen is the scrim, not the sheet (the dialog's window is the second root).
        rule.onAllNodes(isRoot())[1].performTouchInput { click(Offset(width / 2f, 4f)) }
        rule.waitForIdle()

        dismissed shouldBe 1
        rule.onNodeWithText("Sheet content").assertDoesNotExist()
    }

    @Test
    fun `a sheet keeps typed state while it stays open`() {
        var dismissed = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                FernSheet(onDismissRequest = { dismissed++ }) {
                    var count by remember { mutableStateOf(0) }
                    Column {
                        Text("Count $count", modifier = Modifier.testTag("count"))
                        Text("Add", modifier = Modifier.testTag("add").clickable { count++ })
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("add").performClick()
        rule.onNodeWithTag("add").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Count 2").assertIsDisplayed()
        dismissed shouldBe 0
    }

    private fun confirm(onConfirm: () -> Unit, onDismiss: () -> Unit) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                FernConfirmDialog(
                    title = "Delete card",
                    message = "This cannot be undone",
                    confirmLabel = "Delete",
                    dismissLabel = "Cancel",
                    destructive = true,
                    onConfirm = onConfirm,
                    onDismiss = onDismiss,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `confirming runs the action exactly once even when tapped repeatedly`() {
        var confirmed = 0
        var dismissed = 0
        confirm(onConfirm = { confirmed++ }, onDismiss = { dismissed++ })

        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()

        confirmed shouldBe 1
        dismissed shouldBe 0
    }

    @Test
    fun `cancelling never runs the confirmation`() {
        var confirmed = 0
        var dismissed = 0
        confirm(onConfirm = { confirmed++ }, onDismiss = { dismissed++ })

        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()

        confirmed shouldBe 0
        dismissed shouldBe 1
    }

    @Test
    fun `a tap outside the dialog dismisses without confirming`() {
        var confirmed = 0
        var dismissed = 0
        confirm(onConfirm = { confirmed++ }, onDismiss = { dismissed++ })

        rule.onAllNodes(isRoot())[1].performTouchInput { click(Offset(4f, 4f)) }
        rule.waitForIdle()

        confirmed shouldBe 0
        dismissed shouldBe 1
    }

    @Test
    fun `the type selector offers transfer only where the form supports it and selects with one tap`() {
        var type by mutableStateOf(TransactionType.EXPENSE)
        var withTransfer by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                TransactionTypeSelector(type = type, onSelect = { type = it }, includeTransfer = withTransfer)
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Expense").assertIsSelected()
        rule.onNodeWithText("Transfer").performClick()
        rule.waitForIdle()
        type shouldBe TransactionType.TRANSFER
        rule.onNodeWithText("Transfer").assertIsSelected()
        rule.onNodeWithText("Expense").assertIsNotSelected()

        // Planned payments have no transfer: the form never holds one there.
        rule.onNodeWithText("Expense").performClick()
        rule.waitForIdle()
        withTransfer = false
        rule.waitForIdle()
        rule.onNodeWithText("Transfer").assertDoesNotExist()
        rule.onNodeWithText("Income").performClick()
        rule.waitForIdle()
        type shouldBe TransactionType.INCOME
    }

    private var backDispatcher: OnBackPressedDispatcher? = null

    @Test
    fun `a cancelled back swipe leaves the sheet open and a committed one closes it once`() {
        var shown by mutableStateOf(true)
        var dismissed = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) {
                    FernSheet(onDismissRequest = {
                        dismissed++
                        shown = false
                    }) {
                        backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                        Text("Sheet content")
                    }
                }
            }
        }
        rule.waitForIdle()
        val dispatcher = checkNotNull(backDispatcher)

        rule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.6f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackCancelled()
        }
        rule.waitForIdle()
        dismissed shouldBe 0
        rule.onNodeWithText("Sheet content").assertIsDisplayed()

        rule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.6f, BackEventCompat.EDGE_LEFT))
            dispatcher.onBackPressed()
        }
        rule.waitForIdle()
        dismissed shouldBe 1
        rule.onNodeWithText("Sheet content").assertDoesNotExist()
    }
}
