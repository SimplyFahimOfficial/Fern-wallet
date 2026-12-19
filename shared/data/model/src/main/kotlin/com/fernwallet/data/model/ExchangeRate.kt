package com.fernwallet.data.model

import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.PositiveDouble
import java.time.Instant

data class ExchangeRate(
    val baseCurrency: AssetCode,
    val currency: AssetCode,
    val rate: PositiveDouble,
    val manualOverride: Boolean,
    /** When the user last saved it; null when unknown (stored before DB 133). */
    val updatedAt: Instant?,
)
