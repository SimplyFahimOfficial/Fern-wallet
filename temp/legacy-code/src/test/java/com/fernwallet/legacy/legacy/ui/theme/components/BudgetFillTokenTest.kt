package com.fernwallet.legacy.legacy.ui.theme.components

import androidx.compose.ui.graphics.Color
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.contrastRatio
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.Test

class BudgetFillTokenTest {
    @Test
    fun `warns above 75 percent and turns overdue above 100 percent`() {
        budgetFillToken(expenses = 75.0, budget = 100.0) shouldBe ColorToken.BudgetProgress
        budgetFillToken(expenses = 75.01, budget = 100.0) shouldBe ColorToken.Upcoming
        budgetFillToken(expenses = 100.0, budget = 100.0) shouldBe ColorToken.Upcoming
        budgetFillToken(expenses = 100.01, budget = 100.0) shouldBe ColorToken.Overdue
    }

    @Test
    fun `text on any fill colour reaches 4_5 to 1`() {
        (0..255).forEach { level ->
            val fill = Color(level, level, level)
            contrastRatio(budgetTextOn(fill), fill) shouldBeGreaterThanOrEqual 4.5f
        }
    }
}
