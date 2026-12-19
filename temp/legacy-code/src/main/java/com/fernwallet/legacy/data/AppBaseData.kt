package com.fernwallet.legacy.data

import androidx.compose.runtime.Immutable
import com.fernwallet.data.model.Category
import com.fernwallet.legacy.datamodel.Account
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class AppBaseData(
    val baseCurrency: String,
    val accounts: ImmutableList<Account>,
    val categories: ImmutableList<Category>
)
