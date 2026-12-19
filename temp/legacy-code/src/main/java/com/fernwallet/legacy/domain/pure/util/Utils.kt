package com.fernwallet.wallet.domain.pure.util

import arrow.core.Option
import java.math.BigDecimal

fun Option<BigDecimal>.orZero(): BigDecimal {
    return this.getOrNull() ?: BigDecimal.ZERO
}
