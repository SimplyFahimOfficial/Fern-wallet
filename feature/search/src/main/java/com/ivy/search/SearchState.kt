package com.ivy.search

import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.data.model.Category
import com.ivy.data.model.Tag
import com.ivy.legacy.datamodel.Account
import com.ivy.domain.bulk.SelectionTotal
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.util.UUID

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
    /** Ticked transactions (INT-08) and what they add up to; null until the rates are read. */
    val selectedIds: Set<UUID> = emptySet(),
    val selectionTotal: SelectionTotal? = null,
    val selectionBusy: Boolean = false,
)
