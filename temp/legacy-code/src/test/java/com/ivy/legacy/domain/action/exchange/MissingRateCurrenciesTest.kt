package com.ivy.legacy.domain.action.exchange

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MissingRateCurrenciesTest {
    private val rates = mapOf("EUR" to 0.92, "INR" to 0.0, "BTC" to Double.NaN)

    @Test
    fun `lists currencies without a usable rate from the base, once, sorted`() = runTest {
        missingRateCurrencies("USD", listOf("eur", "INR", "BTC", "JPY", "JPY", null, "USD", " ")) { base, c ->
            rates[c].takeIf { base == "USD" }
        } shouldBe listOf("BTC", "INR", "JPY")
    }

    @Test
    fun `nothing is missing when every account is in the base currency or has a rate`() = runTest {
        missingRateCurrencies("USD", listOf(null, "USD", "EUR")) { _, c -> rates[c] } shouldBe emptyList()
    }
}
