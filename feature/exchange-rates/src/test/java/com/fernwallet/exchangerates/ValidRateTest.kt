package com.fernwallet.exchangerates

import arrow.core.Either
import com.fernwallet.ui.R
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant

class ValidRateTest {
    private val now = Instant.parse("2026-12-09T10:00:00Z")

    @Test
    fun `a new rate between two known currencies is saved as the user's, dated now`() {
        val rate = (validRate(" usd ", "eur", 0.92, now, newPair = true) as Either.Right).value
        rate.baseCurrency.code shouldBe "USD"
        rate.currency.code shouldBe "EUR"
        rate.rate.value shouldBe 0.92
        rate.manualOverride shouldBe true
        rate.updatedAt shouldBe now
    }

    @Test
    fun `refuses unknown or identical currencies and rates that aren't finite and positive`() {
        val unknown = Either.Left(R.string.exchange_rate_invalid_currency)
        validRate("USD", "EUROS", 1.0, now, newPair = true) shouldBe unknown
        validRate("USD", "", 1.0, now, newPair = true) shouldBe unknown
        validRate("USD", "usd", 1.0, now, newPair = true) shouldBe Either.Left(R.string.exchange_rate_same_currency)
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            validRate("USD", "EUR", it, now, newPair = true) shouldBe Either.Left(R.string.exchange_rate_invalid_rate)
        }
    }

    @Test
    fun `an existing pair keeps a code Fern no longer lists`() {
        val rate = (validRate("USD", "OLDCOIN", 2.0, now, newPair = false) as Either.Right).value
        rate.currency.code shouldBe "OLDCOIN"
    }
}
