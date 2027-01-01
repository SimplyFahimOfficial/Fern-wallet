package com.fernwallet.reports

import com.fernwallet.legacy.SampleClock
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.painterResource
import com.fernwallet.design.system.motion.FernMotion
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.stringRes
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.LegacyDueSection
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.IncomeExpensesCards
import com.fernwallet.legacy.ui.component.transaction.TransactionSelection
import com.fernwallet.legacy.ui.component.transaction.SelectionBarZIndex
import com.fernwallet.legacy.ui.component.transaction.TransactionSelectionUi
import com.fernwallet.legacy.ui.component.transaction.TransactionsDividerLine
import com.fernwallet.legacy.ui.component.transaction.transactions
import com.fernwallet.legacy.utils.clickableNoIndication
import com.fernwallet.legacy.utils.rememberInteractionSource
import com.fernwallet.navigation.BalanceScreen
import com.fernwallet.navigation.PieChartStatisticScreen
import com.fernwallet.navigation.ReportScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.HiddenAmount
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.amount.hiddenAmount
import com.fernwallet.ui.component.FernEmptyState
import com.fernwallet.ui.dialog.FernAlertDialog
import com.fernwallet.ui.rememberScrollPositionListState
import com.fernwallet.wallet.domain.pure.data.IncomeExpensePair
import com.fernwallet.wallet.ui.theme.Green
import com.fernwallet.wallet.ui.theme.GreenDark
import com.fernwallet.wallet.ui.theme.GreenLight
import com.fernwallet.wallet.ui.theme.FernDark
import com.fernwallet.wallet.ui.theme.Orange
import com.fernwallet.wallet.ui.theme.Purple1Dark
import com.fernwallet.wallet.ui.theme.Red3Light
import com.fernwallet.wallet.ui.theme.components.BackButtonType
import com.fernwallet.wallet.ui.theme.components.BalanceRow
import com.fernwallet.wallet.ui.theme.components.CircleButtonFilled
import com.fernwallet.wallet.ui.theme.components.FernButton
import com.fernwallet.wallet.ui.theme.components.FernCheckboxWithText
import com.fernwallet.wallet.ui.theme.components.FernOutlinedButton
import com.fernwallet.wallet.ui.theme.components.FernToolbar
import com.fernwallet.wallet.ui.theme.pureBlur
import kotlinx.collections.immutable.persistentListOf
import java.util.UUID

@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.ReportScreen(
    screen: ReportScreen
) {
    val viewModel: ReportViewModel = viewModel()
    val state = viewModel.uiState()

    UI(
        state = state,
        onEventHandler = viewModel::onEvent
    )
}

