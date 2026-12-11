package com.ivy.balance

import androidx.compose.runtime.Immutable
import com.ivy.legacy.data.model.TimePeriod
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class BalanceState(
    val period: TimePeriod,
    val baseCurrencyCode: String,
    val currentBalance: Double,
    val plannedPaymentsAmount: Double,
    val balanceAfterPlannedPayments: Double,
    /** Currencies without a usable rate, left out of these totals (FIN-03). */
    val missingRates: ImmutableList<String>,
)
