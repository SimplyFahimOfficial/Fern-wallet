package com.fernwallet.exchangerates.data

import androidx.compose.runtime.Immutable
import java.time.Instant

@Immutable
data class RateUi(
    val from: String,
    val to: String,
    val rate: Double,
    /** When the user last saved it; null when unknown (kept from before Fern recorded it). */
    val updatedAt: Instant?,
    /** Unknown date, or saved more than 30 days ago: Fern never updates rates on its own. */
    val mayBeOutdated: Boolean,
)
