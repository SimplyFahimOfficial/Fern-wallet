package com.ivy.wallet.domain.action.account

import com.ivy.base.time.TimeProvider
import com.ivy.frp.action.FPAction
import com.ivy.frp.then
import com.ivy.wallet.domain.pure.data.ClosedTimeRange
import com.ivy.wallet.domain.pure.data.IncomeExpensePair
import com.ivy.legacy.domain.ledger.AccountSums
import com.ivy.legacy.domain.ledger.accountSums
import java.math.BigDecimal
import javax.inject.Inject

class CalcAccIncomeExpenseAct @Inject constructor(
    private val accTrnsAct: AccTrnsAct,
    private val timeProvider: TimeProvider
) : FPAction<CalcAccIncomeExpenseAct.Input, CalcAccIncomeExpenseAct.Output>() {

    override suspend fun Input.compose(): suspend () -> Output = suspend {
        AccTrnsAct.Input(
            accountId = account.id.value,
            range = range ?: ClosedTimeRange.allTimeIvy(timeProvider)
        )
    } then accTrnsAct then { accTrns ->
        // The ledger's rule, so the account screen shows the same month as the Accounts list.
        val sums = accountSums(accTrns)[account.id] ?: AccountSums()
        Output(
            account = account,
            incomeExpensePair = IncomeExpensePair(
                income = sums.income + if (includeTransfersInCalc) sums.transfersIn else BigDecimal.ZERO,
                expense = sums.expense + if (includeTransfersInCalc) sums.transfersOut else BigDecimal.ZERO
            )
        )
    }

    @Suppress("DataClassDefaultValues")
    data class Input(
        val account: com.ivy.data.model.Account,
        val range: ClosedTimeRange? = null,
        val includeTransfersInCalc: Boolean = false
    )

    data class Output(
        val account: com.ivy.data.model.Account,
        val incomeExpensePair: IncomeExpensePair
    )
}
