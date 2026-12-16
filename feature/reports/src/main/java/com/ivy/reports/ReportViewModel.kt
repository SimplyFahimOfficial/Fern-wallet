@file:Suppress("CyclomaticComplexMethod")

package com.ivy.reports

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewModelScope
import com.ivy.base.Toaster
import com.ivy.base.legacy.LegacyTransaction
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.base.legacy.stringRes
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.model.Category
import com.ivy.data.model.CategoryId
import com.ivy.data.model.Tag
import com.ivy.data.model.Transaction
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.TagRepository
import com.ivy.data.repository.TransactionRepository
import com.ivy.data.repository.mapper.TransactionMapper
import com.ivy.data.search.AmountContextLoader
import com.ivy.domain.bulk.SelectedAmount
import com.ivy.domain.insights.InsightsResult
import com.ivy.ui.selection.BulkActions
import com.ivy.ui.selection.SelectionHost
import com.ivy.domain.insights.InsightsSpan
import com.ivy.domain.insights.InsightsUseCase
import com.ivy.wallet.domain.action.viewmodel.home.ShouldHideBalanceAct
import com.ivy.data.search.SavedFilter
import com.ivy.data.search.SavedFilterStore
import com.ivy.domain.RootScreen
import com.ivy.domain.usecase.csv.ExportCsvUseCase
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.temp.toLegacy
import com.ivy.legacy.utils.getISOFormattedDateTime
import com.ivy.legacy.utils.scopedIOThread
import com.ivy.legacy.utils.timeNowUTC
import com.ivy.legacy.utils.toLowerCaseLocal
import com.ivy.legacy.utils.uiThread
import com.ivy.ui.ComposeViewModel
import com.ivy.ui.R
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import com.ivy.wallet.domain.action.transaction.CalcTrnsIncomeExpenseAct
import com.ivy.wallet.domain.action.transaction.TrnsWithDateDivsAct
import com.ivy.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.ivy.wallet.domain.pure.data.IncomeExpenseTransferPair
import com.ivy.legacy.domain.action.exchange.MissingExchangeRatesAct
import com.ivy.wallet.ui.theme.Gray
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

