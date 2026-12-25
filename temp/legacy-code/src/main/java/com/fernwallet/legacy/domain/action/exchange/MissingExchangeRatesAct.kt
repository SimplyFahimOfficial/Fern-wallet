package com.fernwallet.legacy.domain.action.exchange

import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import java.util.UUID
import javax.inject.Inject

/**
 * FIN-03: the account currencies that totals in the base currency can't convert, because there is no
 * usable rate from the base currency to them. Fern never downloads rates, so until the user adds one,
 * totals that include these accounts leave them out (never 0 or 1:1 since PR-06); screens show a
 * notice instead of presenting them as complete. Home, Accounts and the widget get the same list from
 * the ledger ([com.fernwallet.legacy.domain.ledger.LedgerTotal.missingRates]); the screens not on the ledger
 * yet (Balance, Planned payments, Reports, account and category screens) use this. Only accounts that
 * feed the totals count: not deleted, and either in the balance or a credit card (whose spending
 * counts even when excluded from the balance, as in `filterExcluded`); [withExcluded] adds accounts
 * excluded from the balance, for screens that total them too. The lookup is the one the conversions
 * use: (base, currency), a rate that is finite and above zero. [onlyAccounts] narrows it to the accounts a screen
 * really totals (a chart opened for one account), so it never names a currency the screen doesn't include.
 */
class MissingExchangeRatesAct @Inject constructor(
    private val accountDao: AccountDao,
    private val exchangeRatesDao: ExchangeRatesDao,
) {
    /** Sorted currency codes; empty when every account can be converted. */
    suspend operator fun invoke(
        baseCurrency: String,
        withExcluded: Boolean = false,
        onlyAccounts: Set<UUID>? = null,
    ): List<String> {
        val currencies = accountDao.findAll()
            .filter { onlyAccounts == null || it.id in onlyAccounts }
            .filter { withExcluded || it.includeInBalance || it.type == AccountTypeCreditCard }
            .map { it.currency }
        return missingRateCurrencies(baseCurrency, currencies) { base, currency ->
            exchangeRatesDao.findByBaseCurrencyAndCurrency(base, currency)?.rate
        }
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
