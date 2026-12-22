package com.fernwallet.home

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.ui.graphics.Color
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.wallet.ui.theme.expenseTextColor
import com.fernwallet.wallet.ui.theme.incomeTextColor
import com.fernwallet.ui.testing.PaparazziRenderTest
import com.fernwallet.ui.testing.SemanticTestPalette
import com.fernwallet.ui.testing.countPixels
import io.kotest.assertions.withClue
import io.kotest.matchers.ints.shouldBeGreaterThan
import org.junit.Test
import org.junit.runner.RunWith
import java.awt.image.BufferedImage

/** Home's income and expense cards follow the user's money colours. */
@RunWith(TestParameterInjector::class)
class HomeSemanticColorsTest(
    @param:TestParameter private val dark: Boolean,
) : PaparazziRenderTest() {

    @OptIn(ExperimentalAnimationApi::class)
    @Test
    fun `home income and expense cards use their own colours`() {
        val image = render {
            FernWalletPreview(if (dark) Theme.DARK else Theme.LIGHT, SemanticTestPalette.appearance) {
                CashFlowInfo(
                    currency = "USD",
                    balance = 1_000.0,
                    monthlyIncome = 100.0,
                    monthlyExpenses = 500.0,
                    hideBalance = false,
                    hideIncome = false,
                    onHiddenIncomeClick = {},
                    onOpenMoreMenu = {},
                    onBalanceClick = {},
                    onHiddenBalanceClick = {},
                )
            }
        }

        listOf(ColorToken.Income, ColorToken.Expense).forEach { token ->
            withClue(token) { image.countPixels(SemanticTestPalette[token]) shouldBeGreaterThan MinPixels }
        }
    }

    /** Renders the cash flow block and returns what was drawn, and the text colours the chip is expected to use. */
    @OptIn(ExperimentalAnimationApi::class)
    private fun cashFlow(income: Double, expenses: Double): Triple<BufferedImage, Color, Color> {
        var incomeText = Color.Unspecified
        var expenseText = Color.Unspecified
        val image = render {
            FernWalletPreview(if (dark) Theme.DARK else Theme.LIGHT, SemanticTestPalette.appearance) {
                incomeText = incomeTextColor()
                expenseText = expenseTextColor()
                CashFlowInfo(
                    currency = "USD",
                    balance = 1_000.0,
                    monthlyIncome = income,
                    monthlyExpenses = expenses,
                    hideBalance = false,
                    hideIncome = false,
                    onHiddenIncomeClick = {},
                    onOpenMoreMenu = {},
                    onBalanceClick = {},
                    onHiddenBalanceClick = {},
                )
            }
        }
        return Triple(image, incomeText, expenseText)
    }

    @Test
    fun `the cash flow chip is green when more came in and red when more went out, not grey`() {
        val (positive, incomeText, expenseText) = cashFlow(income = 500.0, expenses = 100.0)
        val (negative, _, _) = cashFlow(income = 100.0, expenses = 500.0)

        // The income and expense cards have the same shapes in both, so the difference is the chip.
        withClue("green chip") {
            (positive.countPixels(incomeText) - negative.countPixels(incomeText)) shouldBeGreaterThan ChipPixels
        }
        withClue("red chip") {
            (negative.countPixels(expenseText) - positive.countPixels(expenseText)) shouldBeGreaterThan ChipPixels
        }
    }

    private companion object {
        const val MinPixels = 200
        const val ChipPixels = 50
    }
}