@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    state: ReportScreenState = ReportScreenState(),
    onEventHandler: (ReportScreenEvent) -> Unit = {}
) {
    val legacyTransactions = state.transactions
    val nav = navigation()
    val context = LocalContext.current

    val listState = rememberScrollPositionListState(key = "reports")
    var savedFiltersVisible by remember { mutableStateOf(false) }
    if (savedFiltersVisible) {
        SavedFiltersDialog(
            saved = state.savedFilters,
            canSave = state.filter != null,
            onApply = { onEventHandler.invoke(ReportScreenEvent.OnApplySavedFilter(it.id)) },
            onDelete = { onEventHandler.invoke(ReportScreenEvent.OnDeleteSavedFilter(it.id)) },
            onSave = { onEventHandler.invoke(ReportScreenEvent.OnSaveFilter(it)) },
            onDismiss = { savedFiltersVisible = false },
        )
    }

    AnimatedVisibility(
        visible = state.loading,
        enter = fadeIn(FernMotion.standard(FernMotion.Duration.Short)),
        exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)),
        modifier = Modifier.zIndex(1000f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pureBlur())
                .clickableNoIndication(rememberInteractionSource()) {
                    // consume clicks
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.generating_report),
                style = UI.typo.b1.style(
                    fontWeight = FontWeight.ExtraBold,
                    color = Orange
                )
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        state = listState
    ) {
        stickyHeader {
            Toolbar(
                onExport = {
                    onEventHandler.invoke(ReportScreenEvent.OnExport(context = context))
                },
                onFilter = {
                    onEventHandler.invoke(
                        ReportScreenEvent.OnFilterOverlayVisible(
                            filterOverlayVisible = true
                        )
                    )
                }
            )
        }

        state.insights?.let { insights ->
            item(key = "insights_card") {
                InsightsCard(
                    insights = insights,
                    hidden = LocalAmountPrivacy.current.balanceHidden,
                    onReveal = LocalAmountPrivacy.current::revealBalance,
                    onOpen = { nav.navigateTo(BalanceScreen) },
                )
            }
        }

        item {
            Text(
                modifier = Modifier.padding(
                    start = 32.dp
                ),
                text = stringResource(R.string.reports),
                style = UI.typo.h2.style(
                    fontWeight = FontWeight.ExtraBold
                )
            )

            Spacer(Modifier.height(8.dp))

            ReportChips(
                state = state,
                onEvent = onEventHandler,
                openFilter = {
                    onEventHandler.invoke(ReportScreenEvent.OnFilterOverlayVisible(filterOverlayVisible = true))
                },
                openSaved = { savedFiltersVisible = true },
            )

            Spacer(Modifier.height(8.dp))

            // The net (or the balance) is income minus expenses: it goes with either of them.
            val privacy = LocalAmountPrivacy.current
            BalanceRow(
                modifier = Modifier
                    .padding(start = 32.dp),
                textColor = UI.colors.pureInverse,
                currency = state.baseCurrency,
                balance = state.balance,
                hiddenMode = privacy.netHidden,
                onReveal = privacy::revealNet,
                balanceAmountPrefix = when {
                    state.balance > 0 -> "+"
                    else -> null
                }
            )

            if (state.filter != null) {
                NetCaption()
            }

            if (state.hasPlanned) {
                ProjectedBalance(
                    modifier = Modifier.padding(start = 32.dp, top = 4.dp),
                    balance = state.projectedBalance,
                    currency = state.baseCurrency,
                    hidden = privacy.netHidden,
                )
            }

            MissingRatesNotice(currencies = state.missingRates)

            Spacer(Modifier.height(20.dp))

            IncomeExpensesCards(
                history = state.history,
                currency = state.baseCurrency,
                income = state.income,
                expenses = state.expenses,
                hasAddButtons = false,
                itemColor = UI.colors.pure,
                incomeHeaderCardClicked = {
                    if (state.transactions.isNotEmpty()) {
                        nav.navigateTo(
                            PieChartStatisticScreen(
                                type = TransactionType.INCOME,
                                selectionId = nav.holdTransactions(legacyTransactions),
                                accountList = state.accountIdFilters,
                                treatTransfersAsIncomeExpense = state.treatTransfersAsIncExp
                            )
                        )
                    }
                },
                expenseHeaderCardClicked = {
                    if (state.transactions.isNotEmpty()) {
                        nav.navigateTo(
                            PieChartStatisticScreen(
                                type = TransactionType.EXPENSE,
                                selectionId = nav.holdTransactions(legacyTransactions),
                                accountList = state.accountIdFilters,
                                treatTransfersAsIncomeExpense = state.treatTransfersAsIncExp
                            )
                        )
                    }
                }
            )

            if (state.showTransfersAsIncExpCheckbox) {
                FernCheckboxWithText(
                    modifier = Modifier
                        .padding(16.dp),
                    text = stringResource(R.string.transfers_as_income_expense),
                    checked = state.treatTransfersAsIncExp
                ) {
                    onEventHandler.invoke(
                        ReportScreenEvent.OnTreatTransfersAsIncomeExpense(
                            transfersAsIncomeExpense = it
                        )
                    )
                }
            } else {
                Spacer(Modifier.height(32.dp))
            }

            TransactionsDividerLine(
                paddingHorizontal = 0.dp
            )

            Spacer(Modifier.height(4.dp))
        }

        if (state.filter != null) {
            transactions(
                baseData = AppBaseData(
                    baseCurrency = state.baseCurrency,
                    categories = state.categories,
                    accounts = state.accounts,
                ),

                upcoming = LegacyDueSection(
                    trns = state.upcomingTransactions,
                    stats = IncomeExpensePair(
                        income = state.upcomingIncome.toBigDecimal(),
                        expense = state.upcomingExpenses.toBigDecimal()
                    ),
                    expanded = state.upcomingExpanded
                ),

                setUpcomingExpanded = {
                    onEventHandler.invoke(ReportScreenEvent.OnUpcomingExpanded(upcomingExpanded = it))
                },

                overdue = LegacyDueSection(
                    trns = state.overdueTransactions,
                    stats = IncomeExpensePair(
                        income = state.overdueIncome.toBigDecimal(),
                        expense = state.overdueExpenses.toBigDecimal()
                    ),
                    expanded = state.overdueExpanded
                ),
                setOverdueExpanded = {
                    onEventHandler.invoke(ReportScreenEvent.OnOverdueExpanded(overdueExpanded = it))
                },

                history = state.history,
                lastItemSpacer = 48.dp,

                onPayOrGet = {
                    onEventHandler.invoke(ReportScreenEvent.OnPayOrGetLegacy(transaction = it))
                },
                emptyStateTitle = stringRes(R.string.no_transactions),
                emptyStateText = stringRes(R.string.no_transactions_for_your_filter),
                selection = TransactionSelection(state.selectedIds) {
                    onEventHandler.invoke(ReportScreenEvent.OnToggleSelect(it.id))
                },
                onSkipTransaction = {
                    onEventHandler.invoke(ReportScreenEvent.SkipTransactionLegacy(transaction = it))
                },
                onSkipAllTransactions = {
                    onEventHandler.invoke(ReportScreenEvent.SkipTransactionsLegacy(transactions = it))
                }
            )
        } else {
            item {
                NoFilterEmptyState(
                    setFilterOverlayVisible = {
                        onEventHandler.invoke(
                            ReportScreenEvent.OnFilterOverlayVisible(
                                filterOverlayVisible = it
                            )
                        )
                    }
                )
            }
        }
    }

    TransactionSelectionUi(
        modifier = Modifier.align(Alignment.TopCenter).zIndex(SelectionBarZIndex),
        count = state.selectedIds.size,
        total = state.selectionTotal,
        busy = state.selectionBusy,
        categories = state.categories.drop(1), // the first is the "Unspecified" placeholder of the filter
        accounts = state.accounts,
        tags = state.allTags,
        onClear = { onEventHandler.invoke(ReportScreenEvent.OnClearSelection) },
        onChange = { onEventHandler.invoke(ReportScreenEvent.OnBulk(it)) },
    )

    FilterOverlay(
        visible = state.filterOverlayVisible,
        baseCurrency = state.baseCurrency,
        accounts = state.accounts,
        categories = state.categories,
        filter = state.filter,
        allTags = state.allTags,
        onClose = {
            onEventHandler.invoke(
                ReportScreenEvent.OnFilterOverlayVisible(
                    filterOverlayVisible = false
                )
            )
        },
        onSetFilter = {
            onEventHandler.invoke(ReportScreenEvent.OnFilter(filter = it))
        },
        onTagSearch = {
            onEventHandler.invoke(ReportScreenEvent.OnTagSearch(data = it))
        }
    )
}

