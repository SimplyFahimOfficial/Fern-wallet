package com.fernwallet.transactions

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.State
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import com.fernwallet.legacy.ui.component.account.accountBackground
import com.fernwallet.legacy.ui.component.account.accountPaint
import com.fernwallet.legacy.ui.component.account.primaryColors
import com.fernwallet.ui.logo.AccountLogo
import com.fernwallet.ui.logo.hasAccountLogo
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.base.legacy.stringRes
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.Category
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.utils.thenIf
import com.fernwallet.legacy.Constants
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.LegacyDueSection
import com.fernwallet.legacy.data.model.Month
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.ui.component.IncomeExpensesCards
import com.fernwallet.legacy.ui.component.ItemStatisticToolbar
import com.fernwallet.legacy.ui.component.transaction.TransactionSelection
import com.fernwallet.legacy.ui.component.transaction.SelectionBarZIndex
import com.fernwallet.legacy.ui.component.transaction.TransactionSelectionUi
import com.fernwallet.legacy.ui.component.transaction.transactions
import com.fernwallet.legacy.utils.balancePrefix
import com.fernwallet.legacy.utils.clickableNoIndication
import com.fernwallet.legacy.utils.horizontalSwipeListener
import com.fernwallet.legacy.utils.rememberInteractionSource
import com.fernwallet.legacy.utils.rememberSwipeListenerState
import com.fernwallet.legacy.utils.setStatusBarDarkTextCompat
import com.fernwallet.navigation.CreditCardDetailsScreen
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.FernPreview
import com.fernwallet.navigation.PieChartStatisticScreen
import com.fernwallet.navigation.TransactionsScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.sharedContainer
import com.fernwallet.navigation.sharedKey
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.rememberScrollPositionListState
import com.fernwallet.ui.transfers.OrphanTransfersDialog
import com.fernwallet.wallet.domain.pure.data.IncomeExpensePair
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.GreenDark
import com.fernwallet.wallet.ui.theme.components.BalanceRow
import com.fernwallet.wallet.ui.theme.components.BalanceRowMedium
import com.fernwallet.wallet.ui.theme.components.ItemIconMDefaultIcon
import com.fernwallet.wallet.ui.theme.dynamicContrast
import com.fernwallet.wallet.ui.theme.findContrastTextColor
import com.fernwallet.wallet.ui.theme.isDarkColor
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModal
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModalData
import com.fernwallet.wallet.ui.theme.modal.DeleteConfirmationModal
import com.fernwallet.wallet.ui.theme.modal.DeleteModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import com.fernwallet.wallet.ui.theme.modal.edit.CategoryModal
import com.fernwallet.wallet.ui.theme.modal.edit.CategoryModalData
import com.fernwallet.wallet.ui.theme.toComposeColor
import com.fernwallet.wallet.ui.theme.wallet.PeriodSelector
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal
import java.util.UUID
import androidx.compose.ui.semantics.Role
import com.fernwallet.ui.amount.LocalAmountPrivacy

