package com.ivy.search

import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.data.model.Category
import com.ivy.data.model.Tag
import com.ivy.legacy.datamodel.Account
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Suppress("DataClassDefaultValues")
data class SearchState(
    val searchQuery: String,
    val transactions: ImmutableList<TransactionHistoryItem>,
    val baseCurrency: String,
    val accounts: ImmutableList<Account>,
    val categories: ImmutableList<Category>,
    val tags: ImmutableList<Tag> = persistentListOf(),
    val filter: SearchFilter = SearchFilter(),
    val recentSearches: ImmutableList<String> = persistentListOf(),
    /** Currencies whose amounts can't be compared in the base currency (no usable rate); see FIN-03. */
    val missingRates: ImmutableList<String> = persistentListOf(),
    val saveMessage: Int? = null,
)
