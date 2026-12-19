package com.fernwallet.data.search

import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import javax.inject.Inject

/** The rates an amount filter needs: the stored rates from [baseCurrency] to every other currency. */
class AmountContextLoader @Inject constructor(private val exchangeRatesDao: ExchangeRatesDao) {
    suspend fun load(baseCurrency: String): AmountContext = AmountContext(
        baseCurrency = baseCurrency,
        // An unusable rate (zero, negative, not finite) is dropped by the SQL builder, so its currency has none.
        ratePerBase = exchangeRatesDao.findAllRates()
            .filter { it.baseCurrency.equals(baseCurrency, ignoreCase = true) }
            .associate { it.currency to it.rate },
    )
}
