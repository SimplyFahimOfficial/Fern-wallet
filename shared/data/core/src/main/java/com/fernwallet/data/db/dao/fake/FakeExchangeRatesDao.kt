package com.fernwallet.data.db.dao.fake

import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.write.WriteExchangeRatesDao
import com.fernwallet.data.db.entity.ExchangeRateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.jetbrains.annotations.VisibleForTesting

@VisibleForTesting
class FakeExchangeRatesDao : ExchangeRatesDao, WriteExchangeRatesDao {
    private val items = MutableStateFlow<Map<Pair<String, String>, ExchangeRateEntity>>(emptyMap())

    override fun findAll(): Flow<List<ExchangeRateEntity>> = items.map { it.values.toList() }

    override suspend fun findAllRates(): List<ExchangeRateEntity> =
        items.value.values.sortedWith(compareBy({ it.baseCurrency }, { it.currency }))

    override suspend fun findByBaseCurrencyAndCurrency(baseCurrency: String, currency: String): ExchangeRateEntity? =
        items.value[baseCurrency to currency]

    override suspend fun save(value: ExchangeRateEntity): Unit = saveMany(listOf(value))

    override suspend fun saveMany(value: List<ExchangeRateEntity>) {
        items.value = items.value + value.associateBy { it.baseCurrency to it.currency }
    }

    override suspend fun deleteByBaseCurrencyAndCurrency(baseCurrency: String, currency: String) {
        items.value = items.value - (baseCurrency to currency)
    }

    override suspend fun deleteAll() {
        items.value = emptyMap()
    }
}
