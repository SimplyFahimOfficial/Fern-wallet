package com.ivy.legacy.domain.action.exchange

import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.ExchangeRatesDao
import javax.inject.Inject

/**
 * FIN-03 (minimum, PR-05): the account currencies that totals in the base currency can't convert,
 * because there is no usable rate from the base currency to them. Fern never downloads rates, so
 * until the user adds one, totals that include these accounts are incomplete (the balance counts them
 * as zero) or approximate (some screens still convert them 1:1); screens show a notice instead of
 * presenting them as complete. The lookup is the one the conversions use: (base, currency), a rate
 * that is finite and above zero.
 */
class MissingExchangeRatesAct @Inject constructor(
    private val accountDao: AccountDao,
    private val exchangeRatesDao: ExchangeRatesDao,
) {
    /** Sorted currency codes; empty when every account can be converted. */
    suspend operator fun invoke(baseCurrency: String): List<String> =
        missingRateCurrencies(baseCurrency, accountDao.findAll().map { it.currency }) { base, currency ->
            exchangeRatesDao.findByBaseCurrencyAndCurrency(base, currency)?.rate
        }
}

/** Pure part of [MissingExchangeRatesAct]: a null account currency is the base currency. */
suspend fun missingRateCurrencies(
    baseCurrency: String,
    accountCurrencies: List<String?>,
    rate: suspend (base: String, currency: String) -> Double?,
): List<String> = accountCurrencies
    .mapNotNull { it?.trim()?.uppercase()?.takeIf { code -> code.isNotEmpty() && code != baseCurrency } }
    .distinct()
    .filterNot { currency -> rate(baseCurrency, currency)?.let { it > 0 && it.isFinite() } == true }
    .sorted()
