package com.fernwallet.wallet.domain.pure.data

import com.fernwallet.base.time.TimeProvider
import com.fernwallet.legacy.utils.fernMinTime
import java.time.Instant

data class ClosedTimeRange(
    val from: Instant,
    val to: Instant,
) {
    companion object {
        fun allTimeFern(
            timeProvider: TimeProvider,
        ): ClosedTimeRange = ClosedTimeRange(
            from = fernMinTime(),
            to = timeProvider.utcNow(),
        )

        fun to(to: Instant): ClosedTimeRange = ClosedTimeRange(
            from = fernMinTime(),
            to = to
        )
    }
}
