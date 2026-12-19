package com.fernwallet.wallet.domain.action.viewmodel.home

import com.fernwallet.frp.action.FPAction
import com.fernwallet.frp.then
import com.fernwallet.legacy.utils.fernMinTime
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import com.fernwallet.wallet.domain.pure.data.IncomeExpensePair
import com.fernwallet.wallet.domain.pure.transaction.isOverdue
import java.time.Instant
import javax.inject.Inject

class OverdueAct @Inject constructor(
    private val dueTrnsInfoAct: DueTrnsInfoAct
) : FPAction<OverdueAct.Input, OverdueAct.Output>() {

    override suspend fun Input.compose(): suspend () -> Output = suspend {
        DueTrnsInfoAct.Input(
            range = ClosedTimeRange(
                from = fernMinTime(),
                to = toRange
            ),
            baseCurrency = baseCurrency,
            dueFilter = ::isOverdue
        )
    } then dueTrnsInfoAct then {
        Output(
            overdue = it.dueIncomeExpense,
            overdueTrns = it.dueTrns
        )
    }

    data class Input(
        val toRange: Instant,
        val baseCurrency: String
    )

    data class Output(
        val overdue: IncomeExpensePair,
        val overdueTrns: List<com.fernwallet.data.model.Transaction>
    )
}
