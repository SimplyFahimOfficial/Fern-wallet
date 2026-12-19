package com.fernwallet.wallet.domain.action.account

import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject

class AccountsAct @Inject constructor(
    private val accountDao: AccountDao
) : FPAction<Unit, ImmutableList<Account>>() {

    override suspend fun Unit.compose(): suspend () -> ImmutableList<Account> = suspend {
        io { accountDao.findAll().map { it.toLegacyDomain() }.toImmutableList() }
    }
}
