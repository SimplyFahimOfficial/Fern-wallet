package com.fernwallet.wallet.domain.deprecated.logic.currency

import arrow.core.toOption
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.wallet.domain.pure.exchange.ExchangeData
import com.fernwallet.wallet.domain.pure.exchange.exchange
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

/**
 * Conversion for the screens that aren't on the ledger yet (FIN-03, PR-06): a thin adapter over
 * [exchange], the one conversion function (`BigDecimal`, DECIMAL128). Every function returns null
 * when a currency has no usable rate (none, zero, negative, not finite), never a 1:1 or zero
 * substitute. Totals leave such amounts out, and their screens show the missing-rate notice.
 */
class ExchangeRatesLogic @Inject constructor(
    private val exchangeRatesDao: ExchangeRatesDao
) {
    suspend fun convert(
        baseCurrency: String,
        amount: BigDecimal,
        fromCurrency: String,
        toCurrency: String = baseCurrency,
    ): BigDecimal? = exchange(
        data = ExchangeData(
            baseCurrency = baseCurrency,
            fromCurrency = fromCurrency.toOption(),
            toCurrency = toCurrency,
        ),
        amount = amount,
        getExchangeRate = { base, currency ->
            exchangeRatesDao.findByBaseCurrencyAndCurrency(base, currency)?.toLegacyDomain()
        },
    ).getOrNull()

    suspend fun convertAmount(
        baseCurrency: String,
        amount: Double,
        fromCurrency: String,
        toCurrency: String
    ): Double? = convert(baseCurrency, amount.toBigDecimal(), fromCurrency, toCurrency)?.toDouble()

    suspend fun amountBaseCurrency(
        plannedPayment: PlannedPaymentRule,
        baseCurrency: String,
        accounts: List<Account>
    ): BigDecimal? = convert(
        baseCurrency = baseCurrency,
        amount = plannedPayment.amount.toBigDecimal(),
        fromCurrency = currencyOf(plannedPayment.accountId, accounts, baseCurrency),
    )

    suspend fun amountBaseCurrency(
        transaction: Transaction,
        baseCurrency: String,
        accounts: List<Account>
    ): BigDecimal? = convert(
        baseCurrency = baseCurrency,
        amount = transaction.amount,
        fromCurrency = currencyOf(transaction.accountId, accounts, baseCurrency),
    )

    // As before: an account that's gone, or has no currency, is in the base currency.
    private fun currencyOf(accountId: UUID, accounts: List<Account>, baseCurrency: String): String =
        accounts.find { it.id == accountId }?.currency ?: baseCurrency
}

/** In the base currency; amounts without a usable rate are left out (the screen shows the notice). */
suspend fun Iterable<Transaction>.sumInBaseCurrency(
    exchangeRatesLogic: ExchangeRatesLogic,
    settingsDao: SettingsDao,
    accountDao: AccountDao,
): Double {
    val baseCurrency = settingsDao.findFirst().currency
    val accounts = accountDao.findAll().map { it.toLegacyDomain() }
    return mapNotNull { exchangeRatesLogic.amountBaseCurrency(it, baseCurrency, accounts) }.sumOf { it }.toDouble()
}

/** In the base currency; amounts without a usable rate are left out (the screen shows the notice). */
suspend fun Iterable<PlannedPaymentRule>.sumByDoublePlannedInBaseCurrency(
    exchangeRatesLogic: ExchangeRatesLogic,
    settingsDao: SettingsDao,
    accountDao: AccountDao,
): Double {
    val baseCurrency = settingsDao.findFirst().currency
    val accounts = accountDao.findAll().map { it.toLegacyDomain() }
    return mapNotNull { exchangeRatesLogic.amountBaseCurrency(it, baseCurrency, accounts) }.sumOf { it }.toDouble()
}
