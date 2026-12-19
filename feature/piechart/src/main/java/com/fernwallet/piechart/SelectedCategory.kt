package com.fernwallet.piechart

import androidx.compose.runtime.Immutable
import com.fernwallet.data.model.Category

@Immutable
data class SelectedCategory(
    val category: Category // null - Unspecified
)
