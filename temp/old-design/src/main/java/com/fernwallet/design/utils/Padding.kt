package com.fernwallet.design.utils

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l1_buildingBlocks.data.FernPadding

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun Modifier.fernPadding(fernPadding: FernPadding): Modifier {
    return this.padding(
        top = fernPadding.top ?: 0.dp,
        bottom = fernPadding.bottom ?: 0.dp,
        start = fernPadding.start ?: 0.dp,
        end = fernPadding.end ?: 0.dp
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun padding(
    top: Dp? = null,
    start: Dp? = null,
    end: Dp? = null,
    bottom: Dp? = null
): FernPadding {
    return FernPadding(
        top = top,
        bottom = bottom,
        start = start,
        end = end
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun padding(
    horizontal: Dp? = null,
    vertical: Dp? = null
): FernPadding {
    return FernPadding(
        top = vertical,
        bottom = vertical,
        start = horizontal,
        end = horizontal
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun padding(
    all: Dp? = null
): FernPadding {
    return FernPadding(
        top = all,
        bottom = all,
        start = all,
        end = all
    )
}
