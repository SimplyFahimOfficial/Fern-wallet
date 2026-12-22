package com.fernwallet.home

import androidx.compose.runtime.CompositionLocalProvider
import com.fernwallet.legacy.ui.component.account.LocalAccountColorsInTransactions
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.base.legacy.stringRes
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.frp.forward
import com.fernwallet.frp.then2
import com.fernwallet.home.Constants.SWIPE_HORIZONTAL_THRESHOLD
import com.fernwallet.home.customerjourney.CustomerJourney
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import com.fernwallet.home.customerjourney.CustomerJourneyCardModel
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.BufferInfo
import com.fernwallet.legacy.data.LegacyDueSection
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.data.model.Month
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.ui.component.account.LocalCompactTransactionRows
import com.fernwallet.legacy.ui.component.transaction.TransactionsDividerLine
import com.fernwallet.legacy.ui.component.transaction.transactions
import com.fernwallet.legacy.ui.component.transaction.HistoryMotion
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import com.fernwallet.legacy.utils.horizontalSwipeListener
import com.fernwallet.legacy.utils.rememberSwipeListenerState
import com.fernwallet.legacy.utils.verticalSwipeListener
import com.fernwallet.navigation.FernPreview
import com.fernwallet.navigation.ReportScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.amount.ProvideAmountPrivacy
import com.fernwallet.ui.rememberScrollPositionListState
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.domain.data.TransactionHistoryDateDivider
import com.fernwallet.wallet.domain.pure.data.IncomeExpensePair
import com.fernwallet.wallet.ui.theme.modal.BufferModal
import com.fernwallet.wallet.ui.theme.modal.BufferModalData
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModal
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModalData
import com.fernwallet.wallet.ui.theme.modal.CurrencyModal
import com.fernwallet.wallet.ui.theme.modal.DeleteModal
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.HomeTab(
    modifier: Modifier = Modifier,
    selected: Boolean = true,
    onBarsVisibleChange: (Boolean) -> Unit = {},
) {
    val viewModel: HomeViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()

    // Tells the system (and the startup benchmark: timeToFullDisplayMs) when the first load is on screen.
    ReportDrawnWhen { uiState.isLoaded }

    var wasHidden by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (!selected) wasHidden = true else if (wasHidden) viewModel.onEvent(HomeEvent.Refresh)
    }

    HomeUi(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        modifier = modifier,
        onBarsVisibleChange = onBarsVisibleChange,
        tabSelected = selected,
    )
}

