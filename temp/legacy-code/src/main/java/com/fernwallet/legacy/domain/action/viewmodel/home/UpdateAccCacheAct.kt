package com.fernwallet.wallet.domain.action.viewmodel.home

import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.datamodel.Account
import javax.inject.Inject

class UpdateAccCacheAct @Inject constructor(
    private val fernWalletCtx: FernWalletCtx
) : FPAction<List<Account>, List<Account>>() {
    override suspend fun List<Account>.compose(): suspend () -> List<Account> = suspend {
        val accounts = this

        fernWalletCtx.accountMap.clear()
        fernWalletCtx.accountMap.putAll(accounts.map { it.id to it })

        accounts
    }
}
