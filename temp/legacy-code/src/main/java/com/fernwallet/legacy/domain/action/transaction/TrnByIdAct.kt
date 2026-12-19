package com.fernwallet.wallet.domain.action.transaction

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.frp.action.FPAction
import com.fernwallet.frp.then
import com.fernwallet.legacy.datamodel.temp.toLegacy
import java.util.UUID
import javax.inject.Inject

class TrnByIdAct @Inject constructor(
    private val transactionRepo: TransactionRepository,
    private val mapper: TransactionMapper
) : FPAction<UUID, Transaction?>() {
    override suspend fun UUID.compose(): suspend () -> Transaction? = suspend {
        this // transactionId
    } then {
        transactionRepo.findById(TransactionId(it))
    } then {
        it?.toLegacy(mapper)
    }
}
