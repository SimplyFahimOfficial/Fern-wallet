package com.fernwallet.uitests

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.component.TransactionTypeSelector
import com.fernwallet.ui.dialog.FernAlertDialog
import com.fernwallet.ui.dialog.FernConfirmDialog
import com.fernwallet.ui.glass.touchSheen
import com.fernwallet.ui.search.rememberSearchExpansion
import com.fernwallet.ui.search.searchWidth
import com.fernwallet.ui.sheet.FernSheet
import com.fernwallet.wallet.ui.theme.modal.FernModal
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Review follow-ups of the sheet, dialog, type selector, search and card-touch components: one owner for a sheet's
 * exit, direct dragging, a dialog that is never left invisible, a body that scrolls above its buttons, an exit that
 * plays before a callback, and a selected type that never re-saves.
 */
@RunWith(AndroidJUnit4::class)
class SheetDialogRegressionTest {
    @get:Rule
    val rule = createComposeRule()

    @After
    fun reset() {
        MotionPreferences.reduceMotion = false
    }

    // ---- sheet: dragging and a single exit

    private fun showSheet(
        onDismiss: () -> Boolean,
        content: @androidx.compose.runtime.Composable ColumnScope.() -> Unit,
    ) {
        var shown by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) FernSheet(onDismissRequest = { if (onDismiss()) shown = false }, content = content)
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `pulling down a sheet that cannot scroll dismisses it once and leaves nothing behind`() {
        var dismissed = 0
        showSheet(onDismiss = {
            dismissed++
            true
        }) {
            Column(Modifier.testTag("body").height(200.dp)) { Text("Plain content") }
        }

        rule.onNodeWithTag("body", useUnmergedTree = true).performTouchInput { swipeDown() }
        rule.waitForIdle()

        dismissed shouldBe 1
        rule.onNodeWithText("Plain content").assertDoesNotExist()
    }