@Composable
fun BoxWithConstraintsScope.TransactionsScreen(screen: TransactionsScreen) {
    val viewModel: TransactionsViewModel = screenScopedViewModel()

    val fernContext = fernWalletCtx()
    val nav = navigation()
    val uiState = viewModel.uiState()

    val view = LocalView.current
    LaunchedEffect(Unit) {
        viewModel.start(screen)

        // A side effect only (never consumes back), so this screen keeps the predictive back gesture.
        nav.beforeBack[screen] = {
            setStatusBarDarkTextCompat(
                view = view,
                darkText = fernContext.theme == Theme.LIGHT
            )
        }
    }

    UI(
        screen = screen,
        period = uiState.period,
        baseCurrency = uiState.baseCurrency,
        currency = uiState.currency,

        categories = uiState.categories,
        accounts = uiState.accounts,

        account = uiState.account,
        category = uiState.category,

        balance = uiState.balance,
        balanceBaseCurrency = uiState.balanceBaseCurrency,
        income = uiState.income,
        expenses = uiState.expenses,

        initWithTransactions = uiState.initWithTransactions,
        treatTransfersAsIncomeExpense = uiState.treatTransfersAsIncomeExpense,

        history = uiState.history,
        loaded = uiState.loadedFor == screen,
        balanceLoaded = uiState.balanceFor == screen,
        balanceCurrent = uiState.balanceCurrent,
        selectedIds = uiState.selectedIds,
        selectionTotal = uiState.selectionTotal,
        selectionBusy = uiState.selectionBusy,
        tags = uiState.tags,
        onToggleSelect = { viewModel.onEvent(TransactionsEvent.ToggleSelect(it)) },
        onClearSelection = { viewModel.onEvent(TransactionsEvent.ClearSelection) },
        onBulk = { viewModel.onEvent(TransactionsEvent.Bulk(it)) },

        upcoming = uiState.upcoming,
        upcomingExpanded = uiState.upcomingExpanded,
        setUpcomingExpanded = {
            viewModel.onEvent(TransactionsEvent.SetUpcomingExpanded(it))
        },
        upcomingIncome = uiState.upcomingIncome,
        upcomingExpenses = uiState.upcomingExpenses,

        overdue = uiState.overdue,
        overdueExpanded = uiState.overdueExpanded,
        setOverdueExpanded = {
            viewModel.onEvent(TransactionsEvent.SetOverdueExpanded(it))
        },
        overdueIncome = uiState.overdueIncome,
        overdueExpenses = uiState.overdueExpenses,

        onSetPeriod = {
            viewModel.onEvent(
                TransactionsEvent.SetPeriod(
                    screen = screen,
                    period = it
                )
            )
        },
        onNextMonth = {
            viewModel.onEvent(TransactionsEvent.NextMonth(screen))
        },
        onPreviousMonth = {
            viewModel.onEvent(TransactionsEvent.PreviousMonth(screen))
        },
        onDelete = { keepTransfers, session ->
            viewModel.onEvent(TransactionsEvent.Delete(screen, keepTransfers, session))
        },
        onEditCategory = {
            viewModel.onEvent(TransactionsEvent.EditCategory(it))
        },
        onEditAccount = { acc, newBalance ->
            viewModel.onEvent(TransactionsEvent.EditAccount(screen, acc, newBalance))
        },
        onPayOrGet = { transaction ->
            viewModel.onEvent(TransactionsEvent.PayOrGet(screen, transaction))
        },
        onSkipTransaction = { transaction ->
            viewModel.onEvent(TransactionsEvent.SkipTransaction(screen, transaction))
        },
        onSkipAllTransactions = { transactions ->
            viewModel.onEvent(TransactionsEvent.SkipTransactions(screen, transactions))
        },
        updateAccountNameConfirmation = {
            viewModel.onEvent(TransactionsEvent.UpdateAccountDeletionState(it))
        },
        enableDeletionButton = uiState.enableDeletionButton,
        skipAllModalVisible = uiState.skipAllModalVisible,
        onSkipAllModalVisible = {
            viewModel.onEvent(TransactionsEvent.SetSkipAllModalVisible(it))
        },
        deleteModal1Visible = uiState.deleteModal1Visible,
        onDeleteModal1Visible = {
            viewModel.onEvent(TransactionsEvent.OnDeleteModal1Visible(it))
        },
        onChoosePeriodModal = {
            viewModel.onEvent(TransactionsEvent.OnChoosePeriodModalData(it))
        },
        choosePeriodModal = uiState.choosePeriodModal,
        accountDeletion = uiState.accountDeletion,
        missingRates = uiState.missingRates,
    )
}