/** What the total is, in one line; the full explanation is behind the info button. */
@Composable
private fun NetCaption() {
    var explain by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.padding(start = 32.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f, fill = false),
            text = stringResource(R.string.reports_net_short),
            style = UI.typo.c.style(color = UI.colors.gray),
        )
        IconButton(onClick = { explain = true }) {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(R.drawable.ic_info),
                contentDescription = stringResource(R.string.reports_net_info),
                tint = UI.colors.gray,
            )
        }
    }
    if (explain) {
        FernAlertDialog(
            onDismissRequest = { explain = false },
            confirmButton = { TextButton(onClick = ::dismiss) { Text(stringResource(R.string.close)) } },
            text = { Text(stringResource(R.string.reports_net_caption)) },
        )
    }
}

/** The net above if every planned transaction were paid (not a wallet balance either). */
@Composable
private fun ProjectedBalance(balance: Double, currency: String, hidden: Boolean, modifier: Modifier = Modifier) {
    Text(
        modifier = if (hidden) modifier.hiddenAmount() else modifier,
        text = stringResource(
            R.string.reports_projected_balance,
            if (hidden) HiddenAmount else signedAmount(balance, currency),
            currency,
        ),
        style = UI.typo.c.style(color = UI.colors.gray),
    )
}

@Composable
private fun NoFilterEmptyState(
    setFilterOverlayVisible: (Boolean) -> Unit
) {
    FernEmptyState(
        icon = R.drawable.ic_filter_l,
        title = stringResource(R.string.no_filter),
        body = stringResource(R.string.invalid_filter_warning),
        topSpace = 16.dp,
        iconGap = 8.dp,
    ) {
        FernButton(
            iconStart = R.drawable.ic_filter_xs,
            text = stringResource(R.string.set_filter)
        ) {
            setFilterOverlayVisible(true)
        }
    }
}

