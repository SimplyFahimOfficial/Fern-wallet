package com.fernwallet.wallet.domain.action.account

import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.frp.then
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import java.util.UUID
import javax.inject.Inject

class AccountByIdAct @Inject constructor(
    private val accountDao: AccountDao
) : FPAction<UUID, Account?>() {
    @Deprecated("Legacy code. Don't use it, please.")
    override suspend fun UUID.compose(): suspend () -> Account? = suspend {
        this // accountId
    } then accountDao::findById then {
        it?.toLegacyDomain()
    }
}
