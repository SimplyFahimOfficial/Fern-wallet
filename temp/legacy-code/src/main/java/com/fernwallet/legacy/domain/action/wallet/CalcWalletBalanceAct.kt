package com.fernwallet.wallet.domain.action.wallet

import com.fernwallet.frp.action.FPAction
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.legacy.domain.ledger.LedgerTotal
import javax.inject.Inject

/** The wallet's all-time balance in [Input.balanceCurrency], from the [Ledger]. */
class CalcWalletBalanceAct @Inject constructor(
    private val ledger: Ledger,
) : FPAction<CalcWalletBalanceAct.Input, LedgerTotal>() {

    override suspend fun Input.compose(): suspend () -> LedgerTotal = {
        ledger.load(baseCurrency).balance(withExcluded = withExcluded, currency = balanceCurrency)
    }

    @Suppress("DataClassDefaultValues")
    data class Input(
        val baseCurrency: String,
        val balanceCurrency: String = baseCurrency,
        val withExcluded: Boolean = false
    )
}
