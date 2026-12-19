package com.fernwallet.wallet.domain.action.transaction

import com.fernwallet.data.model.Transaction
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.frp.action.FPAction
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import javax.inject.Inject

class DueTrnsAct @Inject constructor(
    private val transactionRepository: TransactionRepository
) : FPAction<ClosedTimeRange, List<Transaction>>() {

    override suspend fun ClosedTimeRange.compose(): suspend () -> List<Transaction> = suspend {
        io {
            transactionRepository.findAllDueToBetween(
                startDate = from,
                endDate = to
            )
        }
    }
}
