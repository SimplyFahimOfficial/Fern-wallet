package com.fernwallet.legacy.data.model

import androidx.compose.runtime.Immutable
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.model.IntervalType
import com.fernwallet.legacy.forDisplay
import com.fernwallet.legacy.incrementDate
import java.time.Instant

@Suppress("DataClassFunctions")
@Immutable
data class LastNTimeRange(
    val periodN: Int,
    val periodType: IntervalType,
) {
    fun fromDate(
        timeProvider: TimeProvider
    ): Instant = periodType.incrementDate(
        date = timeProvider.utcNow(),
        intervalN = -periodN.toLong()
    )

    fun forDisplay(): String =
        "$periodN ${periodType.forDisplay(periodN)}"
}
