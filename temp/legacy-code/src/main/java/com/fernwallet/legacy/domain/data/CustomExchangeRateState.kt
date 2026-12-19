package com.fernwallet.wallet.domain.data

import androidx.compose.runtime.Immutable

@Immutable
data class CustomExchangeRateState(
    val showCard: Boolean = false,
    val toCurrencyCode: String? = null,
    val fromCurrencyCode: String? = null,
    // null: no usable rate saved for these currencies; the user enters one (never 1:1).
    val exchangeRate: Double? = null,
    val convertedAmount: Double? = null
)
