package com.ivy.exchangerates

import com.ivy.exchangerates.data.RateUi
import kotlinx.collections.immutable.ImmutableList

data class RatesState(
    val baseCurrency: String,
    /** Rates the user entered or edited. */
    val manual: ImmutableList<RateUi>,
    /** Rates downloaded by versions before Fern became offline; they never change on their own. */
    val savedEarlier: ImmutableList<RateUi>,
)