@Suppress("LongMethod")
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.HomeUi(
    uiState: HomeState,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
    // Only used by previews / screenshot tests to render an overlay in its open state.
    initialPeriodModalOpen: Boolean = false,
    initialMoreMenuExpanded: Boolean? = null,
    onBarsVisibleChange: (Boolean) -> Unit = {},
    // Home is kept composed under other tabs; its hub chevron only belongs to Home.
    tabSelected: Boolean = true,
    // Screenshot/sample surfaces should render settled rows; the real Home tab animates its first load.
    animateInitialHistory: Boolean = true,
) {
    val fernContext = fernWalletCtx()

    var bufferModalData: BufferModalData? by remember { mutableStateOf(null) }
    var currencyModalVisible by remember { mutableStateOf(false) }
    var choosePeriodModal: ChoosePeriodModalData? by remember {
        mutableStateOf(
            if (initialPeriodModalOpen) ChoosePeriodModalData(period = uiState.period) else null
        )
    }
    var moreMenuExpanded by remember {
        mutableStateOf(initialMoreMenuExpanded ?: fernContext.moreMenuExpanded)
    }
    var skipAllModalVisible by remember { mutableStateOf(false) }
    val setMoreMenuExpanded = { expanded: Boolean ->
        moreMenuExpanded = expanded
        fernContext.setMoreMenuExpanded(expanded)
    }

    val baseCurrency = uiState.baseData.baseCurrency
    // One source for what is hidden and for showing it for a moment, shared with every other screen.
    val privacy = LocalAmountPrivacy.current
    val hideBalance = privacy.balanceHidden
    val hideIncome = privacy.incomeHidden

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalSwipeListener(
                sensitivity = Constants.SWIPE_DOWN_THRESHOLD_OPEN_MORE_MENU,
                state = rememberSwipeListenerState(),
                onSwipeDown = {
                    setMoreMenuExpanded(true)
                }
            )
            .horizontalSwipeListener(
                sensitivity = SWIPE_HORIZONTAL_THRESHOLD,
                state = rememberSwipeListenerState(),
                onSwipeLeft = {
                    fernContext.selectMainTab(MainTab.ACCOUNTS)
                },
                onSwipeRight = {
                    fernContext.selectMainTab(MainTab.ACCOUNTS)
                }
            )
    ) {
        val listState = rememberScrollPositionListState(
            key = "home_lazy_column",
            initialFirstVisibleItemIndex = fernContext.transactionsListState
                ?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = fernContext.transactionsListState
                ?.firstVisibleItemScrollOffset ?: 0
        )

        HomeHeader(
            expanded = uiState.expanded,
            name = uiState.name,
            period = uiState.period,
            currency = baseCurrency,
            balance = uiState.balance.toDouble(),
            hideBalance = hideBalance,

            onShowMonthModal = {
                choosePeriodModal = ChoosePeriodModalData(
                    period = uiState.period
                )
            },
            onBalanceClick = {
                onEvent(HomeEvent.BalanceClick)
            },
            onHiddenBalanceClick = privacy::revealBalance,
            onSelectNextMonth = {
                onEvent(HomeEvent.SelectNextMonth)
            },
            onSelectPreviousMonth = {
                onEvent(HomeEvent.SelectPreviousMonth)
            }
        )

        HomeLazyColumn(
            hideBalance = hideBalance,
            hideIncome = hideIncome,
            onSetExpand = {
                onEvent(HomeEvent.SetExpanded(it))
            },
            balance = uiState.balance,
            onOpenMoreMenu = {
                setMoreMenuExpanded(true)
            },
            onBalanceClick = {
                onEvent(HomeEvent.BalanceClick)
            },
            onHiddenBalanceClick = privacy::revealBalance,
            onHiddenIncomeClick = privacy::revealIncome,

            period = uiState.period,
            listState = listState,

            baseData = uiState.baseData,

            upcoming = uiState.upcoming,
            overdue = uiState.overdue,

            stats = uiState.stats,
            history = uiState.history,

            customerJourneyCards = uiState.customerJourneyCards,
            missingRates = uiState.missingRates,

            onPayOrGet = forward<Transaction>() then2 {
                HomeEvent.PayOrGetPlanned(it)
            } then2 onEvent,
            onDismiss = forward<CustomerJourneyCardModel>() then2 {
                HomeEvent.DismissCustomerJourneyCard(it)
            } then2 onEvent,
            onSkipTransaction = forward<Transaction>() then2 {
                HomeEvent.SkipPlanned(it)
            } then2 onEvent,
            setUpcomingExpanded = forward<Boolean>() then2 {
                HomeEvent.SetUpcomingExpanded(it)
            } then2 onEvent,
            setOverdueExpanded = forward<Boolean>() then2 {
                HomeEvent.SetOverdueExpanded(it)
            } then2 onEvent,
            onSkipAllTransactions = {
                skipAllModalVisible = true
            },
            onBarsVisibleChange = onBarsVisibleChange,
            onDeleteTransaction = { onEvent(HomeEvent.DeleteTransaction(it)) },
            // While a hidden balance is shown for a moment the eye hides it again; otherwise it flips the setting.
            onToggleHideBalance = {
                if (privacy.peekingBalance) privacy.concealAll() else onEvent(HomeEvent.ToggleHideBalance)
            },
            animateInitialHistory = animateInitialHistory,
        )
    }

    MoreMenu(
        expanded = moreMenuExpanded,
        theme = uiState.theme,
        balance = uiState.balance.toDouble(),
        currency = baseCurrency,
        buffer = uiState.buffer.amount.toDouble(),
        hideBalance = hideBalance,
        onSwitchTheme = {
            onEvent(HomeEvent.SwitchTheme)
        },
        setExpanded = setMoreMenuExpanded,
        onBufferClick = {
            bufferModalData = BufferModalData(
                balance = uiState.balance.toDouble(),
                currency = baseCurrency,
                buffer = uiState.buffer.amount.toDouble()
            )
        },
        onCurrencyClick = {
            currencyModalVisible = true
        },
        plannedDue = uiState.upcoming.trns.size + uiState.overdue.trns.size,
        topCategory = remember(uiState.history, uiState.baseData.categories) {
            topExpenseCategory(uiState.history, uiState.baseData.categories)
        },
        supportCards = uiState.supportCards,
        onDismissHelpCard = { onEvent(HomeEvent.DismissHelpCard) },
        onDismissSupportCard = { onEvent(HomeEvent.DismissSupportCard) },
        available = tabSelected,
        celebrateGoal = uiState.celebrateSavingsGoal,
        onGoalCelebrated = { onEvent(HomeEvent.SavingsGoalCelebrated) },
    )

    BufferModal(
        modal = bufferModalData,
        dismiss = {
            bufferModalData = null
        },
        onBufferChanged = forward<Double>() then2 {
            HomeEvent.SetBuffer(it)
        } then2 onEvent
    )

    CurrencyModal(
        title = stringResource(R.string.set_currency),
        initialCurrency = FernCurrency.fromCode(baseCurrency),
        visible = currencyModalVisible,
        dismiss = {
            currencyModalVisible = false
        },
        onSetCurrency = forward<String>() then2 {
            HomeEvent.SetCurrency(it)
        } then2 onEvent
    )

    ChoosePeriodModal(
        modal = choosePeriodModal,
        dismiss = {
            choosePeriodModal = null
        },
        onPeriodSelected = forward<TimePeriod>() then2 {
            HomeEvent.SetPeriod(it)
        } then2 onEvent
    )

    DeleteModal(
        visible = skipAllModalVisible,
        title = stringResource(R.string.confirm_skip_all),
        description = stringResource(R.string.confirm_skip_all_description),
        dismiss = {
            skipAllModalVisible = false
        }
    ) {
        onEvent(HomeEvent.SkipAllPlanned(uiState.overdue.trns))
        skipAllModalVisible = false
    }
}

