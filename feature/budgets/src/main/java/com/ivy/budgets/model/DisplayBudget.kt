@file:Suppress("DataClassDefaultValues")

package com.ivy.budgets.model

import androidx.compose.runtime.Immutable
import com.ivy.domain.budget.BudgetPeriod
import com.ivy.domain.budget.BudgetProgress
import com.ivy.legacy.datamodel.Budget
import com.ivy.wallet.domain.data.Reorderable

@Immutable
data class DisplayBudget(
    val budget: Budget,
    val spentAmount: Double,
    val period: BudgetPeriod = BudgetPeriod.MONTH,
    /** Where this period stands, with the finished ones before it; null until they are calculated. */
    val progress: BudgetProgress? = null,
) : Reorderable {
    override fun getItemOrderNum(): Double {
        return budget.orderId
    }

    override fun withNewOrderNum(newOrderNum: Double): Reorderable {
        return this.copy(
            budget = budget.copy(
                orderId = newOrderNum
            )
        )
    }
}
