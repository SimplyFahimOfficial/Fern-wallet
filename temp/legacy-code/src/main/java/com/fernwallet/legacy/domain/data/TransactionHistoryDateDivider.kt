package com.fernwallet.wallet.domain.data

import androidx.compose.runtime.Immutable
import com.fernwallet.base.legacy.TransactionHistoryItem
import java.time.LocalDate

@Immutable
data class TransactionHistoryDateDivider(
    val date: LocalDate,
    val income: Double,
    val expenses: Double
) : TransactionHistoryItem
