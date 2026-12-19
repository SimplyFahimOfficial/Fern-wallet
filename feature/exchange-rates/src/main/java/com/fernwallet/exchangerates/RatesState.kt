package com.fernwallet.exchangerates

import com.fernwallet.exchangerates.data.RateUi
import kotlinx.collections.immutable.ImmutableList

data class RatesState(
    val baseCurrency: String,
    /** Rates the user entered or edited. */
    val manual: ImmutableList<RateUi>,
    /** Rates downloaded by versions before Fern became offline; they never change on their own. */
    val savedEarlier: ImmutableList<RateUi>,
    /** False until the rates and the base currency were read: an empty list is not final before that. */
    val loaded: Boolean,
    /** Whether the base currency has any rate at all, whatever the search shows: tells "none yet" from "no match". */
    val hasAnyRates: Boolean,
)
