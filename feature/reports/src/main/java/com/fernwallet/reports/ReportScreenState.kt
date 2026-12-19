package com.fernwallet.reports

import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.Tag
import com.fernwallet.data.search.SavedFilter
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.legacy.datamodel.Account
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.util.*

@Suppress("DataClassDefaultValues")
data class ReportScreenState(
    val baseCurrency: String = "",
    /**
     * Net of the filtered, settled transactions (income + transfers in - expenses - transfers out). Not a wallet
     * balance: a credit card's opening outstanding is not a transaction and is not in it. Home and Accounts show the
     * wallet balance.
     */
    val balance: Double = 0.0,
    /** [balance] with every planned (upcoming and overdue) transaction applied; shown only when [hasPlanned]. */
    val projectedBalance: Double = 0.0,
    val hasPlanned: Boolean = false,
    val income: Double = 0.0,
    val expenses: Double = 0.0,
    val upcomingIncome: Double = 0.0,
    val upcomingExpenses: Double = 0.0,
    val overdueIncome: Double = 0.0,
    val overdueExpenses: Double = 0.0,
    val history: ImmutableList<TransactionHistoryItem> = persistentListOf(),
    val upcomingTransactions: ImmutableList<com.fernwallet.base.legacy.Transaction> = persistentListOf(),
    val overdueTransactions: ImmutableList<com.fernwallet.base.legacy.Transaction> = persistentListOf(),
    val categories: ImmutableList<Category> = persistentListOf(),
    val accounts: ImmutableList<Account> = persistentListOf(),
    val upcomingExpanded: Boolean = false,
    val overdueExpanded: Boolean = false,
    val filter: ReportFilter? = null,
    val loading: Boolean = false,
    val accountIdFilters: ImmutableList<UUID> = persistentListOf(),
    val transactions: ImmutableList<com.fernwallet.base.legacy.Transaction> = persistentListOf(),
    val filterOverlayVisible: Boolean = false,
    val showTransfersAsIncExpCheckbox: Boolean = false,
    val treatTransfersAsIncExp: Boolean = false,
    val allTags: ImmutableList<Tag> = persistentListOf(),
    /** Currencies of the filtered accounts without a usable rate, left out of the totals (FIN-03). */
    val missingRates: ImmutableList<String> = persistentListOf(),
    /** Filters the user kept, newest first (NEW-04). */
    val savedFilters: ImmutableList<SavedFilter> = persistentListOf(),
    /** Net worth and its trend, shown as the first card; null while loading or if it couldn't be loaded. */
    val insights: InsightsResult? = null,
    val hideBalance: Boolean = false,
    val selectedIds: Set<UUID> = emptySet(),
    val selectionTotal: com.fernwallet.domain.bulk.SelectionTotal? = null,
    val selectionBusy: Boolean = false,
)
