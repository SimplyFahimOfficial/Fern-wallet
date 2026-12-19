package com.fernwallet.piechart

import androidx.compose.runtime.Immutable
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.data.model.Category

@Immutable
data class CategoryAmount(
    val category: Category?,
    val amount: Double,
    val associatedTransactions: List<Transaction> = emptyList(),
    val isCategoryUnspecified: Boolean = false
)
