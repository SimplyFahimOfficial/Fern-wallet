package com.fernwallet.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.base.trace.traceAsync
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.Tag
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.search.AmountContextLoader
import com.fernwallet.data.search.RecentSearchStore
import com.fernwallet.data.search.SavedFilterStore
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.domain.action.exchange.MissingExchangeRatesAct
import com.fernwallet.legacy.utils.getDefaultFIATCurrency
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.domain.bulk.SelectedAmount
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.selection.BulkActions
import com.fernwallet.ui.selection.SelectionHost
import com.fernwallet.ui.R
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.settings.BaseCurrencyAct
import com.fernwallet.wallet.domain.action.transaction.TrnsWithDateDivsAct
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

@Stable
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val trnsWithDateDivsAct: TrnsWithDateDivsAct,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val tagRepository: TagRepository,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val missingExchangeRatesAct: MissingExchangeRatesAct,
    private val transactionRepository: TransactionRepository,
    private val amountContextLoader: AmountContextLoader,
    private val recentSearches: RecentSearchStore,
    private val savedFilters: SavedFilterStore,
    private val fernContext: FernWalletCtx,
    private val timeConverter: TimeConverter,
    private val timeProvider: TimeProvider,
    private val bulkActions: BulkActions,
    private val dataObserver: DataObserver,
    private val dispatchers: DispatchersProvider,
) : ComposeViewModel<SearchState, SearchEvent>() {

    private val transactions =
        mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private val baseCurrency = mutableStateOf<String>(getDefaultFIATCurrency().currencyCode)
    private val accounts = mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private val categories = mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private val tags = mutableStateOf<ImmutableList<Tag>>(persistentListOf())
    private val searchQuery = mutableStateOf("")
    private val filter = mutableStateOf(SearchFilter())
    private val recent = mutableStateOf<ImmutableList<String>>(persistentListOf())
    private val missingRates = mutableStateOf<ImmutableList<String>>(persistentListOf())
    private val saveMessage = mutableStateOf<Int?>(null)
    private val notShownCount = mutableStateOf(0)
    private val selection = SelectionHost(bulkActions, viewModelScope)

    // Every refresh (typing, a chip, a committed change or Undo elsewhere) goes through runSearch: only the latest
    // runs. A newer one cancels the older (and with it the SQL statement), and a result is shown only once the
    // whole of it is read, so an older, slower result can never replace a newer one.
    private var searchJob: Job? = null

    // The last query that finished with a result: the only one worth keeping in "recent".
    private var completedQuery: String? = null
    private var completedCount = 0
    private val resultsFor = mutableStateOf("")

    init {
        viewModelScope.launch {
            dataObserver.writeEvents.collect {
                if (it == DataWriteEvent.TransactionsChanged || it == DataWriteEvent.AllDataChange) {
                    runSearch(debounce = false)
                }
            }
        }
    }

    @Composable
    override fun uiState(): SearchState {
        LaunchedEffect(Unit) {
            recent.value = recentSearches.all().toImmutableList()
            runSearch()
        }

        return SearchState(
            searchQuery = searchQuery.value,
            transactions = transactions.value,
            baseCurrency = baseCurrency.value,
            accounts = accounts.value,
            categories = categories.value,
            tags = tags.value,
            filter = filter.value,
            recentSearches = recent.value,
            missingRates = missingRates.value,
            saveMessage = saveMessage.value,
            notShown = notShownCount.value,
            selectedIds = selection.ids,
            selectionTotal = selection.total { selectedAmounts() },
            selectionBusy = selection.busy,
            resultsFor = resultsFor.value,
        )
    }

    private fun selectedAmounts(): List<SelectedAmount> = transactions.value
        .filterIsInstance<Transaction>()
        .filter { it.id in selection.ids }
        .map { trn ->
            SelectedAmount(
                trn.type,
                trn.amount,
                accounts.value.firstOrNull { it.id == trn.accountId }?.currency?.takeIf { it.isNotBlank() }
                    ?: baseCurrency.value
            )
        }

    override fun onEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.Search -> {
                searchQuery.value = event.query
                runSearch()
            }

            is SearchEvent.SetTypes -> change { copy(types = event.types) }
            is SearchEvent.SetAccounts -> change { copy(accountIds = event.ids) }
            is SearchEvent.SetCategories -> change { copy(categoryIds = event.ids) }
            is SearchEvent.SetTags -> change { copy(tagIds = event.ids) }
            is SearchEvent.SetPeriod -> change { copy(period = event.period) }
            is SearchEvent.SetAmount -> change { copy(minAmount = event.min, maxAmount = event.max) }
            SearchEvent.ClearFilters -> change { SearchFilter() }
            is SearchEvent.RemoveRecent -> {
                recentSearches.remove(event.query)
                recent.value = recentSearches.all().toImmutableList()
            }

            SearchEvent.ClearRecent -> {
                recentSearches.clear()
                recent.value = persistentListOf()
            }

            is SearchEvent.SaveAsReport -> saveAsReport(event.name)
            is SearchEvent.ToggleSelect -> selection.toggle(event.id)
            SearchEvent.ClearSelection -> selection.clear()
            is SearchEvent.Bulk -> selection.run(event.change)
        }
    }

    private fun change(update: SearchFilter.() -> SearchFilter) {
        filter.value = filter.value.update()
        runSearch()
    }

    private fun saveAsReport(name: String) {
        val title = name.trim().ifEmpty { return }
        savedFilters.save(
            filter.value.toSaved(
                id = UUID.randomUUID().toString(),
                name = title,
                query = searchQuery.value,
                startDayOfMonth = fernContext.startDayOfMonth,
            )
        )
        saveMessage.value = R.string.search_saved_as_report
    }

    private fun runSearch(debounce: Boolean = true) {
        if (debounce) saveMessage.value = null
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounce) delay(DEBOUNCE_MILLIS) // typing: wait for a pause
            search()
        }
    }

    /** The search for what is typed and chosen now. Everything is read first and shown together. */
    private suspend fun search() {
        val query = searchQuery.value
        val chips = filter.value
        val base = baseCurrencyAct(Unit)
        var count = 0
        var notShown = 0
        val queryResult = traceAsync("FernSearch") {
            withContext(dispatchers.io) {
                val range = chips.period?.toRange(fernContext.startDayOfMonth, timeConverter, timeProvider)
                val transactionFilter = chips.toTransactionFilter(query, range)
                val amountContext = transactionFilter.amount?.let { amountContextLoader.load(base) }
                val page = transactionRepository.findPage(transactionFilter, amountContext, limit = MAX_RESULTS)
                count = page.total
                notShown = page.notShown
                trnsWithDateDivsAct(
                    TrnsWithDateDivsAct.Input(baseCurrency = base, transactions = page.transactions)
                ).toImmutableList()
            }
        }
        val allAccounts = accountsAct(Unit)
        val allCategories = categoryRepository.findAll().toImmutableList()
        val allTags = tagRepository.findAll().toImmutableList()
        // A currency without a rate is left out of an amount range, so say which (FIN-03).
        val missing = if (chips.minAmount != null || chips.maxAmount != null) {
            missingExchangeRatesAct(base, withExcluded = true).toImmutableList()
        } else {
            persistentListOf()
        }

        // No suspension from here: a newer search cannot slip in half-way, and a cancelled one stops here.
        currentCoroutineContext().ensureActive()
        transactions.value = queryResult
        resultsFor.value = query + chips
        selection.retain(queryResult.filterIsInstance<Transaction>().map { it.id })
        baseCurrency.value = base
        accounts.value = allAccounts
        categories.value = allCategories
        tags.value = allTags
        missingRates.value = missing
        notShownCount.value = notShown
        completedQuery = query
        completedCount = count
    }

    override fun onCleared() {
        // Leaving after a search that finished and found something: it is worth keeping.
        completedQuery?.takeIf { it.isNotBlank() && completedCount > 0 }?.let(recentSearches::add)
        super.onCleared()
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 150L

        /** A search lists at most this many rows; the screen says how many more matched (PERF-04). */
        const val MAX_RESULTS = 500
    }
}
