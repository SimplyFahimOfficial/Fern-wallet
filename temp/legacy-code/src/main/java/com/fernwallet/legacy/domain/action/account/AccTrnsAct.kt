package com.fernwallet.wallet.domain.action.account

import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.frp.action.FPAction
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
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
