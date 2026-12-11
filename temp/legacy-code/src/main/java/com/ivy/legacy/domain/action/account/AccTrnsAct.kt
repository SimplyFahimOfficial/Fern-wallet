package com.ivy.wallet.domain.action.account

import com.ivy.data.model.AccountId
import com.ivy.data.model.Transaction
import com.ivy.data.repository.TransactionRepository
import com.ivy.frp.action.FPAction
import com.ivy.wallet.domain.pure.data.ClosedTimeRange
import java.util.UUID
import javax.inject.Inject

class AccTrnsAct @Inject constructor(
    private val transactionRepository: TransactionRepository
) : FPAction<AccTrnsAct.Input, List<Transaction>>() {
    override suspend fun Input.compose(): suspend () -> List<Transaction> = suspend {
        io {
            (
                transactionRepository.findAllByAccountAndBetween(
                    accountId = AccountId(accountId),
                    startDate = range.from,
                    endDate = range.to
                ) + transactionRepository.findAllToAccountAndBetween(
                    toAccountId = AccountId(accountId),
                    startDate = range.from,
                    endDate = range.to
                )
            ).distinctBy { it.id } // a row whose destination is its own account matches both queries
        }
    }

    class Input(
        val accountId: UUID,
        val range: ClosedTimeRange
    )
}
