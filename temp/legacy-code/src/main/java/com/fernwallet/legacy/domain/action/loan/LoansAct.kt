package com.fernwallet.wallet.domain.action.loan

import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.frp.action.thenMap
import com.fernwallet.frp.then
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject

class LoansAct @Inject constructor(
    private val loanDao: LoanDao
) : FPAction<Unit, ImmutableList<Loan>>() {
    override suspend fun Unit.compose(): suspend () -> ImmutableList<Loan> = suspend {
        loanDao.findAll()
    } thenMap { it.toLegacyDomain() } then { it.toImmutableList() }
}
