package com.fernwallet.wallet.domain.action.loan

import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import java.util.UUID
import javax.inject.Inject

class LoanByIdAct @Inject constructor(
    private val loanDao: LoanDao
) : FPAction<UUID, Loan?>() {
    override suspend fun UUID.compose(): suspend () -> Loan? = suspend {
        loanDao.findById(this)?.toLegacyDomain()
    }
}