@Composable
private fun Toolbar(
    onExport: () -> Unit,
    onFilter: () -> Unit
) {
    val nav = navigation()
    FernToolbar(
        backButtonType = BackButtonType.CLOSE,
        onBack = {
            nav.back()
        }
    ) {
        Spacer(Modifier.weight(1f))

        // Export CSV
        FernOutlinedButton(
            text = stringResource(R.string.export),
            iconTint = Green,
            textColor = Green,
            solidBackground = true,
            padding = 8.dp,
            iconStart = R.drawable.ic_export_csv
        ) {
            onExport()
        }

        Spacer(Modifier.width(16.dp))

        // Filter
        CircleButtonFilled(
            icon = R.drawable.ic_filter_xs,
            contentDescription = stringResource(R.string.filter),
        ) {
            onFilter()
        }

        Spacer(Modifier.width(24.dp))
    }
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview(theme: Theme = Theme.LIGHT) {
    FernWalletPreview(theme) {
        val acc1 = Account("Cash", color = Green.toArgb())
        val acc2 = Account("DSK", color = GreenDark.toArgb())
        val cat1 = Category(
            name = NotBlankTrimmedString.unsafe("Science"),
            color = ColorInt(Purple1Dark.toArgb()),
            icon = IconAsset.unsafe("atom"),
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )
        val state = ReportScreenState(
            baseCurrency = "BGN",
            balance = -6405.66,
            projectedBalance = -6405.66 + 4800.23 + 2335.12,
            hasPlanned = true,
            income = 2000.0,
            expenses = 8405.66,
            upcomingIncome = 4800.23,
            upcomingExpenses = 0.0,
            overdueIncome = 2335.12,
            overdueExpenses = 0.0,
            history =
            persistentListOf(),
            upcomingTransactions = persistentListOf(),
            overdueTransactions = persistentListOf(),

            upcomingExpanded = true,
            overdueExpanded = true,
            filter = ReportFilter.emptyFilter("BGN").copy(
                trnTypes = listOf(TransactionType.EXPENSE),
                period = com.fernwallet.legacy.data.model.TimePeriod(
                    fromToRange = com.fernwallet.legacy.data.model.FromToTimeRange(
                        java.time.Instant.parse("2026-12-01T00:00:00Z"),
                        java.time.Instant.parse("2026-12-31T23:59:59Z"),
                    )
                ),
                accounts = listOf(acc1),
            ),
            loading = false,
            accounts = persistentListOf(
                acc1,
                acc2,
                Account("phyre", color = GreenLight.toArgb(), icon = "cash"),
                Account("Revolut", color = FernDark.toArgb()),
            ),
            categories = persistentListOf(
                cat1,
                Category(
                    name = NotBlankTrimmedString.unsafe("Pet"),
                    color = ColorInt(Red3Light.toArgb()),
                    icon = IconAsset.unsafe("pet"),
                    id = CategoryId(UUID.randomUUID()),
                    orderNum = 0.0,
                ),
                Category(
                    name = NotBlankTrimmedString.unsafe("Home"),
                    color = ColorInt(Green.toArgb()),
                    icon = null,
                    id = CategoryId(UUID.randomUUID()),
                    orderNum = 0.0,
                ),
            ),
        )

        SampleClock { UI(state = state) }
    }
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview_NO_FILTER(theme: Theme = Theme.LIGHT) {
    FernWalletPreview(theme) {
        val acc1 = Account("Cash", color = Green.toArgb())
        val acc2 = Account("DSK", color = GreenDark.toArgb())
        val cat1 = Category(
            name = NotBlankTrimmedString.unsafe("Science"),
            color = ColorInt(Purple1Dark.toArgb()),
            icon = IconAsset.unsafe("atom"),
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )
        val state = ReportScreenState(
            baseCurrency = "BGN",
            balance = 0.0,
            income = 0.0,
            expenses = 0.0,
            upcomingIncome = 0.0,
            upcomingExpenses = 0.0,
            overdueIncome = 0.0,
            overdueExpenses = 0.0,

            history = persistentListOf(),
            upcomingTransactions = persistentListOf(),
            overdueTransactions = persistentListOf(),

            upcomingExpanded = true,
            overdueExpanded = true,

            filter = null,
            loading = false,

            accounts = persistentListOf(
                acc1,
                acc2,
                Account("phyre", color = GreenLight.toArgb(), icon = "cash"),
                Account("Revolut", color = FernDark.toArgb()),
            ),
            categories = persistentListOf(
                cat1,
                Category(
                    name = NotBlankTrimmedString.unsafe("Pet"),
                    color = ColorInt(Red3Light.toArgb()),
                    icon = IconAsset.unsafe("pet"),
                    id = CategoryId(UUID.randomUUID()),
                    orderNum = 0.0,
                ),
                Category(
                    name = NotBlankTrimmedString.unsafe("Home"),
                    color = ColorInt(Green.toArgb()),
                    icon = null,
                    id = CategoryId(UUID.randomUUID()),
                    orderNum = 0.0,
                ),
            ),
        )

        SampleClock { UI(state = state) }
    }
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReportUiTest(isDark: Boolean) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    Preview(theme)
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReportNoFilterUiTest(isDark: Boolean) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    Preview_NO_FILTER(theme)
}