@Stable
@HiltViewModel
class ReportViewModel @Inject constructor(
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val transactionRepository: TransactionRepository,
    private val ivyContext: IvyWalletCtx,
    private val accountsAct: AccountsAct,
    private val missingExchangeRatesAct: MissingExchangeRatesAct,
    private val categoryRepository: CategoryRepository,
    private val trnsWithDateDivsAct: TrnsWithDateDivsAct,
    private val calcTrnsIncomeExpenseAct: CalcTrnsIncomeExpenseAct,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val transactionMapper: TransactionMapper,
    private val tagRepository: TagRepository,
    private val amountContextLoader: AmountContextLoader,
    private val savedFilterStore: SavedFilterStore,
    private val insightsUseCase: InsightsUseCase,
    private val shouldHideBalanceAct: ShouldHideBalanceAct,
    bulkActions: BulkActions,
    private val dataObserver: DataObserver,
    private val exportCsvUseCase: ExportCsvUseCase,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val toaster: Toaster,
) : ComposeViewModel<ReportScreenState, ReportScreenEvent>() {
    private val unSpecifiedCategory =
        Category(
            name = NotBlankTrimmedString.unsafe(stringRes(R.string.unspecified)),
            color = ColorInt(Gray.toArgb()),
            icon = null,
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )
    private var baseCurrency by mutableStateOf("")
    private var categories by mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private var historyIncomeExpense by mutableStateOf(IncomeExpenseTransferPair.zero())
    private var filter by mutableStateOf<ReportFilter?>(null)
    private var balance by mutableDoubleStateOf(0.0)
    private var projectedBalance by mutableDoubleStateOf(0.0)
    private var hasPlanned by mutableStateOf(false)
    private var income by mutableDoubleStateOf(0.0)
    private var expenses by mutableDoubleStateOf(0.0)
    private var upcomingIncome by mutableDoubleStateOf(0.0)
    private var upcomingExpenses by mutableDoubleStateOf(0.0)
    private var overdueIncome by mutableDoubleStateOf(0.0)
    private var overdueExpenses by mutableDoubleStateOf(0.0)
    private var history by mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private var upcomingTransactions by
    mutableStateOf<ImmutableList<LegacyTransaction>>(persistentListOf())
    private var overdueTransactions by
    mutableStateOf<ImmutableList<LegacyTransaction>>(persistentListOf())
    private var accounts by mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private var upcomingExpanded by mutableStateOf(false)
    private var overdueExpanded by mutableStateOf(false)
    private val reportGate = LoadGate()
    private val exportGate = LoadGate() // independent: an export never shows or hides the report's overlay
    private var accountIdFilters by mutableStateOf<ImmutableList<UUID>>(persistentListOf())
    private var transactions by mutableStateOf<ImmutableList<LegacyTransaction>>(persistentListOf())
    private var filterOverlayVisible by mutableStateOf(false)
    private var showTransfersAsIncExpCheckbox by mutableStateOf(false)
    private var treatTransfersAsIncExp by mutableStateOf(false)
    private var allTags by mutableStateOf<ImmutableList<Tag>>(persistentListOf())
    private var missingRates by mutableStateOf<ImmutableList<String>>(persistentListOf())
    private var savedFilters by mutableStateOf<ImmutableList<SavedFilter>>(persistentListOf())
    private var insights by mutableStateOf<InsightsResult?>(null)
    private var hideBalance by mutableStateOf(false)

    private val selection = SelectionHost(bulkActions, viewModelScope)
    private var tagSearchJob: Job? = null
    private val tagSearchDebounceTimeInMills: Long = 500

    // The report and the insights card each have one refresh at a time; a newer one replaces an older.
    private var reportJob: Job? = null

    // The filter last chosen, which a refresh reads again (the one on screen may still be loading). Every load takes a
    // token from [reportGate] when it starts, and only the load holding the latest one publishes its result or
    // owns the loading overlay, so an older, slower load never replaces a newer one.
    private var requestedFilter: ReportFilter? = null
    private var insightsJob: Job? = null

    init {
        // A committed bulk change, an Undo, an edit or a restore elsewhere: the report and the card both show it.
        viewModelScope.launch {
            dataObserver.writeEvents.collect {
                if (it == DataWriteEvent.TransactionsChanged || it == DataWriteEvent.AllDataChange) {
                    reportJob?.cancel()
                    reportJob = launch(Dispatchers.IO) { refreshReport() }
                    refreshInsights()
                }
            }
        }
    }

    @Composable
    override fun uiState(): ReportScreenState {
        LaunchedEffect(Unit) {
            start()
        }

        return ReportScreenState(
            categories = categories,
            accounts = accounts,
            accountIdFilters = accountIdFilters,
            balance = balance,
            projectedBalance = projectedBalance,
            hasPlanned = hasPlanned,
            baseCurrency = baseCurrency,
            expenses = expenses,
            filter = filter,
            filterOverlayVisible = filterOverlayVisible,
            history = history,
            income = income,
            loading = reportGate.loading || exportGate.loading,
            overdueExpanded = overdueExpanded,
            overdueExpenses = overdueExpenses,
            overdueIncome = overdueIncome,
            overdueTransactions = overdueTransactions,
            showTransfersAsIncExpCheckbox = showTransfersAsIncExpCheckbox,
            transactions = transactions,
            treatTransfersAsIncExp = treatTransfersAsIncExp,
            upcomingExpanded = upcomingExpanded,
            upcomingExpenses = upcomingExpenses,
            upcomingIncome = upcomingIncome,
            upcomingTransactions = upcomingTransactions,
            allTags = allTags,
            missingRates = missingRates,
            savedFilters = savedFilters,
            insights = insights,
            hideBalance = hideBalance,
            selectedIds = selection.ids,
            selectionTotal = selection.total { selectedAmounts() },
            selectionBusy = selection.busy,
        )
    }

    private fun selectedAmounts(): List<SelectedAmount> = history.filterIsInstance<LegacyTransaction>()
        .filter { it.id in selection.ids }
        .map { trn ->
            SelectedAmount(
                trn.type,
                trn.amount,
                accounts.firstOrNull { it.id == trn.accountId }?.currency?.takeIf { it.isNotBlank() } ?: baseCurrency
            )
        }

    override fun onEvent(event: ReportScreenEvent) {
        viewModelScope.launch(Dispatchers.Default) {
            when (event) {
                is ReportScreenEvent.OnFilter -> setFilter(event.filter ?: defaultFilter())
                is ReportScreenEvent.OnToggleSelect -> selection.toggle(event.id)
                ReportScreenEvent.OnClearSelection -> selection.clear()
                is ReportScreenEvent.OnBulk -> selection.run(event.change)
                is ReportScreenEvent.OnApplySavedFilter -> applySavedFilter(event.id)
                is ReportScreenEvent.OnSaveFilter -> saveCurrentFilter(event.name)
                is ReportScreenEvent.OnDeleteSavedFilter -> deleteSavedFilter(event.id)
                is ReportScreenEvent.OnExport -> export(event.context)
                is ReportScreenEvent.OnPayOrGet -> payOrGet(event.transaction)
                is ReportScreenEvent.SkipTransaction -> skipTransaction(event.transaction)
                is ReportScreenEvent.SkipTransactions -> skipTransactions(event.transactions)
                is ReportScreenEvent.OnPayOrGetLegacy -> payOrGetLegacy(event.transaction)
                is ReportScreenEvent.SkipTransactionLegacy -> skipTransactionLegacy(event.transaction)
                is ReportScreenEvent.SkipTransactionsLegacy -> skipTransactionsLegacy(event.transactions)
                is ReportScreenEvent.OnOverdueExpanded -> setOverdueExpandedValue(event.overdueExpanded)
                is ReportScreenEvent.OnUpcomingExpanded -> setUpcomingExpandedValue(event.upcomingExpanded)
                is ReportScreenEvent.OnFilterOverlayVisible -> setFilterOverlayVisibleValue(event.filterOverlayVisible)
                is ReportScreenEvent.OnTreatTransfersAsIncomeExpense -> onTreatTransfersAsIncomeExpense(
                    event.transfersAsIncomeExpense
                )

                is ReportScreenEvent.OnTagSearch -> onTagSearch(event.data)
            }
        }
    }

    private suspend fun onTagSearch(query: String) {
        withContext(Dispatchers.IO) {
            tagSearchJob?.cancelAndJoin()
            delay(tagSearchDebounceTimeInMills) // Debounce effect
            tagSearchJob = launch(Dispatchers.IO) {
                NotBlankTrimmedString.from(query.toLowerCaseLocal())
                    .fold(
                        ifRight = {
                            allTags =
                                tagRepository.findByText(text = it.value).toImmutableList()
                        },
                        ifLeft = {
                            allTags = tagRepository.findAll().toImmutableList()
                        }
                    )
            }
        }
    }

    private fun start() {
        viewModelScope.launch(Dispatchers.IO) {
            baseCurrency = baseCurrencyAct(Unit)
            accounts = accountsAct(Unit)
            categories =
                (listOf(unSpecifiedCategory) + categoryRepository.findAll()).toImmutableList()
            allTags = tagRepository.findAll().toImmutableList()
            savedFilters = savedFilterStore.all().toImmutableList()
            hideBalance = shouldHideBalanceAct(Unit)
            // Reports opens on this month, with every account and category (a filter you refine, not an empty page).
            if (filter == null) setFilter(defaultFilter())
            refreshInsights() // after the report itself: the card must not delay it
        }
    }

    private fun refreshInsights() {
        insightsJob?.cancel()
        insightsJob = viewModelScope.launch(Dispatchers.IO) { insights = loadInsights() }
    }

    /** The card at the top: net worth and its trend. A failure only hides the card; the report itself still loads. */
    private suspend fun loadInsights(): InsightsResult? = try {
        insightsUseCase.load(InsightsSpan.SixMonths, ivyContext.startDayOfMonth, baseCurrency)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        timber.log.Timber.e(e, "Loading the insights card failed")
        null
    }

    private fun defaultFilter(): ReportFilter = defaultReportFilter(
        baseCurrency = baseCurrency,
        accounts = accounts,
        categories = categories,
        startDayOfMonth = ivyContext.startDayOfMonth,
    )

    private suspend fun applySavedFilter(id: String) {
        val saved = savedFilters.firstOrNull { it.id == id } ?: return
        setFilter(
            saved.toReportFilter(
                baseCurrency = baseCurrency,
                accounts = accounts,
                categories = categories,
                unspecifiedCategoryId = unSpecifiedCategory.id.value,
                startDayOfMonth = ivyContext.startDayOfMonth,
            )
        )
    }

    private fun saveCurrentFilter(name: String) {
        val current = filter ?: return
        val title = name.trim().ifEmpty { return }
        savedFilterStore.save(
            current.toSaved(
                id = UUID.randomUUID().toString(),
                name = title,
                startDayOfMonth = ivyContext.startDayOfMonth,
                unspecifiedCategoryId = unSpecifiedCategory.id.value,
            )
        )
        savedFilters = savedFilterStore.all().toImmutableList()
    }

    private fun deleteSavedFilter(id: String) {
        savedFilterStore.delete(id)
        savedFilters = savedFilterStore.all().toImmutableList()
    }

    /** Shows [reportFilter]: a choice of the user (or a saved filter), which later refreshes then reload. */
    private suspend fun setFilter(reportFilter: ReportFilter?) {
        // An invalid draft (no account, no type) is refused before it can become the filter to refresh.
        if (reportFilter != null && !reportFilter.validate()) return
        val token = reportGate.begin { if (reportFilter != null) requestedFilter = reportFilter }
        load(reportFilter, token)
    }

    /** Reads the filter last chosen again, e.g. after a committed write, without choosing it again. */
    private suspend fun refreshReport() {
        var filter: ReportFilter? = null
        val token = reportGate.begin { filter = requestedFilter }
        if (filter == null) return reportGate.end(token)
        load(filter, token)
    }

    private suspend fun load(reportFilter: ReportFilter?, mine: Int): Unit = reportGate.track(mine) {
        scopedIOThread { scope ->
            if (!reportGate.isCurrent(mine)) return@scopedIOThread // superseded before any work
            if (reportFilter == null) {
                setReportValues(
                    income = 0.00,
                    expense = 0.00,
                    upcomingIncomeExpenseTransferPair = IncomeExpenseTransferPair.zero(),
                    overDueIncomeExpenseTransferPair = IncomeExpenseTransferPair.zero(),
                    history = persistentListOf(),
                    upcomingTransactions = persistentListOf(),
                    overdueTransactions = persistentListOf(),
                    reportFilter = filter,
                    accountIdFilters = persistentListOf(),
                    transactions = persistentListOf(),
                    balanceValue = 0.00
                )
                missingRates = persistentListOf()
                return@scopedIOThread
            }

            val tempAccounts = reportFilter.accounts
            val baseCurrency = baseCurrency
            val filteredCurrencies = tempAccounts
                .map { (it.currency?.takeIf { c -> c.isNotBlank() } ?: baseCurrency).trim().uppercase() }.toSet()
            val missing = missingExchangeRatesAct(baseCurrency, withExcluded = true)
                .filter { it in filteredCurrencies }.toImmutableList()
            reportGate.ifCurrent(mine) { missingRates = missing }

            val transactionsList = filterTransactions(
                baseCurrency = baseCurrency,
                accounts = tempAccounts,
                filter = reportFilter
            )
            // Superseded while querying: skip the conversion and aggregation.
            if (!reportGate.isCurrent(mine)) return@scopedIOThread

            // Settled transactions make the headline figures, the history and the pie chart (what Home and
            // Accounts count for the same accounts); planned ones have their own sections (see ReportFigures).
            val figures = reportFigures(
                transactions = transactionsList,
                now = timeProvider.utcNow(),
                sum = { trns ->
                    calcTrnsIncomeExpenseAct(
                        CalcTrnsIncomeExpenseAct.Input(
                            transactions = trns,
                            accounts = tempAccounts,
                            baseCurrency = baseCurrency
                        )
                    )
                }
            )

            val historyWithDateDividers = scope.async {
                trnsWithDateDivsAct(
                    TrnsWithDateDivsAct.Input(
                        baseCurrency = baseCurrency,
                        transactions = figures.settledTransactions
                    )
                )
            }

            val settled = figures.settled
            val tempIncome = settled.income.toDouble() +
                    if (treatTransfersAsIncExp) settled.transferIncome.toDouble() else 0.0

            val tempExpenses = settled.expense.toDouble() +
                    if (treatTransfersAsIncExp) settled.transferExpense.toDouble() else 0.0

            val accountIds = reportFilter.accounts.map { it.id }.toImmutableList()
            val shown = historyWithDateDividers.await().toImmutableList()
            if (!reportGate.isCurrent(mine)) return@scopedIOThread // skip the per-row conversion below
            val upcoming = figures.upcomingTransactions.map { it.toLegacy(transactionMapper) }.toImmutableList()
            val overdue = figures.overdueTransactions.map { it.toLegacy(transactionMapper) }.toImmutableList()
            val settledTransactions = figures.settledTransactions
                .map { it.toLegacy(transactionMapper) }.toImmutableList()
            // Checked and published together: a newer load cannot start between the two.
            reportGate.ifCurrent(mine) {
                historyIncomeExpense = settled
                setReportValues(
                    income = tempIncome,
                    expense = tempExpenses,
                    upcomingIncomeExpenseTransferPair = figures.upcoming,
                    overDueIncomeExpenseTransferPair = figures.overdue,
                    history = shown,
                    upcomingTransactions = upcoming,
                    overdueTransactions = overdue,
                    reportFilter = reportFilter,
                    accountIdFilters = accountIds,
                    transactions = settledTransactions,
                    balanceValue = figures.balance.toDouble(),
                    projectedBalanceValue = figures.projectedBalance.toDouble(),
                    hasPlannedValue = figures.hasPlanned,
                )
            }
        }
    }

    private fun setReportValues(
        income: Double,
        expense: Double,
        upcomingIncomeExpenseTransferPair: IncomeExpenseTransferPair,
        overDueIncomeExpenseTransferPair: IncomeExpenseTransferPair,
        history: ImmutableList<TransactionHistoryItem>,
        upcomingTransactions: ImmutableList<LegacyTransaction>,
        overdueTransactions: ImmutableList<LegacyTransaction>,
        reportFilter: ReportFilter? = null,
        accountIdFilters: ImmutableList<UUID>,
        transactions: ImmutableList<LegacyTransaction>,
        balanceValue: Double,
        projectedBalanceValue: Double = balanceValue,
        hasPlannedValue: Boolean = false,
    ) {
        this.income = income
        this.expenses = expense
        this.upcomingExpenses = upcomingIncomeExpenseTransferPair.expense.toDouble()
        this.upcomingIncome = upcomingIncomeExpenseTransferPair.income.toDouble()
        this.overdueIncome = overDueIncomeExpenseTransferPair.income.toDouble()
        this.overdueExpenses = overDueIncomeExpenseTransferPair.expense.toDouble()
        this.history = history
        selection.retain(history.filterIsInstance<LegacyTransaction>().map { it.id })
        this.upcomingTransactions = upcomingTransactions
        this.overdueTransactions = overdueTransactions
        // `accounts` stays every account: it is what the filter chooses from and what rows look their account up in.
        this.filter = reportFilter
        this.accountIdFilters = accountIdFilters
        this.transactions = transactions
        this.balance = balanceValue
        this.projectedBalance = projectedBalanceValue
        this.hasPlanned = hasPlannedValue
        this.showTransfersAsIncExpCheckbox =
            reportFilter?.trnTypes?.contains(TransactionType.TRANSFER) ?: false
    }

    /**
     * One parameterized query for the whole filter (NEW-04, see [toTransactionFilter]); rows of an account
     * whose currency has no usable rate are never in an amount range.
     */
    private suspend fun filterTransactions(
        baseCurrency: String,
        @Suppress("UNUSED_PARAMETER") accounts: List<Account>,
        filter: ReportFilter,
    ): ImmutableList<Transaction> {
        val range = filter.period?.toRange(ivyContext.startDayOfMonth, timeConverter, timeProvider)
        val transactionFilter = filter.toTransactionFilter(range, unSpecifiedCategory.id.value)
        val amountContext = transactionFilter.amount?.let { amountContextLoader.load(baseCurrency) }
        return transactionRepository.findAll(transactionFilter, amountContext).toImmutableList()
    }

    private suspend fun export(context: Context) {
        val filter = filter ?: return
        if (!filter.validate()) return

        ivyContext.createNewFile(
            "FernWalletReport-${
                timeNowUTC().getISOFormattedDateTime()
            }.csv"
        ) { fileUri ->
            viewModelScope.launch {
                val token = exportGate.begin()
                exportGate.track(token) {
                    exportCsvUseCase.exportToFile(
                        outputFile = fileUri,
                        exportScope = {
                            filterTransactions(
                                baseCurrency = baseCurrency,
                                accounts = accounts,
                                filter = filter
                            )
                        }
                    ).fold(
                        ifLeft = { toaster.show(R.string.export_failed) },
                        ifRight = { (context as RootScreen).shareCSVFile(fileUri = fileUri) },
                    )
                }
            }
        }
    }

    private fun setUpcomingExpandedValue(expanded: Boolean) {
        upcomingExpanded = expanded
    }

    private fun setOverdueExpandedValue(expanded: Boolean) {
        overdueExpanded = expanded
    }

    private suspend fun payOrGet(transaction: Transaction) {
        uiThread {
            plannedPaymentsLogic.payOrGet(
                transaction = transaction
            ) {
                start()
                refreshReport()
            }
        }
    }

    @Deprecated("Uses legacy Transaction")
    private suspend fun payOrGetLegacy(transaction: com.ivy.base.legacy.Transaction) {
        uiThread {
            plannedPaymentsLogic.payOrGetLegacy(transaction = transaction) {
                start()
                refreshReport()
            }
        }
    }

    private fun setFilterOverlayVisibleValue(visible: Boolean) {
        filterOverlayVisible = visible
    }

    private fun onTreatTransfersAsIncomeExpense(transfersAsIncExp: Boolean) {
        income = historyIncomeExpense.income.toDouble() +
                if (transfersAsIncExp) historyIncomeExpense.transferIncome.toDouble() else 0.0
        expenses = historyIncomeExpense.expense.toDouble() +
                if (transfersAsIncExp) historyIncomeExpense.transferExpense.toDouble() else 0.0
        treatTransfersAsIncExp = transfersAsIncExp
    }

    private suspend fun skipTransaction(transaction: Transaction) {
        uiThread {
            plannedPaymentsLogic.payOrGet(
                transaction = transaction,
                skipTransaction = true
            ) {
                start()
                refreshReport()
            }
        }
    }

    @Deprecated("Uses legacy Transaction")
    private suspend fun skipTransactionLegacy(transaction: com.ivy.base.legacy.Transaction) {
        uiThread {
            plannedPaymentsLogic.payOrGetLegacy(
                transaction = transaction,
                skipTransaction = true
            ) {
                start()
                refreshReport()
            }
        }
    }

    private suspend fun skipTransactions(transactions: List<Transaction>) {
        uiThread {
            plannedPaymentsLogic.payOrGet(
                transactions = transactions,
                skipTransaction = true
            ) {
                start()
                refreshReport()
            }
        }
    }

    @Deprecated("Uses legacy Transaction")
    private suspend fun skipTransactionsLegacy(transactions: List<com.ivy.base.legacy.Transaction>) {
        uiThread {
            plannedPaymentsLogic.payOrGetLegacy(
                transactions = transactions,
                skipTransaction = true
            ) {
                start()
                refreshReport()
            }
        }
    }
}