@Suppress("LongMethod", "LongParameterList")
@Composable
private fun BoxWithConstraintsScope.UI(
    screen: TransactionsScreen,
    period: TimePeriod,
    baseCurrency: String,
    currency: String,
    skipAllModalVisible: Boolean,
    onSkipAllModalVisible: (Boolean) -> Unit,

    account: Account?,
    category: Category?,

    updateAccountNameConfirmation: (String) -> Unit,
    enableDeletionButton: Boolean,

    categories: ImmutableList<Category>,
    accounts: ImmutableList<Account>,

    balance: Double,
    balanceBaseCurrency: Double?,
    income: Double,
    expenses: Double,
    choosePeriodModal: ChoosePeriodModalData?,

    history: ImmutableList<TransactionHistoryItem>,

    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSetPeriod: (TimePeriod) -> Unit,
    onEditAccount: (Account, Double) -> Unit,
    onEditCategory: (Category) -> Unit,
    onDelete: (keepTransfers: Boolean?, session: Long?) -> Unit,
    deleteModal1Visible: Boolean,
    onDeleteModal1Visible: (Boolean) -> Unit,
    accountDeletion: AccountDeletionUi? = null,
    missingRates: ImmutableList<String> = persistentListOf(),
    selectedIds: Set<java.util.UUID> = emptySet(),
    selectionTotal: com.fernwallet.domain.bulk.SelectionTotal? = null,
    selectionBusy: Boolean = false,
    tags: ImmutableList<com.fernwallet.data.model.Tag> = persistentListOf(),
    onToggleSelect: (java.util.UUID) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onBulk: (com.fernwallet.domain.bulk.BulkChange) -> Unit = {},

    initWithTransactions: Boolean = false,
    loaded: Boolean = true,
    balanceLoaded: Boolean = true,
    balanceCurrent: Boolean = true,
    treatTransfersAsIncomeExpense: Boolean = false,
    upcomingExpanded: Boolean = true,
    setUpcomingExpanded: (Boolean) -> Unit = {},
    upcomingIncome: Double = 0.0,
    upcomingExpenses: Double = 0.0,
    upcoming: ImmutableList<Transaction> = persistentListOf(),

    overdueExpanded: Boolean = true,
    setOverdueExpanded: (Boolean) -> Unit = {},
    overdueIncome: Double = 0.0,
    overdueExpenses: Double = 0.0,
    overdue: ImmutableList<Transaction> = persistentListOf(),

    onPayOrGet: (Transaction) -> Unit = {},
    onSkipTransaction: (Transaction) -> Unit = {},
    onSkipAllTransactions: (List<Transaction>) -> Unit = {},
    onChoosePeriodModal: (ChoosePeriodModalData?) -> Unit,
) {
    val fernContext = fernWalletCtx()
    val itemColor = (account?.color ?: category?.color?.value)?.toComposeColor() ?: Gray
    // Behind the rounded list top and the status bar: blends with the header's background.
    val backdropColor = account?.appearance?.primaryColors(itemColor)?.first() ?: itemColor

    var categoryModalData: CategoryModalData? by remember { mutableStateOf(null) }
    var accountModalData: AccountModalData? by remember { mutableStateOf(null) }
    val nav = navigation()

    TransactionSelectionUi(
        modifier = Modifier.align(Alignment.TopCenter).zIndex(SelectionBarZIndex),
        count = selectedIds.size,
        total = selectionTotal,
        busy = selectionBusy,
        categories = categories,
        accounts = accounts,
        tags = tags,
        onClear = onClearSelection,
        onChange = onBulk,
    )
    val swipeListenerState = rememberSwipeListenerState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            // The whole screen grows out of the tapped card, so no part of it appears on its own.
            .sharedContainer(screen.sharedKey, RectangleShape)
            .background(backdropColor)
            .thenIf(!initWithTransactions) {
                horizontalSwipeListener(
                    sensitivity = 150,
                    state = swipeListenerState,
                    onSwipeLeft = {
                        onNextMonth()
                    },
                    onSwipeRight = {
                        onPreviousMonth()
                    }
                )
            }
    ) {
        val listState = rememberScrollPositionListState(
            key = "item_stats_lazy_column"
        )
        val density = LocalDensity.current

        val timeProvider = LocalTimeProvider.current
        val timeConverter = LocalTimeConverter.current
        val timeFormatter = LocalTimeFormatter.current
        val listReady = loaded
        val selectionState = remember(selectedIds) { TransactionSelection(selectedIds) { onToggleSelect(it.id) } }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 16.dp)
                .clip(UI.shapes.r1Top)
                .background(UI.colors.pure)
                .testTag("item_stats_lazy_column"),
            state = listState,
        ) {
            item(key = "header", contentType = "header") {
                Header(
                    screen = screen,
                    loaded = loaded,
                    balanceLoaded = balanceLoaded,
                    history = history,
                    income = income,
                    expenses = expenses,
                    currency = currency,
                    baseCurrency = baseCurrency,
                    itemColor = itemColor,
                    account = account,
                    category = category,
                    balance = balance,
                    balanceBaseCurrency = balanceBaseCurrency,
                    treatTransfersAsIncomeExpense = treatTransfersAsIncomeExpense,

                    onDelete = {
                        if (!balanceCurrent) return@Header
                        if (account?.type == AccountType.CREDIT_CARD) {
                            // Card closure/deletion explains the effect on history first.
                            nav.navigateTo(CreditCardDetailsScreen(account.id))
                        } else {
                            onDeleteModal1Visible(true)
                        }
                    },
                    onEdit = {
                        if (!balanceCurrent) return@Header
                        when {
                            account?.type == AccountType.CREDIT_CARD -> {
                                // Cards are edited on their own screen (no balance adjustment).
                                nav.navigateTo(CreditCardDetailsScreen(account.id))
                            }

                            account != null -> {
                                accountModalData = AccountModalData(
                                    account = account,
                                    baseCurrency = currency,
                                    balance = balance,
                                    autoFocusKeyboard = false
                                )
                            }

                            category != null -> {
                                categoryModalData = CategoryModalData(
                                    category = category,
                                    autoFocusKeyboard = false
                                )
                            }
                        }
                    },

                    onBalanceClick = {
                        if (!balanceCurrent) return@Header
                        when {
                            account?.type == AccountType.CREDIT_CARD -> {
                                // Cards are edited on their own screen (no balance adjustment).
                                nav.navigateTo(CreditCardDetailsScreen(account.id))
                            }

                            account != null -> {
                                accountModalData = AccountModalData(
                                    account = account,
                                    baseCurrency = currency,
                                    balance = balance,
                                    adjustBalanceMode = true,
                                    autoFocusKeyboard = false
                                )
                            }
                        }
                    },
                    showCategoryModal = {
                        if (!balanceCurrent) return@Header
                        categoryModalData = CategoryModalData(
                            category = category,
                            autoFocusKeyboard = false
                        )
                    },
                    showAccountModal = {
                        if (!balanceCurrent) return@Header
                        if (account?.type == AccountType.CREDIT_CARD) {
                            nav.navigateTo(CreditCardDetailsScreen(account.id))
                        } else {
                            accountModalData = AccountModalData(
                                account = account,
                                baseCurrency = currency,
                                balance = balance,
                                adjustBalanceMode = false,
                                autoFocusKeyboard = false
                            )
                        }
                    }
                )
                MissingRatesNotice(currencies = missingRates)
            }

            if (!listReady) {
                // Same-size stand-ins while the screen lands; the real rows compose after it.
                items(count = SkeletonRows, key = { "skeleton-$it" }, contentType = { "skeleton" }) {
                    SkeletonRow()
                }
                return@LazyColumn
            }

            choosePeriodModal(
                period = period,
                itemColor = itemColor,
                initWithTransactions = initWithTransactions,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                onChoosePeriodModal = onChoosePeriodModal
            )

            transactions(
                baseData = AppBaseData(
                    baseCurrency,
                    accounts,
                    categories
                ),
                upcoming = LegacyDueSection(
                    trns = upcoming,
                    stats = IncomeExpensePair(
                        income = upcomingIncome.toBigDecimal(),
                        expense = upcomingExpenses.toBigDecimal()
                    ),
                    expanded = upcomingExpanded
                ),
                setUpcomingExpanded = setUpcomingExpanded,

                overdue = LegacyDueSection(
                    trns = overdue,
                    stats = IncomeExpensePair(
                        income = overdueIncome.toBigDecimal(),
                        expense = overdueExpenses.toBigDecimal()
                    ),
                    expanded = overdueExpanded
                ),
                setOverdueExpanded = setOverdueExpanded,

                history = history,
                selection = selectionState,
                lastItemSpacer = with(density) {
                    (fernContext.screenHeight * 0.7f).toDp()
                },

                onPayOrGet = onPayOrGet,
                onSkipTransaction = onSkipTransaction,
                onSkipAllTransactions = {
                    onSkipAllModalVisible(true)
                },
                emptyStateTitle = stringRes(R.string.no_transactions),
                emptyStateText = stringRes(
                    R.string.no_transactions_for_period,
                    period.toDisplayLong(
                        startDateOfMonth = fernContext.startDayOfMonth,
                        timeProvider = timeProvider,
                        timeConverter = timeConverter,
                        timeFormatter = timeFormatter,
                    )
                ),
            )
        }
    }

    DeleteModals(
        account = account,
        category = category,
        overdue = overdue,
        updateAccountNameConfirmation = updateAccountNameConfirmation,
        enableDeletionButton = enableDeletionButton,
        onDelete = onDelete,
        skipAllModalVisible = skipAllModalVisible,
        onSkipAllModalVisible = {
            onSkipAllModalVisible(it)
        },
        onSkipAllTransactions = onSkipAllTransactions,
        deleteModal1Visible = deleteModal1Visible,
        setDeleteModal1Visible = onDeleteModal1Visible,
        accountDeletion = accountDeletion,
    )

    CategoryModal(
        modal = categoryModalData,
        onCreateCategory = { },
        onEditCategory = onEditCategory,
        dismiss = {
            categoryModalData = null
        }
    )

    AccountModal(
        modal = accountModalData,
        onCreateAccount = { },
        onEditAccount = onEditAccount,
        dismiss = {
            accountModalData = null
        }
    )

    ChoosePeriodModal(
        modal = choosePeriodModal,
        dismiss = {
            onChoosePeriodModal(null)
        }
    ) {
        onSetPeriod(it)
    }
}

