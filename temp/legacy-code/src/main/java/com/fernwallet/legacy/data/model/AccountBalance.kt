package com.fernwallet.legacy.data.model

import androidx.compose.runtime.Immutable
import com.fernwallet.legacy.datamodel.Account

@Immutable
data class AccountBalance(
    val account: Account,
    val balance: Double
)
