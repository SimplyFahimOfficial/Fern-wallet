package com.fernwallet.exchangerates

import com.fernwallet.exchangerates.data.RateUi

sealed interface RatesEvent {
    data class Search(val query: String) : RatesEvent
    data class DeleteRate(val rate: RateUi) : RatesEvent
    data class UpdateRate(val rate: RateUi, val newRate: Double) : RatesEvent
    data class AddRate(val rate: RateUi) : RatesEvent
}