private fun LazyListScope.choosePeriodModal(
    period: TimePeriod,
    itemColor: Color,
    initWithTransactions: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onChoosePeriodModal: (ChoosePeriodModalData?) -> Unit,
) {
    item {
        // Rounded corners top effect
        Box {
            Spacer(
                Modifier
                    .height(32.dp)
                    .fillMaxWidth()
                    .background(itemColor) // itemColor is displayed below the clip
                    .background(UI.colors.pure, UI.shapes.r1Top)
            )

            PeriodSelector(
                modifier = Modifier.padding(top = 16.dp),
                period = period,
                onPreviousMonth = { if (!initWithTransactions) onPreviousMonth() },
                onNextMonth = { if (!initWithTransactions) onNextMonth() },
                onShowChoosePeriodModal = {
                    if (!initWithTransactions) {
                        onChoosePeriodModal(
                            ChoosePeriodModalData(
                                period = period
                            )
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun BoxWithConstraintsScope.DeleteModals(
    deleteModal1Visible: Boolean,
    setDeleteModal1Visible: (Boolean) -> Unit,
    account: Account?,
    category: Category?,
    updateAccountNameConfirmation: (String) -> Unit,
    enableDeletionButton: Boolean,
    onDelete: (keepTransfers: Boolean?, session: Long?) -> Unit,
    skipAllModalVisible: Boolean,
    onSkipAllModalVisible: (Boolean) -> Unit,
    onSkipAllTransactions: (List<Transaction>) -> Unit,
    overdue: ImmutableList<Transaction> = persistentListOf(),
    accountDeletion: AccountDeletionUi? = null,
) {
    var deleteModal3Visible by remember { mutableStateOf(false) }
    val step = deleteStep(isAccount = account != null, deletion = accountDeletion)
    // Answers belong to one preview: a new one (another opening or account) starts over.
    val session = accountDeletion?.session
    var transferQuestionVisible by remember(session) { mutableStateOf(false) }
    var keepTransfers by remember(session) { mutableStateOf<Boolean?>(null) }

    DeleteModal(
        visible = deleteModal1Visible,
        title = stringResource(R.string.confirm_deletion),
        description = if (account != null) {
            listOfNotNull(
                stringResource(R.string.account_confirm_deletion_description),
                accountDeletion?.counts?.let {
                    stringResource(R.string.account_delete_counts, it.transactions, it.plannedPayments)
                },
                stringResource(R.string.account_delete_preview_failed).takeIf { step == DeleteStep.FAILED },
            ).joinToString("\n\n")
        } else {
            stringResource(R.string.category_confirm_deletion_description) + "\n\n" +
                stringResource(R.string.category_delete_effects)
        },
        dismiss = {
            setDeleteModal1Visible(false)
        },
        // An account can't be deleted before its preview loaded: it decides whether to ask about transfers.
        // If loading failed, the button retries instead; dismissing the dialog is always safe.
        enabled = step != DeleteStep.LOADING,
        buttonText = stringResource(if (step == DeleteStep.FAILED) R.string.try_again else R.string.delete),
        iconStart = if (step == DeleteStep.FAILED) R.drawable.ic_refresh else R.drawable.ic_delete,
    ) {
        when (step) {
            DeleteStep.LOADING -> Unit
            DeleteStep.FAILED -> setDeleteModal1Visible(true) // a new opening loads the preview again
            // Transfers with other accounts need an answer before the type-the-name step.
            DeleteStep.ASK_TRANSFERS -> transferQuestionVisible = true
            DeleteStep.CONFIRM_NAME -> deleteModal3Visible = true
        }
    }

    val transfers = accountDeletion?.transfers
    if (transferQuestionVisible && account != null && transfers != null) {
        OrphanTransfersDialog(
            title = stringResource(R.string.account_delete_transfers_title),
            message = stringResource(
                R.string.account_delete_transfers_message,
                transfers.settled + transfers.planned,
                account.name,
            ),
            summary = transfers,
            confirmText = stringResource(R.string.orphan_transfers_continue),
            dismissText = stringResource(R.string.cc_cancel),
            onConfirm = { keep ->
                keepTransfers = keep
                transferQuestionVisible = false
                deleteModal3Visible = true
            },
            onDismiss = {
                transferQuestionVisible = false
                setDeleteModal1Visible(false)
            },
        )
    }

    DeleteConfirmationModal(
        visible = deleteModal3Visible,
        title = stringResource(id = R.string.confirm_deletion),
        description = if (account != null) {
            stringResource(
                id = R.string.account_confirm_deletion_type_account_name,
                account.name
            )
        } else {
            stringResource(R.string.please_type_category_name, category?.name?.value ?: "")
        },
        hint = if (account != null) stringResource(id = R.string.account_name) else "Category name",
        onAccountNameChange = updateAccountNameConfirmation,
        enableDeletionButton = enableDeletionButton,
        dismiss = {
            updateAccountNameConfirmation("")
            deleteModal3Visible = false
            keepTransfers = null
            setDeleteModal1Visible(false)
        }
    ) {
        onDelete(keepTransfers, session)
        keepTransfers = null
        updateAccountNameConfirmation("")
        setDeleteModal1Visible(false)
    }

    DeleteModal(
        visible = skipAllModalVisible,
        title = stringResource(R.string.confirm_skip_all),
        description = stringResource(R.string.confirm_skip_all_description),
        dismiss = {
            onSkipAllModalVisible(false)
        }
    ) {
        onSkipAllTransactions(overdue)
        onSkipAllModalVisible(false)
    }
}

private fun Boolean.asAlpha(): Float = if (this) 1f else 0f

// Laid out from the start, so nothing jumps; until the data is in, not drawn, tappable or read aloud.
private fun Modifier.shownWhen(loaded: Boolean, alpha: State<Float>): Modifier {
    val faded = graphicsLayer { this.alpha = alpha.value }
    if (loaded) return faded
    return faded
        .clearAndSetSemantics {}
        .pointerInput(Unit) {
            awaitPointerEventScope {
                // Only the lift is taken: no click happens, while a drag still scrolls the list.
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial).changes
                        .filter { it.changedToUp() }
                        .forEach { it.consume() }
                }
            }
        }
}

private const val SkeletonRows = 4

@Composable
private fun SkeletonRow() {
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp)
            .fillMaxWidth()
            .height(96.dp)
            .background(UI.colors.medium, UI.shapes.r4)
    )
}

@Suppress("LongParameterList")
@Composable
private fun Header(
    loaded: Boolean,
    balanceLoaded: Boolean,
    screen: TransactionsScreen,
    history: ImmutableList<TransactionHistoryItem>,
    currency: String,
    baseCurrency: String,
    itemColor: Color,
    account: Account?,
    category: Category?,
    balance: Double,
    balanceBaseCurrency: Double?,
    income: Double,
    expenses: Double,
    onEdit: () -> Unit,
    onDelete: () -> Unit,

    onBalanceClick: () -> Unit,
    showCategoryModal: () -> Unit,
    showAccountModal: () -> Unit,
    treatTransfersAsIncomeExpense: Boolean = false,
) {
    val accountPaint = account?.let {
        val surface = UI.colors.medium
        remember(it.appearance, itemColor, surface) { accountPaint(it.appearance, itemColor, surface) }
    }
    val contrastColor = accountPaint?.ink ?: findContrastTextColor(itemColor)

    // Figures fade in with the data instead of showing 0.00 and then jumping.
    val balanceFigure = animateFloatAsState(
        targetValue = balanceLoaded.asAlpha(),
        animationSpec = FernMotion.standard(FernMotion.Duration.Short),
        label = "balance_figure",
    )
    val figures = animateFloatAsState(
        targetValue = loaded.asAlpha(),
        animationSpec = FernMotion.standard(FernMotion.Duration.Short),
        label = "figures",
    )

    val darkColor = isDarkColor(itemColor)
    // A window side effect: once per colour, not on every recomposition of the header.
    val view = LocalView.current
    LaunchedEffect(darkColor) { setStatusBarDarkTextCompat(view = view, darkText = !darkColor) }

    Column(
        modifier = Modifier
            .then(
                if (accountPaint != null) Modifier.accountBackground(accountPaint) else Modifier.background(itemColor)
            )
    ) {
        Spacer(Modifier.height(20.dp))

        val hideEditAndDeleteButtonForAccountTransfer =
            navigation().heldTransactions(screen.selectionId).none { it.type == TransactionType.TRANSFER }

        ItemStatisticToolbar(
            contrastColor = contrastColor,
            onEdit = onEdit,
            onDelete = onDelete,
            showEditButton = hideEditAndDeleteButtonForAccountTransfer,
            showDeleteButton = hideEditAndDeleteButtonForAccountTransfer,
        )

        Spacer(Modifier.height(24.dp))

        Item(
            contrastColor = contrastColor,
            account = account,
            category = category,
            showAccountModal = showAccountModal,
            showCategoryModal = showCategoryModal
        )

        // An account's balance is protected. A category's total is only income (and so protected as such)
        // when it holds income.
        val privacy = LocalAmountPrivacy.current
        val balanceHidden = if (account != null) privacy.balanceHidden else privacy.incomeHidden && income > 0.0
        val reveal = if (account != null) privacy::revealBalance else privacy::revealIncome
        BalanceRow(
            modifier = Modifier
                .shownWhen(balanceLoaded, balanceFigure)
                .padding(start = 32.dp)
                .testTag("balance")
                .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                    if (balanceHidden) reveal() else onBalanceClick()
                },
            textColor = contrastColor,
            currency = currency,
            balance = balance,
            hiddenMode = balanceHidden,
            balanceAmountPrefix = if (category != null) {
                balancePrefix(
                    income = income,
                    expenses = expenses
                )
            } else {
                null
            }
        )

        if (currency != baseCurrency && baseCurrency.isNotEmpty()) {
            // Laid out (invisible) before the converted balance is known: no jump when it lands.
            BalanceRowMedium(
                modifier = Modifier
                    .graphicsLayer { alpha = if (balanceBaseCurrency == null) 0f else 1f }
                    .shownWhen(balanceLoaded, balanceFigure) // else the previous account's converted balance shows
                    .padding(start = 32.dp)
                    .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                        if (balanceHidden) reveal() else onBalanceClick()
                    },
                textColor = accountPaint?.secondaryInk ?: itemColor.dynamicContrast(),
                currency = baseCurrency,
                balance = balanceBaseCurrency ?: 0.0,
                hiddenMode = balanceHidden,
                balanceAmountPrefix = if (category != null) {
                    balancePrefix(
                        income = income,
                        expenses = expenses
                    )
                } else {
                    null
                }
            )
        }

        Spacer(Modifier.height(20.dp))

        val nav = navigation()
        IncomeExpensesCards(
            modifier = Modifier.shownWhen(loaded, figures),
            history = history,
            currency = currency,
            income = income,
            expenses = expenses,

            hasAddButtons = true,

            itemColor = itemColor,
            incomeHeaderCardClicked = {
                if (account != null) {
                    nav.navigateTo(
                        PieChartStatisticScreen(
                            type = TransactionType.INCOME,
                            accountList = persistentListOf(account.id),
                            filterExcluded = false,
                            treatTransfersAsIncomeExpense = treatTransfersAsIncomeExpense
                        )
                    )
                }
            },
            expenseHeaderCardClicked = {
                if (account != null) {
                    nav.navigateTo(
                        PieChartStatisticScreen(
                            type = TransactionType.EXPENSE,
                            accountList = persistentListOf(account.id),
                            filterExcluded = false,
                            treatTransfersAsIncomeExpense = treatTransfersAsIncomeExpense
                        )
                    )
                }
            }
        ) { trnType ->
            nav.navigateTo(
                EditTransactionScreen(
                    initialTransactionId = null,
                    type = trnType,
                    accountId = account?.id,
                    categoryId = category?.id?.value
                )
            )
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Item(
    contrastColor: Color,
    account: Account?,
    category: Category?,

    showCategoryModal: () -> Unit,
    showAccountModal: () -> Unit,
) {
    Row(
        modifier = Modifier
            .padding(start = 22.dp)
            .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                when {
                    account != null -> {
                        showAccountModal()
                    }

                    category != null -> {
                        showCategoryModal()
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            account != null -> {
                if (hasAccountLogo(account.appearance.logoKey, account.appearance.customLogoPath)) {
                    AccountLogo(
                        logoKey = account.appearance.logoKey,
                        customLogoPath = account.appearance.customLogoPath,
                        name = account.name,
                        color = account.color.toComposeColor(),
                        size = 36.dp,
                    )
                } else {
                    ItemIconMDefaultIcon(
                        iconName = account.icon,
                        defaultIcon = R.drawable.ic_custom_account_m,
                        tint = contrastColor
                    )
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = account.name,
                    style = UI.typo.b1.style(
                        color = contrastColor,
                        fontWeight = FontWeight.ExtraBold
                    )
                )

                if (!account.includeInBalance) {
                    Spacer(Modifier.width(8.dp))

                    Text(
                        text = stringRes(R.string.excluded),
                        style = UI.typo.c.style(
                            color = account.color.toComposeColor().dynamicContrast()
                        )
                    )
                }
            }

            category != null -> {
                ItemIconMDefaultIcon(
                    iconName = category.icon?.id,
                    defaultIcon = R.drawable.ic_custom_category_m,
                    tint = contrastColor
                )

                Spacer(Modifier.width(8.dp))

                Text(
                    text = category.name.value,
                    style = UI.typo.b1.style(
                        color = contrastColor,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
            }

            else -> {
                // Unspecified
                ItemIconMDefaultIcon(
                    iconName = null,
                    defaultIcon = R.drawable.ic_custom_category_m,
                    tint = contrastColor
                )

                Spacer(Modifier.width(8.dp))

                Text(
                    text = Constants.CATEGORY_UNSPECIFIED_NAME,
                    style = UI.typo.b1.style(
                        color = contrastColor,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
            }
        }
    }
}

@Preview
@Composable
private fun BoxWithConstraintsScope.Preview_empty() {
    FernPreview {
        UI(
            period = TimePeriod.currentMonth(
                startDayOfMonth = 1
            ), // preview
            baseCurrency = "BGN",
            currency = "BGN",

            categories = persistentListOf(),
            accounts = persistentListOf(),

            balance = 1314.578,
            balanceBaseCurrency = null,
            income = 8000.0,
            expenses = 6000.0,

            history = persistentListOf(),
            category = null,
            account = Account("DSK", color = GreenDark.toArgb(), icon = "pet"),
            onSetPeriod = { },
            onPreviousMonth = {},
            onNextMonth = {},
            onDelete = { _, _ -> },
            onEditAccount = { _, _ -> },
            onEditCategory = {},
            updateAccountNameConfirmation = {},
            enableDeletionButton = true,
            deleteModal1Visible = false,
            onDeleteModal1Visible = {},
            skipAllModalVisible = false,
            onSkipAllModalVisible = {},
            onChoosePeriodModal = {},
            choosePeriodModal = null,
            screen = TransactionsScreen(),
        )
    }
}

@Preview
@Composable
private fun BoxWithConstraintsScope.Preview_crypto() {
    FernPreview {
        UI(
            period = TimePeriod.currentMonth(
                startDayOfMonth = 1
            ), // preview
            baseCurrency = "BGN",
            currency = "ADA",

            categories = persistentListOf(),
            accounts = persistentListOf(),

            balance = 1314.578,
            balanceBaseCurrency = 2879.28,
            income = 8000.0,
            expenses = 6000.0,

            history = persistentListOf(),
            category = null,
            account = Account(
                name = "DSK",
                color = GreenDark.toArgb(),
                icon = "pet",
                includeInBalance = false
            ),
            onSetPeriod = { },
            onPreviousMonth = {},
            onNextMonth = {},
            onDelete = { _, _ -> },
            onEditAccount = { _, _ -> },
            onEditCategory = {},
            updateAccountNameConfirmation = {},
            enableDeletionButton = true,
            deleteModal1Visible = false,
            onDeleteModal1Visible = {},
            skipAllModalVisible = false,
            onSkipAllModalVisible = {},
            onChoosePeriodModal = {},
            choosePeriodModal = null,
            screen = TransactionsScreen(),
        )
    }
}

@Preview
@Composable
private fun BoxWithConstraintsScope.Preview_empty_upcoming() {
    FernPreview {
        UI(
            period = TimePeriod(month = Month.monthsList().first(), year = 2023),
            baseCurrency = "BGN",
            currency = "BGN",

            categories = persistentListOf(),
            accounts = persistentListOf(),

            balance = 1314.578,
            balanceBaseCurrency = null,
            income = 8000.0,
            expenses = 6000.0,

            history = persistentListOf(),
            category = null,
            account = Account("DSK", color = GreenDark.toArgb(), icon = "pet"),
            onSetPeriod = { },
            onPreviousMonth = {},
            onNextMonth = {},
            onDelete = { _, _ -> },
            onEditAccount = { _, _ -> },
            onEditCategory = {},
            upcoming = persistentListOf(
                Transaction(
                    UUID(1L, 2L),
                    TransactionType.EXPENSE,
                    BigDecimal.valueOf(10L)
                )
            ),
            updateAccountNameConfirmation = {},
            enableDeletionButton = true,
            deleteModal1Visible = false,
            onDeleteModal1Visible = {},
            skipAllModalVisible = false,
            onSkipAllModalVisible = {},
            onChoosePeriodModal = {},
            choosePeriodModal = null,
            screen = TransactionsScreen(),
        )
    }
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionsUiTest(isDark: Boolean) {
    val theme = when (isDark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    FernWalletPreview(theme) {
        Preview_empty_upcoming()
    }
}
