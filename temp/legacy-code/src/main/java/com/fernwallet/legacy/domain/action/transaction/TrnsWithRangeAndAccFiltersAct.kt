package com.fernwallet.wallet.domain.action.transaction

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.frp.action.thenFilter
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import java.util.UUID
import javax.inject.Inject

class TrnsWithRangeAndAccFiltersAct @Inject constructor(
    private val transactionDao: TransactionDao
) : FPAction<TrnsWithRangeAndAccFiltersAct.Input, List<Transaction>>() {

    override suspend fun Input.compose(): suspend () -> List<Transaction> = suspend {
        transactionDao.findAllBetween(range.from(), range.to())
            .map { it.toLegacyDomain() }
    } thenFilter {
        accountIdFilterSet.contains(it.accountId) || accountIdFilterSet.contains(it.toAccountId)
    }

    data class Input(
        val range: com.fernwallet.legacy.data.model.FromToTimeRange,
        val accountIdFilterSet: Set<UUID>
    )
}
