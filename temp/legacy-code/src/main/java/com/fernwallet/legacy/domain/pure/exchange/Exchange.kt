package com.fernwallet.wallet.domain.pure.exchange

import arrow.core.None
import arrow.core.Option
import arrow.core.Some
import arrow.core.raise.option
import arrow.core.toOption
import com.fernwallet.frp.Pure
import com.fernwallet.frp.SideEffect
import com.fernwallet.legacy.datamodel.ExchangeRate
import com.fernwallet.legacy.utils.isNotNullOrBlank
import java.math.BigDecimal
import java.math.MathContext

/**
 * Precision for currency conversion. Kotlin's `BigDecimal / BigDecimal` keeps the dividend's scale,
 * so 2.5E+7 / 25000 was 0 and 100.0 / 0.511292 was 195.6. Every conversion divides with this instead.
 *
 * - Calculation: 34 significant digits (DECIMAL128), never rounded to a currency's decimals.
 *   DECIMAL64 (16 digits) is too short: 10^12 at a rate of 10^-6 is 10^18, which needs 20 digits
 *   to keep the minor unit.
 * - Settlement: nothing converted here is saved; saved amounts are the ones the user entered.
 * - Display: the formatters round once, to the currency's decimals.
 */
val ExchangeMathContext: MathContext = MathContext.DECIMAL128

data class ExchangeData(
    val baseCurrency: String,
    val fromCurrency: Option<String>,
    val toCurrency: String = baseCurrency,
)

@Pure
suspend fun exchange(
    data: ExchangeData,
    amount: BigDecimal,

    @SideEffect
    getExchangeRate: suspend (baseCurrency: String, toCurrency: String) -> ExchangeRate?,
): Option<BigDecimal> = option {
    // signum, not ==: BigDecimal equality compares scale too, so 0.0 never equalled ZERO.
    if (amount.signum() == 0) {
        return@option BigDecimal.ZERO
    }

    val fromCurrency = data.fromCurrency.bind().validateCurrency().bind()
    val toCurrency = data.toCurrency.validateCurrency().bind()

    if (fromCurrency == toCurrency) {
        return@option amount
    }

    when (val baseCurrency = data.baseCurrency.validateCurrency().bind()) {
        fromCurrency -> {
            // exchange from base currency to other currency
            // we need the rate from baseCurrency to toCurrency
            val rateFromTo = validExchangeRate(
                baseCurrency = fromCurrency, // fromCurrency = baseCurrency
                toCurrency = toCurrency,
                retrieveExchangeRate = getExchangeRate
            ).bind()

            // toAmount = fromAmount * rateFromTo
            amount * rateFromTo
        }
        toCurrency -> {
            // exchange from other currency to base currency
            // we'll get the rate to

            val rateToFrom = validExchangeRate(
                baseCurrency = toCurrency, // toCurrency = baseCurrency
                toCurrency = fromCurrency,
                retrieveExchangeRate = getExchangeRate
            ).bind()

            /*
            Example: fromA = 10 fromC = EUR; toC = BGN
            rateToFrom = rate (BGN EUR) ~= 0.51

            Formula: (10 EUR / 0.51 ~= 19.67)
                fromAmount / rateToFrom

            EXPECTED: 10 EUR ~= 19.67 BGN
             */
            amount.divide(rateToFrom, ExchangeMathContext)
        }
        else -> {
            // exchange from other currency to other currency
            // that's the only possible case left because we already checked "fromCurrency == toCurrency"

            val rateBaseFrom = validExchangeRate(
                baseCurrency = baseCurrency,
                toCurrency = fromCurrency,
                retrieveExchangeRate = getExchangeRate
            ).bind()

            val rateBaseTo = validExchangeRate(
                baseCurrency = baseCurrency,
                toCurrency = toCurrency,
                retrieveExchangeRate = getExchangeRate
            ).bind()

            // Convert: toBaseCurrency -> toToCurrency. Multiply first (exact), so there is one rounding.
            amount.multiply(rateBaseTo).divide(rateBaseFrom, ExchangeMathContext)
        }
    }
}

@Pure
private fun String.validateCurrency(): Option<String> {
    return if (this.isNotNullOrBlank()) return Some(this) else None
}

@Pure
suspend fun validExchangeRate(
    baseCurrency: String,
    toCurrency: String,
    retrieveExchangeRate: suspend (baseCurrency: String, toCurrency: String) -> ExchangeRate?,
): Option<BigDecimal> = option {
    retrieveExchangeRate(
        baseCurrency,
        toCurrency
    ).toOption().bind()
        .validateRate().bind()
}

@Pure
fun ExchangeRate.validateRate(): Option<BigDecimal> {
    // A rate <= 0, NaN or infinite is invalid (infinity would also crash toBigDecimal()).
    return if (rate > 0 && rate.isFinite()) Some(rate.toBigDecimal()) else None
}
