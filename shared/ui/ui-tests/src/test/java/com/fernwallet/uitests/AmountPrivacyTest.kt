@file:Suppress("MaximumLineLength", "MaxLineLength", "MagicNumber", "FunctionNaming")

package com.fernwallet.uitests

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextStyle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.balance.BalanceState
import com.fernwallet.balance.InsightsScreenForTest
import com.fernwallet.base.legacy.Theme
import com.fernwallet.creditcards.ui.AmountLine
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.domain.insights.CategoryComparison
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.domain.insights.TrendPoint
import com.fernwallet.domain.insights.TrendSeries
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.component.IncomeExpensesCards
import com.fernwallet.ui.amount.AmountPrivacy
import com.fernwallet.ui.amount.FernAmount
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.amount.ProvideAmountPrivacy
import com.fernwallet.wallet.ui.theme.components.BalanceRow
import com.fernwallet.wallet.ui.theme.components.BufferBattery
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

/**
 * "Hide balance" and "Hide income": one mask, nothing of a hidden amount on screen or in what a screen
 * reader reads, and the five-second peek.
 */
@RunWith(AndroidJUnit4::class)
class AmountPrivacyTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(hideBalance: Boolean = false, hideIncome: Boolean = false, content: @Composable () -> Unit) =
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) { ProvideAmountPrivacy(hideBalance, hideIncome, content) }
        }

    /** Everything a sighted user or a screen reader can get: text and descriptions, merged or not. */
    private fun everythingOnScreen(): String = rule
        .onAllNodes(SemanticsMatcher("any node") { true }, useUnmergedTree = true)
        .fetchSemanticsNodes()
        .joinToString("\n") { node ->
            val config = node.config
            val text = config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
            "$text|$description"
        }

    private fun assertShowsOnly(mask: Boolean, vararg amounts: String) {
        val all = everythingOnScreen()
        amounts.forEach { (all.contains(it)) shouldBe !mask }
        // A screen reader says "Amount hidden"; it is never asked to read the dots themselves.
        all.contains("Amount hidden") shouldBe mask
    }

    @Test
    fun `a hidden amount is four dots, and its digits are in neither the text nor the description`() {
        show(hideBalance = true) {
            val privacy = LocalAmountPrivacy.current
            FernAmount("1,234.56", "EUR", TextStyle.Default, Color.Black, hidden = privacy.balanceHidden)
        }

        assertShowsOnly(mask = true, "1,234", "56")
        rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("EUR", useUnmergedTree = true).assertExists() // the currency is not secret
    }

    @Test
    fun `nothing is hidden unless a setting asks for it`() {
        show {
            val privacy = LocalAmountPrivacy.current
            FernAmount("1,234.56", "EUR", TextStyle.Default, Color.Black, hidden = privacy.balanceHidden)
        }

        assertShowsOnly(mask = false, "1,234.56")
    }

    @Test
    fun `tapping a hidden amount shows it for five seconds, then hides it again`() {
        show(hideBalance = true) {
            val privacy = LocalAmountPrivacy.current
            FernAmount(
                "1,234.56",
                "EUR",
                TextStyle.Default,
                Color.Black,
                hidden = privacy.balanceHidden,
                onReveal = privacy::revealBalance,
            )
        }
        rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertShowsOnly(mask = false, "1,234.56")

        rule.mainClock.advanceTimeBy(4_900)
        assertShowsOnly(mask = false, "1,234.56")
        rule.mainClock.advanceTimeBy(300)
        rule.waitForIdle()
        assertShowsOnly(mask = true, "1,234")
    }

    @Test
    fun `a hidden amount offers a screen reader the action that shows it`() {
        show(hideBalance = true) {
            val privacy = LocalAmountPrivacy.current
            FernAmount(
                "1,234.56",
                "EUR",
                TextStyle.Default,
                Color.Black,
                hidden = privacy.balanceHidden,
                onReveal = privacy::revealBalance,
            )
        }

        val node = rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).fetchSemanticsNode()
        node.config[SemanticsActions.OnClick].label shouldBe "Show amount for 5 seconds"
    }

    @Test
    fun `changing a setting ends a peek at once`() {
        var hide by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                ProvideAmountPrivacy(hideBalance = hide, hideIncome = false) {
                    val privacy = LocalAmountPrivacy.current
                    FernAmount(
                        "1,234.56",
                        "EUR",
                        TextStyle.Default,
                        Color.Black,
                        hidden = privacy.balanceHidden,
                        onReveal = privacy::revealBalance,
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertShowsOnly(mask = false, "1,234.56")

        rule.runOnIdle { hide = false }
        rule.runOnIdle { hide = true }
        rule.waitForIdle()

        assertShowsOnly(mask = true, "1,234")
    }

    @Test
    fun `a value worked out from a hidden one is hidden with it`() {
        AmountPrivacy(hideBalance = true, hideIncome = false).netHidden shouldBe true
        AmountPrivacy(hideBalance = false, hideIncome = true).netHidden shouldBe true
        AmountPrivacy(hideBalance = false, hideIncome = false).netHidden shouldBe false

        val both = AmountPrivacy(hideBalance = true, hideIncome = true)
        both.revealBalance()
        both.balanceHidden shouldBe false
        both.netHidden shouldBe true // the income is still hidden
        both.revealNet()
        both.netHidden shouldBe false
    }

    @Test
    fun `the balance row shows the dots with Hide balance on`() {
        show {
            BalanceRow(currency = "EUR", balance = 1234.5, hiddenMode = true)
        }

        assertShowsOnly(mask = true, "1,234", "234.5")
    }

    @Test
    fun `the savings battery shows neither the amount left, nor the fill, nor whether the goal is exceeded`() {
        show {
            // Balance below the goal: shown, it would say "Buffer exceeded by 500".
            BufferBattery(buffer = 1_000.0, balance = 500.0, currency = "EUR", hidden = true)
        }

        val all = everythingOnScreen()
        all.contains("500") shouldBe false
        all.contains("exceeded") shouldBe false
        all.contains("Amount hidden") shouldBe true
        rule.onNodeWithText("Left to spend", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the income card is masked on its own, and a tap shows it instead of opening the chart`() {
        var chartsOpened = 0
        show(hideIncome = true) {
            IncomeExpensesCards(
                history = emptyList(),
                currency = "EUR",
                income = 3_200.0,
                expenses = 1_200.0,
                hasAddButtons = false,
                itemColor = Color.White,
                incomeHeaderCardClicked = { chartsOpened++ },
            )
        }
        val all = everythingOnScreen()
        all.contains("3,200") shouldBe false
        all.contains("1,200") shouldBe true // expenses are not protected

        rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        chartsOpened shouldBe 0
        everythingOnScreen().contains("3,200") shouldBe true

        rule.onNode(hasText("3,200", substring = true), useUnmergedTree = true).performClick()
        chartsOpened shouldBe 1
    }

    @Test
    fun `every figure on a credit card screen is a balance and follows Hide balance`() {
        show(hideBalance = true) {
            Column {
                AmountLine(label = "Outstanding", value = "4,321.00 EUR")
                AmountLine(label = "Limit", value = "9,000.00 EUR")
            }
        }

        val all = everythingOnScreen()
        all.contains("4,321") shouldBe false
        all.contains("9,000") shouldBe false
        all.contains("Outstanding") shouldBe true // the labels stay
    }

    // ---- The Insights screen: Hide income also covers what is worked out from income.

    private fun insights(): InsightsResult {
        fun bucket(i: Int) = MonthBucket(
            i,
            Instant.parse("2026-%02d-01T00:00:00Z".format(i + 7)),
            Instant.parse("2026-%02d-01T00:00:00Z".format(i + 8)),
        )
        val points = listOf(
            TrendPoint(bucket(0), BigDecimal(8000), BigDecimal(1500), BigDecimal(2900), BigDecimal(2300)),
            TrendPoint(bucket(1), BigDecimal(8600), BigDecimal(1400), BigDecimal(3100), BigDecimal(2500)),
            // assets 10,900, liabilities 1,100, income 3,200, expenses 1,200: cash flow 2,000.
            TrendPoint(bucket(2), BigDecimal(10900), BigDecimal(1100), BigDecimal(3200), BigDecimal(1200)),
        )
        return InsightsResult(
            baseCurrency = "EUR",
            series = TrendSeries(points, emptyList(), convertedAtCurrentRates = false),
            categories = CategoryComparison(emptyList(), periodsAveraged = 3, missingRates = emptyList()),
            netWorthAfterPlanned = BigDecimal(9500),
            plannedImpact = BigDecimal(-300),
            missingRates = emptyList(),
        )
    }

    @Test
    fun `with Hide income on, the trends screen shows no income and no cash flow, in text or for a screen reader`() {
        show(hideIncome = true) {
            InsightsScreenForTest(BalanceState(loading = false, insights = insights(), selected = 2))
        }
        val seen = StringBuilder(everythingOnScreen())
        // The screen is a lazy list: visit the cash flow chart and the month rows, which show the income.
        listOf(
            hasContentDescription("Income and expenses over 3 months", substring = true),
            hasContentDescription("Jul 26: net worth", substring = true),
        ).forEach { target ->
            rule.onNode(hasScrollAction()).performScrollToNode(target)
            seen.append(everythingOnScreen())
        }

        val all = seen.toString()
        all.contains("3,200") shouldBe false // this month's income
        all.contains("2,000") shouldBe false // income minus expenses
        all.contains("2,900") shouldBe false // the first month's income, in its row
        all.contains("9,800") shouldBe true // net worth is a balance, not income
        all.contains("1,200") shouldBe true // expenses are not protected
    }
}
