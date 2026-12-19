package com.fernwallet.uitests

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.design.system.FernMaterial3Theme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.R
import com.fernwallet.ui.component.FernBottomAction
import com.fernwallet.ui.component.FernEmptyState
import com.fernwallet.ui.component.FernTopBar
import com.fernwallet.ui.component.FernTransactionRow
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Large-font regression tests for the shared components, measured instead of looked at (the goldens do that):
 * at 150% and 200% font size no text runs out of its box, amounts are never cut, a row puts its amount under
 * its text, and a button stays at least as tall as a touch target.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class LargeFontLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(fontScale: Float, content: @Composable () -> Unit) = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            FernMaterial3Theme(dark = false, isTrueBlack = false) { Column { content() } }
        }
    }

    /** True when any line ends in an ellipsis: some of the text is not shown. */
    private fun TextLayoutResult.cutOff(): Boolean = (0 until lineCount).any { isLineEllipsized(it) }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first()
    }

    /** The amount and its currency are both drawn whole: one line, nothing cut, nothing shrunk away. */
    private fun assertAmountWhole(amountText: String, currencyText: String) {
        listOf(rule.onNodeWithText(amountText), rule.onNodeWithText(currencyText)).forEach { node ->
            val layout = node.layout()
            withClue("${layout.layoutInput.text}: node ${layout.size.width} px, text ${layout.getLineRight(0)} px") {
                // A clipped text is laid out wider than the box it is drawn in; an ellipsis is not the only way to cut.
                (layout.getLineRight(0) <= layout.size.width + 1.5f) shouldBe true // 1.5 px: rounding
                layout.cutOff() shouldBe false
            }
        }
    }

    @Composable
    private fun SampleRow(amount: String = "1,234,567.89", currency: String = "USD") {
        val palette = FernTheme.palette
        FernTransactionRow(
            title = AnnotatedString("A very long title that goes on and on until there is no room left for it"),
            secondary = "Everyday · Food",
            amount = amount,
            currency = currency,
            amountColor = palette[ColorToken.Expense],
            leading = { Box(Modifier.size(24.dp)) },
        )
    }

    private fun assertAmountUnderTheText(fontScale: Float) {
        show(fontScale) { SampleRow() }

        val secondary = rule.onNodeWithText("Everyday · Food").getBoundsInRoot()
        val amountNode = rule.onNodeWithText("1,234,567.89")
        (amountNode.getBoundsInRoot().top >= secondary.bottom) shouldBe true
        amountNode.layout().lineCount shouldBe 1
        assertAmountWhole("1,234,567.89", "USD")
        // The title wraps to at most two lines and ends in an ellipsis rather than pushing anything out.
        (rule.onNodeWithText("A very long", substring = true).layout().lineCount <= 2) shouldBe true
    }

    @Test
    fun `at normal size a row has its amount beside the title`() {
        show(1f) { SampleRow() }

        val title = rule.onNodeWithText("A very long", substring = true).getBoundsInRoot()
        val amount = rule.onNodeWithText("1,234,567.89").getBoundsInRoot()
        (amount.left >= title.right) shouldBe true
    }

    @Test
    fun `at 150 percent a row puts its amount under the text and does not cut it`() = assertAmountUnderTheText(1.5f)

    @Test
    fun `at 200 percent a row puts its amount under the text and does not cut it`() = assertAmountUnderTheText(2f)

    @Test
    fun `a crypto amount with nine decimals keeps all its digits and its currency at 200 percent`() {
        val amount = "123,456,789,012.123456789"
        show(2f) { SampleRow(amount = amount, currency = "BTC") }

        assertAmountWhole(amount, "BTC")
        // the digits themselves are never dropped or replaced
        rule.onNodeWithText(amount).assertExists()
    }

    @Test
    fun `a wide amount at normal size moves under the text instead of squeezing the title`() {
        val amount = "12,345,678,901.123456789"
        show(1f) { SampleRow(amount = amount, currency = "BTC") }

        val secondary = rule.onNodeWithText("Everyday · Food").getBoundsInRoot()
        (rule.onNodeWithText(amount).getBoundsInRoot().top >= secondary.bottom) shouldBe true
        assertAmountWhole(amount, "BTC")
    }

    @Test
    fun `a bottom action stays a touch target and its label fits at 200 percent`() {
        show(2f) { FernBottomAction(text = "I accept and agree", onClick = {}) }

        val label = rule.onNodeWithText("I accept and agree")
        label.layout().cutOff() shouldBe false
        val button = rule.onNode(hasClickAction()).getBoundsInRoot()
        ((button.bottom - button.top) >= 48.dp) shouldBe true
    }

    @Test
    fun `a long top bar title stays on one line with an ellipsis at 200 percent`() {
        show(2f) { FernTopBar(title = "A screen title that is far too long for one line", onBack = {}) }

        val title = rule.onNodeWithText("A screen title", substring = true).layout()
        title.lineCount shouldBe 1
        title.cutOff() shouldBe true // too long for one line: it ends in an ellipsis, it does not wrap or overlap
    }

    @Test
    fun `an empty state wraps its sentences instead of cutting them at 200 percent`() {
        show(2f) {
            FernEmptyState(
                icon = R.drawable.ic_notransactions,
                title = "No transactions this month",
                body = "Add your first transaction with the plus button, or change the period.",
                topSpace = 8.dp,
                bottomSpace = 8.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        rule.onNodeWithText("No transactions", substring = true).layout().cutOff() shouldBe false
        rule.onNodeWithText("Add your first", substring = true).layout().cutOff() shouldBe false
    }
}
