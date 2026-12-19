package com.fernwallet.data.repository.mapper

import arrow.core.Either
import arrow.core.raise.either
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.model.ExchangeRate
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.PositiveDouble
import javax.inject.Inject

class ExchangeRateMapper @Inject constructor() {
    fun ExchangeRateEntity.toDomain(): Either<String, ExchangeRate> = either {
        ExchangeRate(
            baseCurrency = AssetCode.from(baseCurrency).bind(),
            currency = AssetCode.from(currency).bind(),
            rate = PositiveDouble.from(rate).bind(),
            manualOverride = manualOverride,
            updatedAt = updatedAt,
        )
    }

    fun ExchangeRate.toEntity(): ExchangeRateEntity {
        return ExchangeRateEntity(
            baseCurrency = baseCurrency.code,
            currency = currency.code,
            rate = rate.value,
            manualOverride = manualOverride,
            updatedAt = updatedAt,
        )
    }
}
