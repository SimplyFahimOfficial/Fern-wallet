package com.fernwallet.legacy.datamodel.temp

import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.legacy.datamodel.ExchangeRate

fun ExchangeRateEntity.toLegacyDomain(): ExchangeRate = ExchangeRate(
    baseCurrency = baseCurrency,
    currency = currency,
    rate = rate
)