    @Test
    fun `a short pull on a sheet that cannot scroll springs back without dismissing`() {
        var dismissed = 0
        showSheet(onDismiss = {
            dismissed++
            true
        }) {
            Column(Modifier.testTag("body").height(200.dp)) { Text("Plain content") }
        }

        rule.onNodeWithTag("body", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, 12f))
            up()
        }
        rule.waitForIdle()

        dismissed shouldBe 0
        rule.onNodeWithText("Plain content").assertIsDisplayed()
    }

    @Test
    fun `a short fast flick down dismisses although the sheet moves with the finger`() {
        var dismissed = 0
        showSheet(onDismiss = {
            dismissed++
            true
        }) {
            Column(Modifier.testTag("body").height(200.dp)) { Text("Plain content") }
        }

        // 60 px in 60 ms: far short of the distance threshold, fast enough that its projected landing is past it.
        rule.onNodeWithTag("body", useUnmergedTree = true).performTouchInput {
            swipe(start = Offset(centerX, 20f), end = Offset(centerX, 80f), durationMillis = 60)
        }
        rule.waitForIdle()

        dismissed shouldBe 1
    }

    @Test
    fun `a quick pull that is held still before the finger lifts does not carry on as a flick`() {
        var dismissed = 0
        showSheet(onDismiss = {
            dismissed++
            true
        }) {
            Column(Modifier.testTag("body").height(200.dp)) { Text("Plain content") }
        }

        rule.onNodeWithTag("body", useUnmergedTree = true).performTouchInput {
            down(Offset(centerX, 20f))
            moveBy(Offset(0f, 60f), delayMillis = 60)
            advanceEventTime(600)
            up()
        }
        rule.waitForIdle()

        dismissed shouldBe 0
        rule.onNodeWithText("Plain content").assertIsDisplayed()
    }

    @Test
    fun `a pull that is cancelled after passing the threshold springs back and never dismisses`() {
        var dismissed = 0
        showSheet(onDismiss = {
            dismissed++
            true
        }) {
            Column(Modifier.testTag("body").height(200.dp)) { Text("Plain content") }
        }

        rule.onNodeWithTag("body", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, 400f))
            cancel()
        }
        rule.waitForIdle()

        dismissed shouldBe 0
        rule.onNodeWithText("Plain content").assertIsDisplayed()
    }

    @Test
    fun `a dismissed sheet that the caller keeps comes back and can be dismissed again`() {
        var dismissed = 0
        showSheet(onDismiss = {
            dismissed++
            false
        }) {
            Column(Modifier.testTag("body").height(200.dp)) { Text("Kept content") }
        }

        // Pulled away by a drag (the path that used to race the exit with its own animation)...
        rule.onNodeWithTag("body", useUnmergedTree = true).performTouchInput { swipeDown() }
        rule.waitForIdle()
        dismissed shouldBe 1
        rule.onNodeWithText("Kept content").assertIsDisplayed()

        // ...and it is a live sheet again, not an invisible window that swallows touches.
        rule.onAllNodes(isRoot())[1].performTouchInput { click(Offset(width / 2f, 4f)) }
        rule.waitForIdle()
        dismissed shouldBe 2
        rule.onNodeWithText("Kept content").assertIsDisplayed()
    }

    private fun showScrollingSheet(onDismiss: () -> Unit) = showSheet(
        onDismiss = {
            onDismiss()
            true
        },
    ) {
        Column(Modifier.testTag("list").height(300.dp).verticalScroll(rememberScrollState())) {
            repeat(40) { Text("Row $it", Modifier.height(48.dp)) }
        }
    }

    @Test
    fun `scrolling the content of a sheet up never moves or dismisses the sheet`() {
        var dismissed = 0
        showScrollingSheet { dismissed++ }

        rule.onNodeWithTag("list", useUnmergedTree = true).performTouchInput { swipeUp() }
        rule.waitForIdle()

        dismissed shouldBe 0
        rule.onNodeWithTag("list", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `content already at its top hands a pull down to the sheet through nested scrolling`() {
        var dismissed = 0
        showScrollingSheet { dismissed++ }

        rule.onNodeWithTag("list", useUnmergedTree = true).performTouchInput { swipeDown() }
        rule.waitForIdle()

        dismissed shouldBe 1
    }

    // ---- dialog: exit before the callback, recovery, overflow

    private fun alert(
        onDismiss: () -> Unit = {},
        confirm: (com.fernwallet.ui.dialog.DialogCloser) -> Unit,
    ) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                FernAlertDialog(
                    onDismissRequest = onDismiss,
                    title = { Text("Title") },
                    text = { Text("Body") },
                    confirmButton = { TextButton(onClick = { confirm(this) }) { Text("Do it") } },
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun `a dialog button runs its action at the tap, before any animation, and only once`() {
        var ran = 0
        alert(confirm = { closer -> closer.close { ran++ } })

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Do it").performClick()
        ran shouldBe 1 // no frame has run: the action never waits for the exit
        rule.onNodeWithText("Do it").performClick()
        rule.mainClock.advanceTimeByFrame()
        ran shouldBe 1

        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        ran shouldBe 1
    }

    @Test
    fun `a confirmed action is not lost when the dialog leaves the composition at once`() {
        var ran = 0
        var shown by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) {
                    FernConfirmDialog(
                        title = "Delete",
                        message = "Gone for good",
                        confirmLabel = "Delete it",
                        dismissLabel = "Keep",
                        destructive = true,
                        onConfirm = {
                            ran++
                            shown = false // the caller removes the dialog in the same breath
                        },
                        onDismiss = { shown = false },
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Delete it").performClick()
        rule.waitForIdle()

        ran shouldBe 1
        rule.onNodeWithText("Delete it").assertDoesNotExist()
    }

    @Test
    fun `a dismissal is reported once even when the dialog leaves while its exit plays`() {
        var dismissed = 0
        var shown by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) {
                    FernConfirmDialog(
                        title = "Delete",
                        message = "Gone for good",
                        confirmLabel = "Delete it",
                        dismissLabel = "Keep",
                        onConfirm = {},
                        onDismiss = { dismissed++ },
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Keep").performClick()
        rule.mainClock.advanceTimeByFrame()
        dismissed shouldBe 0 // the exit is playing
        shown = false // the screen is left (or the device rotates) before it ends
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        dismissed shouldBe 1
    }

    @Test
    fun `a dialog the caller keeps after a button comes back and works again`() {
        var ran = 0
        var dismissed = 0
        alert(onDismiss = { dismissed++ }, confirm = { closer -> closer.close { ran++ } })

        rule.onNodeWithText("Do it").performClick()
        rule.waitForIdle()
        ran shouldBe 1
        rule.onNodeWithText("Do it").assertIsDisplayed()

        // Not an invisible blocker: its button and its scrim answer again.
        rule.onNodeWithText("Do it").performClick()
        rule.waitForIdle()
        ran shouldBe 2
        rule.onAllNodes(isRoot())[1].performTouchInput { click(Offset(4f, 4f)) }
        rule.waitForIdle()
        dismissed shouldBe 1
    }

    @Test
    fun `a confirmation stays spent even when the caller keeps the dialog`() {
        var confirmed = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                FernConfirmDialog(
                    title = "Delete",
                    message = "Gone for good",
                    confirmLabel = "Delete it",
                    dismissLabel = "Keep",
                    destructive = true,
                    onConfirm = { confirmed++ },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Delete it").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete it").performClick()
        rule.waitForIdle()

        confirmed shouldBe 1
    }

    @Test
    fun `a long message at a large font scrolls above the buttons instead of running under them`() {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FernWalletPreview(Theme.LIGHT) {
                    FernConfirmDialog(
                        title = "Delete card",
                        message = "START " + "This cannot be undone and every word of it matters. ".repeat(40) + "END",
                        confirmLabel = "Delete",
                        dismissLabel = "Cancel",
                        onConfirm = {},
                        onDismiss = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Delete").assertIsDisplayed()
        val buttonTop = rule.onNodeWithText("Delete").getBoundsInRoot().top
        // The body is a scroll viewport that ends above the buttons, and the message is taller than it.
        val viewport = rule.onNode(hasScrollAction(), useUnmergedTree = true).getBoundsInRoot()
        (viewport.bottom <= buttonTop) shouldBe true
        // The message is taller than that viewport (there is more to scroll to), and its end can be reached.
        val range = rule.onNode(hasScrollAction(), useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
        (range.maxValue() > 0f) shouldBe true
        val message = rule.onNodeWithText("START", substring = true, useUnmergedTree = true)
        message.performScrollTo()
    }

    // ---- type selector: the selected option is never "selected" again

    @Test
    fun `choosing the selected type again does nothing from touch, keyboard or accessibility`() {
        val picked = mutableListOf<TransactionType>()
        var type by mutableStateOf(TransactionType.EXPENSE)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                TransactionTypeSelector(
                    type = type,
                    onSelect = {
                        picked += it
                        type = it
                    },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Expense").performClick()
        rule.onNodeWithText("Expense").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText("Expense").requestFocus()
        rule.onNodeWithText("Expense").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        picked shouldBe emptyList()

        // A different type still selects, by each of the three paths.
        rule.onNodeWithText("Income").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        picked shouldBe listOf(TransactionType.INCOME)
        rule.onNodeWithText("Transfer").requestFocus()
        rule.onNodeWithText("Transfer").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        picked shouldBe listOf(TransactionType.INCOME, TransactionType.TRANSFER)
    }

    // ---- search layout

    // The node's own size, not its visible part: a scrolled-away field is still that wide.
    private fun widthOf(tag: String) =
        with(rule.density) { rule.onNodeWithTag(tag).fetchSemanticsNode().size.width.toDp().value }

    @Test
    fun `the search field is its icon at zero, the offered width at one and between by progress`() {
        var progress by mutableStateOf(0f)
        rule.setContent {
            Box(Modifier.width(300.dp)) {
                Box(Modifier.searchWidth({ progress }).height(48.dp).testTag("field"))
            }
        }
        rule.waitForIdle()
        widthOf("field") shouldBe (48f plusOrMinus 1f)

        progress = 1f
        rule.waitForIdle()
        widthOf("field") shouldBe (300f plusOrMinus 1f)

        progress = 0.5f
        rule.waitForIdle()
        widthOf("field") shouldBe (174f plusOrMinus 1f)

        // Progress outside 0..1 is clamped, never a negative or oversized width.
        progress = -3f
        rule.waitForIdle()
        widthOf("field") shouldBe (48f plusOrMinus 1f)
        progress = 7f
        rule.waitForIdle()
        widthOf("field") shouldBe (300f plusOrMinus 1f)
    }

    @Test
    fun `a search narrower than its icon never grows past what it is offered`() {
        rule.setContent {
            Box(Modifier.width(30.dp)) { Box(Modifier.searchWidth({ 0f }).height(48.dp).testTag("field")) }
        }
        rule.waitForIdle()
        widthOf("field") shouldBe (30f plusOrMinus 1f)
    }

    @Test
    fun `with no bound on its width the search falls back to the minimum it was given`() {
        var progress by mutableStateOf(1f)
        rule.setContent {
            Row(Modifier.width(100.dp).horizontalScroll(rememberScrollState())) {
                Box(Modifier.widthIn(min = 200.dp).searchWidth({ progress }).height(48.dp).testTag("field"))
            }
        }
        rule.waitForIdle()
        widthOf("field") shouldBe (200f plusOrMinus 1f)
        progress = 0f
        rule.waitForIdle()
        widthOf("field") shouldBe (48f plusOrMinus 1f)
    }

    @Test
    fun `the search expansion is open at once without animations and closes when asked`() {
        MotionPreferences.reduceMotion = true
        var expanded by mutableStateOf(true)
        var value = -1f
        rule.setContent { value = rememberSearchExpansion(expanded).value }
        rule.waitForIdle()
        value shouldBe 1f
        expanded = false
        rule.waitForIdle()
        value shouldBe (0f plusOrMinus 0.01f)
    }

    // ---- card touch

    private fun brightness(): Int {
        val bitmap = rule.onNodeWithTag("card").captureToImage().asAndroidBitmap()
        return android.graphics.Color.red(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
    }

    @Test
    fun `the card highlight follows the finger at once and a quick tap leaves no trail`() {
        val source = MutableInteractionSource()
        rule.setContent {
            Box(Modifier.size(100.dp).background(Color.Black).touchSheen(source).testTag("card"))
        }
        rule.waitForIdle()
        brightness() shouldBe 0

        rule.mainClock.autoAdvance = false
        val press = PressInteraction.Press(Offset(50f, 50f))
        source.tryEmit(press)
        rule.mainClock.advanceTimeBy(600)
        val held = brightness()
        (held > 10) shouldBe true // the highlight shows while pressed

        source.tryEmit(PressInteraction.Release(press))
        rule.mainClock.advanceTimeBy(600)
        (brightness() < held / 4) shouldBe true // and fades away after the release

        // A press released in the same frame must not play its whole fade-in first.
        val quick = PressInteraction.Press(Offset(50f, 50f))
        source.tryEmit(quick)
        source.tryEmit(PressInteraction.Release(quick))
        rule.mainClock.advanceTimeBy(100)
        (brightness() < held / 2) shouldBe true
    }

    @Test
    fun `a hover or focus event during the release fade does not leave the highlight on`() {
        val source = MutableInteractionSource()
        rule.setContent {
            Box(Modifier.size(100.dp).background(Color.Black).touchSheen(source).testTag("card"))
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        val press = PressInteraction.Press(Offset(50f, 50f))
        source.tryEmit(press)
        rule.mainClock.advanceTimeBy(600)
        val held = brightness()
        source.tryEmit(PressInteraction.Release(press))
        rule.mainClock.advanceTimeBy(50)
        source.tryEmit(HoverInteraction.Enter())
        source.tryEmit(FocusInteraction.Focus())
        rule.mainClock.advanceTimeBy(800)

        (brightness() < held / 4) shouldBe true
    }

    // ---- the legacy modal shares the sheet's drag

    @Test
    fun `a legacy modal without a scroll state is pulled down by its own surface`() {
        var dismissed = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                Box {
                    FernModal(
                        id = null,
                        visible = true,
                        dismiss = { dismissed++ },
                        PrimaryAction = {},
                        scrollState = null,
                    ) {
                        Column(Modifier.testTag("modal_body").height(200.dp)) { Text("Picker") }
                    }
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag("modal_body", useUnmergedTree = true).performTouchInput { swipeDown() }
        rule.waitForIdle()

        dismissed shouldBe 1
    }

    // ---- predictive back

    private var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null

    private fun backEvent(progress: Float) =
        androidx.activity.BackEventCompat(0f, 0f, progress, androidx.activity.BackEventCompat.EDGE_LEFT)

    @Test
    fun `a back swipe started while the sheet still springs back from the last one takes it over and can commit`() {
        var dismissed = 0
        var shown by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) {
                    FernSheet(
                        onDismissRequest = {
                            dismissed++
                            shown = false
                        },
                    ) {
                        backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
                            ?.onBackPressedDispatcher
                        Text("Sheet content")
                    }
                }
            }
        }
        rule.waitForIdle()
        val dispatcher = checkNotNull(backDispatcher)

        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(backEvent(0f))
            dispatcher.dispatchOnBackProgressed(backEvent(0.7f))
            dispatcher.dispatchOnBackCancelled()
        }
        rule.mainClock.advanceTimeByFrame()
        // Mid spring-back, a new swipe begins and is followed at once, not queued behind the return.
        rule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(backEvent(0f))
            dispatcher.dispatchOnBackProgressed(backEvent(0.4f))
        }
        rule.mainClock.advanceTimeByFrame()
        dismissed shouldBe 0
        rule.runOnUiThread { dispatcher.onBackPressed() }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        dismissed shouldBe 1
        rule.onNodeWithText("Sheet content").assertDoesNotExist()
    }

    @Test
    fun `a dismissal by the sheet is reported once even when it leaves while the exit plays`() {
        var dismissed = 0
        var shown by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) FernSheet(onDismissRequest = { dismissed++ }) { Text("Sheet content") }
            }
        }
        rule.waitForIdle()

        rule.mainClock.autoAdvance = false
        rule.onAllNodes(isRoot())[1].performTouchInput { click(Offset(width / 2f, 4f)) }
        rule.mainClock.advanceTimeByFrame()
        dismissed shouldBe 0
        shown = false
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        dismissed shouldBe 1
    }

    // ---- right-to-left and reduced motion

    @Test
    fun `in a right-to-left layout the type selector still selects the option that is tapped`() {
        var type by mutableStateOf(TransactionType.EXPENSE)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TransactionTypeSelector(type = type, onSelect = { type = it })
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Income").performClick()
        rule.waitForIdle()
        type shouldBe TransactionType.INCOME
        rule.onNodeWithText("Transfer").performClick()
        rule.waitForIdle()
        type shouldBe TransactionType.TRANSFER
    }

    @Test
    fun `with animations removed a confirmation and a dismissal still complete once`() {
        MotionPreferences.reduceMotion = true
        var confirmed = 0
        var dismissed = 0
        var shown by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (shown) {
                    FernConfirmDialog(
                        title = "Delete",
                        message = "Gone for good",
                        confirmLabel = "Delete it",
                        dismissLabel = "Keep",
                        onConfirm = { confirmed++ },
                        onDismiss = {
                            dismissed++
                            shown = false
                        },
                    )
                }
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Keep").performClick()
        rule.waitForIdle()

        confirmed shouldBe 0
        dismissed shouldBe 1
        rule.onNodeWithText("Keep").assertDoesNotExist()
    }
}
