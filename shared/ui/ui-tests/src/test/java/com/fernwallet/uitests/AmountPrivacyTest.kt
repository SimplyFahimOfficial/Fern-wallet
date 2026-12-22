@file:Suppress("MaximumLineLength", "MaxLineLength", "MagicNumber", "FunctionNaming")

package com.fernwallet.uitests

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import com.fernwallet.accounts.CardsOutstandingTotal
import com.fernwallet.creditcards.ui.AmountLine
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.home.CashFlowInfo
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
import com.fernwallet.ui.amount.spokenMask
import com.fernwallet.ui.amount.withSpokenMask
import com.fernwallet.wallet.ui.theme.components.BalanceRow
import com.fernwallet.wallet.ui.theme.components.BalanceRowMini
import com.fernwallet.wallet.ui.theme.components.BufferBattery
import io.kotest.assertions.withClue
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

    @Test
    fun `one reveal shows every protected figure of its kind on every screen, and they hide together`() {
        lateinit var privacy: AmountPrivacy
        show(hideBalance = true, hideIncome = true) {
            privacy = LocalAmountPrivacy.current
            Column {
                // Two "screens" that each ask the shared state, as Home, Insights and the charts do.
                FernAmount("1,111.11", "EUR", TextStyle.Default, Color.Black, hidden = privacy.balanceHidden)
                FernAmount("2,222.22", "EUR", TextStyle.Default, Color.Black, hidden = privacy.balanceHidden)
                FernAmount("3,333.33", "EUR", TextStyle.Default, Color.Black, hidden = privacy.incomeHidden)
            }
        }
        assertShowsOnly(mask = true, "1,111", "2,222", "3,333")

        rule.runOnIdle { privacy.revealBalance() }
        rule.waitForIdle()
        val balanceOnly = everythingOnScreen()
        balanceOnly.contains("1,111.11") shouldBe true
        balanceOnly.contains("2,222.22") shouldBe true
        balanceOnly.contains("3,333") shouldBe false // income is a separate setting
        privacy.peekingBalance shouldBe true
        privacy.peekingIncome shouldBe false

        rule.runOnIdle { privacy.concealAll() }
        rule.waitForIdle()
        assertShowsOnly(mask = true, "1,111", "2,222", "3,333")
        privacy.peekingBalance shouldBe false
    }

    @Test
    fun `revealing something that is not hidden is not a peek`() {
        val privacy = AmountPrivacy(hideBalance = false, hideIncome = false)
        privacy.revealNet()
        privacy.peekingBalance shouldBe false
        privacy.peekingIncome shouldBe false
    }

    @Test
    fun `a sentence with a hidden amount is spoken without the dots`() {
        "Due on 15 Mar: ••••".withSpokenMask("Amount hidden") shouldBe "Due on 15 Mar: Amount hidden"
        "Due on 15 Mar".withSpokenMask("Amount hidden") shouldBe "Due on 15 Mar"
        show {
            Text("Overdue: ••••", Modifier.spokenMask("Overdue: ••••", "Amount hidden"))
        }
        rule.onNodeWithContentDescription("Overdue: Amount hidden", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a collapsed pie chart header shows the amount when it is tapped`() {
        lateinit var privacy: AmountPrivacy
        show(hideIncome = true) {
            privacy = LocalAmountPrivacy.current
            BalanceRowMini(
                currency = "EUR",
                balance = 3200.0,
                hiddenMode = privacy.incomeHidden,
                onReveal = privacy::revealIncome,
            )
        }
        everythingOnScreen().contains("3,200") shouldBe false

        rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        everythingOnScreen().contains("3,200") shouldBe true
    }

    @Test
    fun `the total all cards owe is hidden with the balances and shown by a tap`() {
        show(hideBalance = true) { CardsOutstandingTotal(total = 4321.0, currency = "EUR") }
        val hiddenScreen = everythingOnScreen()
        hiddenScreen.contains("4,321") shouldBe false
        hiddenScreen.contains("Amount hidden") shouldBe true

        rule.onNodeWithContentDescription("Amount hidden", useUnmergedTree = true).performClick()
        rule.waitForIdle()

        everythingOnScreen().contains("4,321") shouldBe true
    }

    @Test
    fun `a due date is not an amount and stays readable beside hidden amounts`() {
        show(hideBalance = true) {
            Column {
                AmountLine(label = "Due date", value = "15 Mar 2026", maskable = false)
                AmountLine(label = "Remaining due", value = "1,234.56 EUR")
            }
        }

        val all = everythingOnScreen()
        all.contains("15 Mar 2026") shouldBe true
        all.contains("1,234") shouldBe false
    }

    @OptIn(ExperimentalAnimationApi::class)
    @Test
    fun `Home figures that are counting up never show a digit once hidden, and appear at once when shown`() {
        var hidden by mutableStateOf(false)
        var income by mutableStateOf(3_200.0)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                CashFlowInfo(
                    currency = "EUR",
                    balance = 5_000.0,
                    monthlyIncome = income,
                    monthlyExpenses = 1_200.0,
                    hideBalance = hidden,
                    hideIncome = hidden,
                    onHiddenIncomeClick = {},
                    onOpenMoreMenu = {},
                    onBalanceClick = {},
                    onHiddenBalanceClick = {},
                )
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        everythingOnScreen().contains("3,200") shouldBe true

        // The income changes (a count-up starts) and, in the same moment, the amounts are hidden.
        rule.runOnIdle {
            income = 4_000.0
            hidden = true
        }
        rule.waitForIdle() // lets the write reach the composition; the clock stays where it is
        rule.mainClock.advanceTimeByFrame()
        val digits = Regex("""\d,?\d{3}|\d+\.\d\d""")
        repeat(40) {
            rule.mainClock.advanceTimeByFrame()
            // Expenses are not protected, so they stay; every other figure is a balance or income.
            val protected = everythingOnScreen().replace("1,200.00", "")
            withClue("frame $it: $protected") { digits.containsMatchIn(protected) shouldBe false }
        }

        rule.runOnIdle { hidden = false }
        rule.waitForIdle()
        rule.mainClock.advanceTimeByFrame()
        // Shown at its real value at once: it does not count up from the figure it had before.
        everythingOnScreen().contains("4,000") shouldBe true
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
