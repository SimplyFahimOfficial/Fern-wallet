package com.fernwallet.uitests

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.budgets.BudgetHistory
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.domain.budget.BudgetPeriod
import com.fernwallet.domain.budget.BudgetResult
import com.fernwallet.legacy.FernWalletPreview
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

/** NEW-08: the history of a budget is hidden until asked for, and each past period reads as one sentence. */
@RunWith(AndroidJUnit4::class)
class BudgetHistoryTest {
    @get:Rule
    val rule = createComposeRule()

    private fun result(spent: Int, from: String, to: String) = BudgetResult(
        MonthBucket(0, Instant.parse("${from}T00:00:00Z"), Instant.parse("${to}T00:00:00Z")),
        BigDecimal(100),
        BigDecimal(spent),
        emptyList(),
    )

    @Test
    fun `history opens on request and says within or over in words`() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                BudgetHistory(
                    BudgetPeriod.MONTH,
                    listOf(result(130, "2026-11-01", "2026-12-01"), result(80, "2026-10-01", "2026-11-01")),
                    "EUR",
                )
            }
        }

        rule.onAllNodes(androidx.compose.ui.test.hasText("Within the budget")).assertCountEquals(0)
        rule.onNodeWithText("History").performClick()

        rule.onNode(hasContentDescription("Nov 26: 130.00 EUR of 100.00 EUR spent, 30.00 EUR over")).assertExists()
        rule.onNode(hasContentDescription("Oct 26: 80.00 EUR of 100.00 EUR spent, 20.00 EUR left")).assertExists()
        rule.onNodeWithText("Over the budget").assertExists()
        rule.onNodeWithText("Within the budget").assertExists()
        rule.onNodeWithText("Past periods are measured against this budget's current limit.").assertExists()
    }

    @Test
    fun `a budget with no finished period says so instead of an empty list`() {
        rule.setContent { FernWalletPreview(Theme.LIGHT) { BudgetHistory(BudgetPeriod.WEEK, emptyList(), "EUR") } }

        rule.onNodeWithText("History").performClick()

        rule.onNodeWithText("No finished periods yet.").assertExists()
        rule.onNodeWithText("Hide history").assertExists()
    }
}