@Suppress("LongParameterList")
@ExperimentalAnimationApi
@Composable
fun HomeLazyColumn(
    hideBalance: Boolean,
    hideIncome: Boolean,
    onSetExpand: (Boolean) -> Unit,
    listState: LazyListState,
    period: TimePeriod,

    baseData: AppBaseData,

    upcoming: LegacyDueSection,
    overdue: LegacyDueSection,
    balance: BigDecimal,
    stats: IncomeExpensePair,
    history: ImmutableList<TransactionHistoryItem>,

    customerJourneyCards: ImmutableList<CustomerJourneyCardModel>,
    missingRates: ImmutableList<String>,

    setUpcomingExpanded: (Boolean) -> Unit,
    setOverdueExpanded: (Boolean) -> Unit,

    onOpenMoreMenu: () -> Unit,
    onBalanceClick: () -> Unit,

    onPayOrGet: (Transaction) -> Unit,
    onDismiss: (CustomerJourneyCardModel) -> Unit,
    onHiddenBalanceClick: () -> Unit,
    onHiddenIncomeClick: () -> Unit,
    onSkipTransaction: (Transaction) -> Unit,
    onSkipAllTransactions: (List<Transaction>) -> Unit,
    modifier: Modifier = Modifier,
    onBarsVisibleChange: (Boolean) -> Unit = {},
    onDeleteTransaction: (Transaction) -> Unit = {},
    onToggleHideBalance: () -> Unit = {},
    animateInitialHistory: Boolean = true,
) {
    val fernContext = fernWalletCtx()
    val nav = navigation()

    // Track the first Home load independently of the initial list contents. Data may already
    // be present on the first composition (for example after restoring the screen).
    val motion = remember { HistoryMotion(entrancePending = animateInitialHistory && !homeEntrancePlayed) }
    LaunchedEffect(history.isNotEmpty()) {
        if (history.isNotEmpty() && motion.entrancePending) {
            delay(HistoryMotion.EntranceMillis.toLong())
            motion.entrancePending = false
            homeEntrancePlayed = true
        }
    }
    // The new month's rows arrive from the side the user moved to (earlier month: from the left).
    var shownPeriod by remember { mutableStateOf(period) }
    LaunchedEffect(history) {
        if (period == shownPeriod) return@LaunchedEffect
        val from = shownPeriod.monthIndex()
        val to = period.monthIndex()
        shownPeriod = period
        if (from != null && to != null && from != to) motion.slideIn(fromLeft = to < from)
    }

    val currentOnSetExpand by rememberUpdatedState(onSetExpand)
    val currentOnBarsVisibleChange by rememberUpdatedState(onBarsVisibleChange)
    val nestedScrollConnection = remember(listState) {
        object : NestedScrollConnection {
            private var lastExpanded: Boolean? = null

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Called for every scroll delta (several per frame while flinging): only report
                // changes. Expanded means "at the very top", not "an item edge is at the top",
                // which used to collapse and re-expand the header repeatedly mid-scroll.
                val expanded = listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
                if (expanded != lastExpanded) {
                    lastExpanded = expanded
                    currentOnSetExpand(expanded)
                }
                // Bottom bar and +: hide while reading down, back on any scroll up or at the top.
                // Reported on every delta; the receiver's state ignores repeats of the same value.
                when {
                    expanded || consumed.y > BarsToggleDeltaPx -> currentOnBarsVisibleChange(true)
                    consumed.y < -BarsToggleDeltaPx -> currentOnBarsVisibleChange(false)
                }
                return super.onPostScroll(consumed, available, source)
            }
        }
    }

    val timeProvider = LocalTimeProvider.current
    val timeConverter = LocalTimeConverter.current
    val timeFormatter = LocalTimeFormatter.current
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
            .testTag("home_lazy_column"),
        state = listState,
        // The last row clears the bottom bar and the + button that overlaps it.
        contentPadding = PaddingValues(bottom = BottomBarClearance),
    ) {
        item(key = "home_cashflow", contentType = "home_cashflow") {
            CashFlowInfo(
                currency = baseData.baseCurrency,
                balance = balance.toDouble(),

                hideBalance = hideBalance,

                monthlyIncome = stats.income.toDouble(),
                monthlyExpenses = stats.expense.toDouble(),

                onOpenMoreMenu = onOpenMoreMenu,
                onBalanceClick = onBalanceClick,
                onHiddenBalanceClick = onHiddenBalanceClick,
                hideIncome = hideIncome,
                onHiddenIncomeClick = onHiddenIncomeClick,
                onCashflowClick = { nav.navigateTo(ReportScreen) },
                onToggleHideBalance = onToggleHideBalance,
            )
        }
        item(key = "home_divider", contentType = "home_divider") {
            Spacer(Modifier.height(16.dp))

            TransactionsDividerLine()
        }

        if (missingRates.isNotEmpty()) {
            item(key = "home_missing_rates", contentType = "home_missing_rates") {
                MissingRatesNotice(currencies = missingRates)
            }
        }

        item(key = "home_customer_journey", contentType = "home_customer_journey") {
            CustomerJourney(
                customerJourneyCards = customerJourneyCards,
                onDismiss = onDismiss
            )
        }

        transactions(
            baseData = baseData,
            upcoming = upcoming,
            setUpcomingExpanded = setUpcomingExpanded,
            overdue = overdue,
            setOverdueExpanded = setOverdueExpanded,
            history = history,
            onPayOrGet = onPayOrGet,
            emptyStateTitle = stringRes(R.string.no_transactions),
            emptyStateText = stringRes(
                R.string.no_transactions_description,
                period.toDisplayLong(
                    startDateOfMonth = fernContext.startDayOfMonth,
                    timeProvider = timeProvider,
                    timeConverter = timeConverter,
                    timeFormatter = timeFormatter,
                )
            ),
            lastItemSpacer = 0.dp,
            onSkipTransaction = onSkipTransaction,
            onSkipAllTransactions = onSkipAllTransactions,
            motion = motion,
            onDeleteTransaction = onDeleteTransaction,
        )
    }
}

