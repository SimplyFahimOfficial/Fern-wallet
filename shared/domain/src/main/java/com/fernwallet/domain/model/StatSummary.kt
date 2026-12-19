package com.fernwallet.domain.model

import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.NonNegativeInt
import com.fernwallet.data.model.primitive.PositiveDouble

data class StatSummary(
    val trnCount: NonNegativeInt,
    val values: Map<AssetCode, PositiveDouble>,
) {
    companion object {
        val Zero = StatSummary(
            values = emptyMap(),
            trnCount = NonNegativeInt.Zero
        )
    }
}