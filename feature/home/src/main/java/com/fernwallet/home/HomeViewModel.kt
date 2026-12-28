package com.fernwallet.home

import com.fernwallet.base.trace.traceAsync
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.frp.fixUnit
import com.fernwallet.frp.then
import com.fernwallet.frp.thenInvokeAfter
import com.fernwallet.home.customerjourney.CustomerJourneyCardModel
import com.fernwallet.home.customerjourney.CustomerJourneyCardsProvider
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.BufferInfo
import com.fernwallet.legacy.data.LegacyDueSection
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.data.model.toUTCCloseTimeRange
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.Settings
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.domain.action.settings.UpdateSettingsAct
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.legacy.domain.ledger.missingRatesOf
import com.fernwallet.legacy.utils.dateNowUTC
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.navigation.BalanceScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.global.StartDayOfMonthAct
import com.fernwallet.wallet.domain.action.settings.CalcBufferDiffAct
import com.fernwallet.wallet.domain.action.settings.SettingsAct
import com.fernwallet.wallet.domain.action.transaction.HistoryWithDateDivsAct
import com.fernwallet.wallet.domain.action.viewmodel.home.HasTrnsAct
import com.fernwallet.wallet.domain.action.viewmodel.home.OverdueAct
import com.fernwallet.wallet.domain.action.viewmodel.home.UpcomingAct
import com.fernwallet.wallet.domain.action.viewmodel.home.UpdateAccCacheAct
import com.fernwallet.wallet.domain.action.viewmodel.home.UpdateCategoriesCacheAct
import com.fernwallet.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import com.fernwallet.wallet.domain.pure.data.IncomeExpensePair
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject
import com.fernwallet.data.DataObserver
import com.fernwallet.data.datasource.SupportCardsDataSource
import com.fernwallet.data.datasource.SupportCardsPrefs
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.refreshWidget
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.ui.R
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.ui.notice.NoticeController
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Stable
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val fernContext: FernWalletCtx,
    private val nav: Navigation,
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val customerJourneyLogic: CustomerJourneyCardsProvider,
    private val historyWithDateDivsAct: HistoryWithDateDivsAct,
    private val ledger: Ledger,
    private val settingsAct: SettingsAct,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val calcBufferDiffAct: CalcBufferDiffAct,
    private val upcomingAct: UpcomingAct,
    private val overdueAct: OverdueAct,
    private val hasTrnsAct: HasTrnsAct,
    private val startDayOfMonthAct: StartDayOfMonthAct,
    private val updateSettingsAct: UpdateSettingsAct,
    private val updateAccCacheAct: UpdateAccCacheAct,
    private val updateCategoriesCacheAct: UpdateCategoriesCacheAct,
    private val transactionMapper: TransactionMapper,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val dataObserver: DataObserver,
    private val transactionRepo: TransactionRepository,
    private val undoController: NoticeController,
    private val sharedPrefs: SharedPrefs,
    private val supportCardsDataSource: SupportCardsDataSource,
    @ApplicationContext appContext: Context,
) : ComposeViewModel<HomeState, HomeEvent>() {
    // When the app was last installed or updated. The one-time cards come back whenever it changes,
    // which a version code can't promise: test builds and re-installs keep the same one.
    @Suppress("DEPRECATION") // the Flags overload needs API 33; this works on every supported version
    private val installStamp = appContext.packageManager
        .getPackageInfo(appContext.packageName, 0).lastUpdateTime

    // Events and data writes both reload; one at a time, so an older run can't overwrite a newer one.
    private val reloadLock = Mutex()

    // A reload must not undo a theme chosen here: neither one that read the settings before the choice (the count),
    // nor one that reads them before the choice is saved.
    private var themeChoices = 0
    private var unsavedTheme: Theme? = null

    init {
        // e.g. a deleted transaction restored by Undo while Home is already showing.
        viewModelScope.launch {
            // Writes that arrive during a reload are answered by one more reload, not one each.
            dataObserver.writeEvents
                .filter { it is DataWriteEvent.TransactionsChanged }
                .conflate()
                .collect { reload() }
        }
    }

    private var currentTheme by mutableStateOf(Theme.AUTO)
    private var name by mutableStateOf("")
    private var period by mutableStateOf(fernContext.selectedPeriod)
    private var baseData by mutableStateOf(
        AppBaseData(
            baseCurrency = "",
            accounts = persistentListOf(),
            categories = persistentListOf()
        )
    )
    private var history by mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private var stats by mutableStateOf(IncomeExpensePair.zero())
    private var balance by mutableStateOf(BigDecimal.ZERO)
    private var buffer by mutableStateOf(
        BufferInfo(
            amount = BigDecimal.ZERO,
            bufferDiff = BigDecimal.ZERO,
        )
    )
    private var upcoming by mutableStateOf(
        LegacyDueSection(
            trns = persistentListOf(),
            stats = IncomeExpensePair.zero(),
            expanded = false,
        )
    )
    private var overdue by mutableStateOf(
        LegacyDueSection(
            trns = persistentListOf(),
            stats = IncomeExpensePair.zero(),
            expanded = false,
        )
    )
    private var customerJourneyCards by
    mutableStateOf<ImmutableList<CustomerJourneyCardModel>>(persistentListOf())
    private var expanded by mutableStateOf(true)
    private var celebrateSavingsGoal by mutableStateOf(false)

    private var isLoaded by mutableStateOf(false)
    private var missingRates by mutableStateOf<ImmutableList<String>>(persistentListOf())

    /** null until the stored values are read, so a dismissed card never flashes in. */
    private var supportCardsPrefs by mutableStateOf<SupportCardsPrefs?>(null)

    init {
        viewModelScope.launch { supportCardsDataSource.prefs.collect { supportCardsPrefs = it } }
    }

    @Composable
    override fun uiState(): HomeState {
        LaunchedEffect(Unit) {
            start()
        }

        return HomeState(
            theme = getTheme(),
            name = getName(),
            period = getPeriod(),
            baseData = getBaseData(),
            history = getHistory(),
            stats = getStats(),
            balance = getBalance(),
            buffer = getBuffer(),
            upcoming = getUpcoming(),
            overdue = getOverdue(),
            customerJourneyCards = getCustomerJourneyCards(),
            expanded = getExpanded(),
            celebrateSavingsGoal = celebrateSavingsGoal,
            supportCards = supportCardsUi(supportCardsPrefs, installStamp),
            isLoaded = isLoaded,
            missingRates = missingRates,
        )
    }

    @Composable
    private fun getTheme(): Theme {
        return currentTheme
    }

    @Composable
    private fun getName(): String {
        return name
    }

    @Composable
    private fun getPeriod(): TimePeriod {
        return period
    }

    @Composable
    private fun getBaseData(): AppBaseData {
        return baseData
    }

    @Composable
    private fun getHistory(): ImmutableList<TransactionHistoryItem> {
        return history
    }

    @Composable
    private fun getStats(): IncomeExpensePair {
        return stats
    }

    @Composable
    private fun getBalance(): BigDecimal {
        return balance
    }

    @Composable
    private fun getBuffer(): BufferInfo {
        return buffer
    }

    @Composable
    private fun getUpcoming(): LegacyDueSection {
        return upcoming
    }

    @Composable
    private fun getOverdue(): LegacyDueSection {
        return overdue
    }

    @Composable
    private fun getCustomerJourneyCards(): ImmutableList<CustomerJourneyCardModel> {
        return customerJourneyCards
    }

    @Composable
    private fun getExpanded(): Boolean {
        return expanded
    }

    // One branch per event: the complexity is the dispatch table, not logic.
    @Suppress("CyclomaticComplexMethod")
    override fun onEvent(event: HomeEvent) {
        viewModelScope.launch {
            when (event) {
                HomeEvent.BalanceClick -> onBalanceClick()
                is HomeEvent.PayOrGetPlanned -> payOrGetPlanned(event.transaction)
                is HomeEvent.SkipPlanned -> skipPlanned(event.transaction)
                is HomeEvent.SkipAllPlanned -> skipAllPlanned(event.transactions)
                is HomeEvent.SetPeriod -> setPeriod(event.period)
                HomeEvent.SelectNextMonth -> onSelectNextMonth()
                HomeEvent.SelectPreviousMonth -> onSelectPreviousMonth()
                is HomeEvent.SetUpcomingExpanded -> setUpcomingExpanded(event.expanded)
                is HomeEvent.SetOverdueExpanded -> setOverdueExpanded(event.expanded)
                is HomeEvent.SetBuffer -> setBuffer(event.buffer)
                is HomeEvent.SetCurrency -> setCurrency(event.currency).fixUnit()
                HomeEvent.SwitchTheme -> switchTheme()
                is HomeEvent.SetDarkMode -> setDarkMode(event.dark)
                is HomeEvent.DismissCustomerJourneyCard -> dismissCustomerJourneyCard(event.card)
                is HomeEvent.SetExpanded -> setExpanded(event.expanded)
                HomeEvent.Refresh -> start()
                is HomeEvent.DeleteTransaction -> deleteTransaction(event.transaction)
                HomeEvent.ToggleHideBalance -> toggleHideBalance()
                HomeEvent.SavingsGoalCelebrated -> savingsGoalCelebrated()
                HomeEvent.DismissHelpCard -> supportCardsDataSource.dismissHelpCard(installStamp)
                HomeEvent.DismissSupportCard -> supportCardsDataSource.dismissSupportCard(installStamp)
            }
        }
    }

    private suspend fun start() {
        suspend {
            val startDay = startDayOfMonthAct(Unit)
            fernContext.initSelectedPeriodInMemory(
                startDayOfMonth = startDay
            )
        } thenInvokeAfter ::reload
    }

    // -----------------------------------------------------------------------------------
    private suspend fun reload(
        timePeriod: TimePeriod = fernContext.selectedPeriod
    ) = reloadLock.withLock { traceAsync("FernHomeReload") { reloadPipeline(timePeriod) } }

    private suspend fun reloadPipeline(
        timePeriod: TimePeriod
    ): Unit = suspend {
        val choicesBefore = themeChoices
        val settings = settingsAct(Unit)
        val theme = unsavedTheme ?: if (choicesBefore == themeChoices) settings.theme else currentTheme

        currentTheme = theme
        name = settings.name
        period = timePeriod

        // This method is used to restore the theme when user imports locally backed up data
        fernContext.switchTheme(theme = theme)

        Pair(
            settings,
            period.toRange(
                startDateOfMonth = fernContext.startDayOfMonth,
                timeConverter = timeConverter,
                timeProvider = timeProvider
            ).toUTCCloseTimeRange()
        )
    } then ::loadAppBaseData then ::loadIncomeExpenseBalance then
            ::loadBuffer then ::loadTrnHistory then
            ::loadDueTrns thenInvokeAfter ::loadCustomerJourney

    private suspend fun loadAppBaseData(
        input: Pair<Settings, ClosedTimeRange>
    ): Triple<Settings, ClosedTimeRange, List<Account>> =
        suspend {} then accountsAct then updateAccCacheAct then { accounts ->
            accounts
        } then { accounts ->
            val retrievedCategories = categoryRepository.findAll()
            val categories = updateCategoriesCacheAct(retrievedCategories)
            accounts to categories
        } thenInvokeAfter { (accounts, categories) ->
            val (settings, timeRange) = input

            baseData = AppBaseData(
                baseCurrency = settings.baseCurrency,
                categories = categories.toImmutableList(),
                accounts = accounts.toImmutableList()
            )

            Triple(settings, timeRange, accounts)
        }

    private suspend fun loadIncomeExpenseBalance(
        input: Triple<Settings, ClosedTimeRange, List<Account>>
    ): Triple<Settings, ClosedTimeRange, BigDecimal> {
        val (settings, timeRange, _) = input

        // One ledger load for the balance, the period's income and expense, and the notice.
        val ledgerSnapshot = ledger.load(settings.baseCurrency, timeRange)
        // The currency the ledger calculated in (the committed setting): it labels these totals and
        // is what everything after this step is converted to.
        val base = ledgerSnapshot.baseCurrency
        baseData = baseData.copy(baseCurrency = base)
        val total = ledgerSnapshot.balance()
        val income = ledgerSnapshot.income()
        val expense = ledgerSnapshot.expense()

        balance = total.amount
        stats = IncomeExpensePair(income = income.amount, expense = expense.amount)
        missingRates = missingRatesOf(total, income, expense).toImmutableList()

        return Triple(settings.copy(baseCurrency = base), timeRange, total.amount)
    }

    private suspend fun loadBuffer(
        input: Triple<Settings, ClosedTimeRange, BigDecimal>
    ): Pair<String, ClosedTimeRange> {
        val (settings, timeRange, balance) = input

        buffer = BufferInfo(
            amount = settings.bufferAmount,
            bufferDiff = calcBufferDiffAct(
                CalcBufferDiffAct.Input(
                    balance = balance,
                    buffer = settings.bufferAmount
                )
            )
        )

        val goal = settings.bufferAmount
        val celebrated = ioThread { sharedPrefs.getString(SharedPrefs.SAVINGS_GOAL_CELEBRATED, null) }
        celebrateSavingsGoal = goal > BigDecimal.ZERO && balance >= goal &&
            celebrated != goal.stripTrailingZeros().toPlainString()

        return settings.baseCurrency to timeRange
    }

    private suspend fun savingsGoalCelebrated() {
        celebrateSavingsGoal = false
        val goal = buffer.amount.stripTrailingZeros().toPlainString()
        ioThread { sharedPrefs.putString(SharedPrefs.SAVINGS_GOAL_CELEBRATED, goal) }
    }

    private suspend fun loadTrnHistory(
        input: Pair<String, ClosedTimeRange>
    ): Pair<String, ClosedTimeRange> {
        val (baseCurrency, timeRange) = input

        history = historyWithDateDivsAct(
            HistoryWithDateDivsAct.Input(
                range = timeRange,
                baseCurrency = baseCurrency
            )
        )

        return baseCurrency to timeRange
    }

    private suspend fun loadDueTrns(
        input: Pair<String, ClosedTimeRange>
    ): Unit = suspend {
        UpcomingAct.Input(baseCurrency = input.first, range = input.second)
    } then upcomingAct then { result ->
        upcoming = LegacyDueSection(
            trns = with(transactionMapper) {
                result.upcomingTrns.map {
                    it.toEntity().toLegacyDomain()
                }.toImmutableList()
            },
            stats = result.upcoming,
            expanded = upcoming.expanded
        )
    } then {
        OverdueAct.Input(baseCurrency = input.first, toRange = input.second.to)
    } then overdueAct thenInvokeAfter { result ->
        overdue = LegacyDueSection(
            trns = with(transactionMapper) {
                result.overdueTrns.map {
                    it.toEntity().toLegacyDomain()
                }.toImmutableList()
            },
            stats = result.overdue,
            expanded = overdue.expanded
        )
    }

    private suspend fun loadCustomerJourney(unit: Unit) {
        customerJourneyCards = ioThread {
            customerJourneyLogic.loadCards().toImmutableList()
        }
        isLoaded = true // the last step of a reload
    }
// -----------------------------------------------------------------

    private fun setUpcomingExpanded(expanded: Boolean) {
        upcoming = upcoming.copy(expanded = expanded)
    }

    private fun setOverdueExpanded(expanded: Boolean) {
        overdue = overdue.copy(expanded = expanded)
    }

    private suspend fun onBalanceClick() {
        val hasTransactions = hasTrnsAct(Unit)
        if (hasTransactions) {
            // has transactions show him "Balance" screen
            nav.navigateTo(BalanceScreen)
        } else {
            // doesn't have transactions lead him to adjust balance
            fernContext.selectMainTab(MainTab.ACCOUNTS)
            nav.navigateTo(MainScreen)
        }
    }

    // Same restorable delete + Undo as the edit screen.
    private suspend fun deleteTransaction(transaction: Transaction) {
        val deleted = transactionRepo.deleteByIdRestorable(TransactionId(transaction.id))
        reload()
        if (deleted != null) {
            undoController.show(text = R.string.transaction_deleted) {
                deleted.restore()
                dataObserver.post(DataWriteEvent.TransactionsChanged)
                true
            }
        }
    }

    // The setting only; showing a hidden amount for a moment is `AmountPrivacy`'s, shared with every screen.
    private suspend fun toggleHideBalance() {
        ioThread {
            val hidden = sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false)
            sharedPrefs.putBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, !hidden)
        }
        refreshWidget(WalletBalanceWidgetReceiver::class.java) // the widget follows "Hide balance"
    }

    private suspend fun switchTheme() {
        applyTheme(settingsAct.getSettingsWithNextTheme().theme)
    }

    private suspend fun setDarkMode(dark: Boolean) {
        // Which dark theme to return to is recorded by UpdateSettingsAct, whoever chose it.
        val theme = when {
            !dark -> Theme.LIGHT
            sharedPrefs.getBoolean(SharedPrefs.DARK_WAS_AMOLED, false) -> Theme.AMOLED_DARK
            else -> Theme.DARK
        }
        applyTheme(theme)
    }

    private suspend fun applyTheme(theme: Theme) {
        val choice = ++themeChoices
        unsavedTheme = theme
        // Applied before anything suspends: the reveal animation draws it in the next frame.
        fernContext.switchTheme(theme)
        currentTheme = theme
        try {
            updateSettingsAct(settingsAct.getSettings().copy(theme = theme))
        } finally {
            if (choice == themeChoices) unsavedTheme = null
        }
    }

    private fun setBuffer(newBuffer: Double) {
        viewModelScope.launch {
            val currentSettings =
                settingsAct.getSettings().copy(bufferAmount = newBuffer.toBigDecimal())
            updateSettingsAct(currentSettings)
            buffer = buffer.copy(amount = currentSettings.bufferAmount)
        }
    }

    private suspend fun setCurrency(newCurrency: String) = settingsAct then {
        it.copy(
            baseCurrency = newCurrency
        )
    } then updateSettingsAct then {
        reload()
    }

    private suspend fun payOrGetPlanned(transaction: Transaction) {
        plannedPaymentsLogic.payOrGetLegacy(
            transaction = transaction,
            skipTransaction = false
        ) {
            reload()
        }
    }

    private suspend fun skipPlanned(transaction: Transaction) {
        plannedPaymentsLogic.payOrGetLegacy(
            transaction = transaction,
            skipTransaction = true
        ) {
            reload()
        }
    }

    private suspend fun skipAllPlanned(transactions: List<Transaction>) {
        plannedPaymentsLogic.payOrGetLegacy(
            transactions = transactions,
            skipTransaction = true
        ) {
            reload()
        }
    }

    private suspend fun dismissCustomerJourneyCard(card: CustomerJourneyCardModel) = suspend {
        customerJourneyLogic.dismissCard(card)
    } thenInvokeAfter {
        reload()
    }

    private suspend fun onSelectNextMonth() {
        // The requested month, not the shown one, which waits for its data.
        val requested = fernContext.selectedPeriod
        val year = requested.year ?: dateNowUTC().year
        val period = requested.month?.incrementMonthPeriod(fernContext, 1L, year = year)
        if (period != null) {
            setPeriod(period)
        }
    }

    private suspend fun onSelectPreviousMonth() {
        // The requested month, not the shown one, which waits for its data.
        val requested = fernContext.selectedPeriod
        val year = requested.year ?: dateNowUTC().year
        val period = requested.month?.incrementMonthPeriod(fernContext, -1L, year = year)
        if (period != null) {
            setPeriod(period)
        }
    }

    private suspend fun setPeriod(period: TimePeriod) {
        reload(period)
    }

    @JvmName("setExpandedMethod")
    private fun setExpanded(expanded: Boolean) {
        this.expanded = expanded
    }
}