// Bottom bar (~52dp) plus the + button rising 30dp above it, plus breathing room. The system
// navigation bar is already excluded by Home's systemBarsPadding.
private val BottomBarClearance = 104.dp
private const val BarsToggleDeltaPx = 4f

// shortcut: process-wide, so the entrance plays once per app start, not on every return to Home
// (the screen's own state doesn't survive navigating away); move to saved state if that changes.
private var homeEntrancePlayed = false

private val HomeSampleOverlay.isMoreMenu: Boolean
    get() = this == HomeSampleOverlay.MoreMenu || this == HomeSampleOverlay.MoreMenuCardsDismissed

private fun TimePeriod.monthIndex(): Int? =
    month?.let { month -> year?.let { year -> year * MonthsInYear + month.monthValue } }

private const val MonthsInYear = 12

/**
 * Which overlay to show on top of the Home sample (screenshots / previews). [MoreMenu] is the menu
 * as a fresh install or update shows it; [MoreMenuCardsDismissed] after both one-time cards were
 * dismissed, with the permanent Support My Work card.
 */
enum class HomeSampleOverlay { None, PeriodPicker, MoreMenu, MoreMenuCardsDismissed }

/**
 * Home screen with generic sample data (no real names, accounts or amounts).
 * Used for previews and the README screenshots.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Suppress("MagicNumber", "LongMethod")
@Composable
fun BoxWithConstraintsScope.HomeSampleUi(
    modifier: Modifier = Modifier,
    overlay: HomeSampleOverlay = HomeSampleOverlay.None,
    // False renders Home as it sits under another tab (UI tests).
    tabSelected: Boolean = true,
    // The optional one-line rows (DSN-03), with enough sample rows to show how many fit.
    compactRows: Boolean = false,
) {
    val everyday = com.fernwallet.legacy.datamodel.Account(
        name = "Everyday",
        color = 0xFF3F51B5.toInt(),
        currency = "USD",
        id = java.util.UUID(1L, 1L),
    )
    val cash = com.fernwallet.legacy.datamodel.Account(
        name = "Cash",
        color = 0xFF00897B.toInt(),
        currency = "USD",
        id = java.util.UUID(1L, 2L),
    )
    val day1 = java.time.LocalDate.of(2025, 3, 14)
    val day2 = java.time.LocalDate.of(2025, 3, 13)
    fun trn(
        account: com.fernwallet.legacy.datamodel.Account,
        type: com.fernwallet.base.model.TransactionType,
        amount: String,
        date: java.time.LocalDate,
        idx: Long,
        title: String? = null,
    ) =
        Transaction(
            accountId = account.id,
            type = type,
            amount = BigDecimal(amount),
            title = title,
            dateTime = date.atTime(12, 0).toInstant(java.time.ZoneOffset.UTC),
            id = java.util.UUID(2L, idx),
        )
    // The sample shows account colours on its transactions, as it always has.
    val more = if (compactRows) {
        listOf(
            trn(cash, com.fernwallet.base.model.TransactionType.EXPENSE, "12.50", day2, 4, title = "Transit"),
            trn(everyday, com.fernwallet.base.model.TransactionType.EXPENSE, "58.00", day2, 5, title = "Electricity"),
            trn(cash, com.fernwallet.base.model.TransactionType.EXPENSE, "23.90", day2, 6, title = "Lunch with Alex"),
            trn(everyday, com.fernwallet.base.model.TransactionType.EXPENSE, "9.99", day2, 7, title = "Streaming"),
        )
    } else {
        emptyList()
    }
    CompositionLocalProvider(
        LocalAccountColorsInTransactions provides true,
        LocalCompactTransactionRows provides compactRows,
    ) {
        HomeUi(
            uiState = HomeState(
                theme = Theme.AUTO,
                name = "Sam",
                baseData = AppBaseData(
                    baseCurrency = "USD",
                    accounts = persistentListOf(everyday, cash),
                    categories = persistentListOf()
                ),
                balance = BigDecimal("11918.65"),
                buffer = BufferInfo(
                    amount = BigDecimal("2000"),
                    bufferDiff = BigDecimal("9918.65"),
                ),
                customerJourneyCards = persistentListOf(),
                history = persistentListOf(
                    TransactionHistoryDateDivider(day1, income = 0.0, expenses = 91.2),
                    trn(
                        everyday,
                        com.fernwallet.base.model.TransactionType.EXPENSE,
                        "86.40",
                        day1,
                        1,
                        title = "Groceries"
                    ),
                    trn(cash, com.fernwallet.base.model.TransactionType.EXPENSE, "4.80", day1, 2, title = "Coffee"),
                    TransactionHistoryDateDivider(day2, income = 4250.0, expenses = 0.0),
                    trn(
                        everyday,
                        com.fernwallet.base.model.TransactionType.INCOME,
                        "4250.00",
                        day2,
                        3,
                        title = "Salary"
                    ),
                ).plus(more).toImmutableList(),
                stats = IncomeExpensePair(
                    income = BigDecimal("4750.00"),
                    expense = BigDecimal("1868.32"),
                ),
                upcoming = LegacyDueSection(
                    trns = persistentListOf(),
                    stats = IncomeExpensePair.zero(),
                    expanded = false,
                ),
                overdue = LegacyDueSection(
                    trns = persistentListOf(),
                    stats = IncomeExpensePair.zero(),
                    expanded = false,
                ),
                period = TimePeriod(month = Month.monthsList()[2], year = 2025),
                expanded = true,
                celebrateSavingsGoal = false,
                supportCards = if (overlay == HomeSampleOverlay.MoreMenuCardsDismissed) {
                    SupportCardsUi(help = false, highlightedSupport = false, permanentSupport = true)
                } else {
                    SupportCardsUi(help = true, highlightedSupport = true, permanentSupport = false)
                },
                isLoaded = true,
                missingRates = persistentListOf(),
            ),
            onEvent = {},
            initialPeriodModalOpen = overlay == HomeSampleOverlay.PeriodPicker,
            initialMoreMenuExpanded = if (overlay.isMoreMenu) true else null,
            tabSelected = tabSelected,
            animateInitialHistory = false,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Preview
@Composable
private fun BoxWithConstraintsScope.PreviewHomeTab(isDark: Boolean = false) {
    FernPreview(isDark) {
        HomeSampleUi()
    }
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
fun HomeUiTest(
    isDark: Boolean,
    overlay: HomeSampleOverlay = HomeSampleOverlay.None,
    compactRows: Boolean = false,
    hidden: Boolean = false,
) {
    val theme = when (isDark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    FernWalletPreview(theme) {
        // "Hide balance" and "Hide income" both on, as the app provides them.
        ProvideAmountPrivacy(hideBalance = hidden, hideIncome = hidden) {
            HomeSampleUi(overlay = overlay, compactRows = compactRows)
        }
    }
}
