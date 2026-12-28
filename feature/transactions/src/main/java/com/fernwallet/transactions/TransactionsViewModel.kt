@file:Suppress("CyclomaticComplexMethod")

package com.fernwallet.transactions

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewModelScope
import arrow.core.toOption
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.base.legacy.stringRes
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.design.l0_system.RedLight
import com.fernwallet.domain.account.AccountDeletionPreview
import com.fernwallet.domain.account.DeleteAccountUseCase
import com.fernwallet.domain.category.DeleteCategoryUseCase
import com.fernwallet.domain.creditcard.DeleteCreditCardUseCase
import com.fernwallet.frp.then
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.data.model.toCloseTimeRange
import com.fernwallet.legacy.datamodel.temp.toImmutableLegacyTags
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.domain.deprecated.logic.AccountCreator
import com.fernwallet.legacy.utils.computationThread
import com.fernwallet.legacy.utils.dateNowUTC
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.legacy.utils.toSummary
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.TransactionsScreen
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.R
import com.fernwallet.legacy.domain.action.exchange.MissingExchangeRatesAct
import com.fernwallet.wallet.domain.action.account.AccTrnsAct
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.account.CalcAccBalanceAct
import com.fernwallet.wallet.domain.action.account.CalcAccIncomeExpenseAct
import com.fernwallet.wallet.domain.action.exchange.ExchangeAct
import com.fernwallet.wallet.domain.action.settings.BaseCurrencyAct
import com.fernwallet.wallet.domain.action.transaction.LegacyCalcTrnsIncomeExpenseAct
import com.fernwallet.wallet.domain.action.transaction.LegacyTrnsWithDateDivsAct
import com.fernwallet.wallet.domain.deprecated.logic.CategoryCreator
import com.fernwallet.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.fernwallet.wallet.domain.deprecated.logic.WalletAccountLogic
import com.fernwallet.wallet.domain.deprecated.logic.WalletCategoryLogic
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardNotifications
import com.fernwallet.wallet.domain.pure.exchange.ExchangeData
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModalData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.util.UUID
import javax.inject.Inject
import com.fernwallet.legacy.datamodel.Account as LegacyAccount
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import timber.log.Timber

@Stable
@HiltViewModel
class TransactionsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val accountDao: AccountDao,
    private val categoryRepository: CategoryRepository,
    private val fernContext: FernWalletCtx,
    private val nav: Navigation,
    private val accountLogic: WalletAccountLogic,
    private val categoryLogic: WalletCategoryLogic,
    private val categoryCreator: CategoryCreator,
    private val accountCreator: AccountCreator,
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val sharedPrefs: SharedPrefs,
    private val accountsAct: AccountsAct,
    private val missingExchangeRatesAct: MissingExchangeRatesAct,
    private val accTrnsAct: AccTrnsAct,
    private val trnsWithDateDivsAct: LegacyTrnsWithDateDivsAct,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val calcAccBalanceAct: CalcAccBalanceAct,
    private val calcAccIncomeExpenseAct: CalcAccIncomeExpenseAct,
    private val calcTrnsIncomeExpenseAct: LegacyCalcTrnsIncomeExpenseAct,
    private val exchangeAct: ExchangeAct,
    private val transactionMapper: TransactionMapper,
    private val tagRepository: TagRepository,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val creditCardRepository: CreditCardRepository,
    private val creditCardNotifications: CreditCardNotifications,
    private val deleteCreditCardUseCase: DeleteCreditCardUseCase,
    private val deleteAccountUseCase: DeleteAccountUseCase,
    private val deleteCategoryUseCase: DeleteCategoryUseCase,
    private val toaster: Toaster,
    private val resourceProvider: ResourceProvider,
    private val dataObserver: DataObserver,
    bulkActions: com.fernwallet.ui.selection.BulkActions,
) : ComposeViewModel<TransactionsState, TransactionsEvent>() {
    init {
        // e.g. a transaction deleted from this list and restored by Undo.
        viewModelScope.launch {
            dataObserver.writeEvents.collect { event ->
                val screen = startedFor
                if (event is DataWriteEvent.TransactionsChanged && screen != null) {
                    // This screen's account or category may be what was just deleted (the event arrives
                    // before navigation leaves): reloading it would fail. Home reloads on its own.
                    val exists = screenStillExists(screen)
                    // A newer screen took over while this check ran: it is not ours to clear or reload.
                    if (startedFor != screen) return@collect
                    if (!exists) {
                        startedFor = null
                        return@collect
                    }
                    start(screen = screen, timePeriod = period.value, reset = false)
                }
            }
        }
    }

    private val period = mutableStateOf(fernContext.selectedPeriod)

    private suspend fun screenStillExists(screen: TransactionsScreen): Boolean = ioThread {
        screenExistsOrAssume(
            accountId = screen.accountId,
            categoryId = screen.categoryId,
            accountExists = { accountDao.findById(it) != null },
            categoryExists = { categoryRepository.findById(CategoryId(it)) != null },
        )
    }

    // The screen whose rows are loaded: until it is the one shown, it keeps placeholders, not "No transactions"
    // or the previous account's figures (this view model is shared between screens).
    private val loadedFor = mutableStateOf<TransactionsScreen?>(null)
    private val balanceFor = mutableStateOf<TransactionsScreen?>(null)

    // False while any load is in flight: the balance on screen may be out of date, so nothing is adjusted from it.
    private val balanceCurrent = mutableStateOf(false)
    private var loadJob: Job? = null

    // The screen [start] last loaded, to reload it when its transactions change elsewhere.
    private var startedFor: TransactionsScreen? = null
    private val categories = mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private val accounts = mutableStateOf<ImmutableList<LegacyAccount>>(persistentListOf())
    private val baseCurrency = mutableStateOf("")
    private val currency = mutableStateOf("")
    private val balance = mutableDoubleStateOf(0.0)
    private val balanceBaseCurrency = mutableStateOf<Double?>(null)
    private val missingRates = mutableStateOf<ImmutableList<String>>(persistentListOf())
    private val income = mutableDoubleStateOf(0.0)
    private val expenses = mutableDoubleStateOf(0.0)

    // Upcoming
    private val upcoming = mutableStateOf<ImmutableList<Transaction>>(persistentListOf())
    private val upcomingIncome = mutableDoubleStateOf(0.0)
    private val upcomingExpenses = mutableDoubleStateOf(0.0)
    private val upcomingExpanded = mutableStateOf(false)

    // Overdue
    private val overdue = mutableStateOf<ImmutableList<Transaction>>(persistentListOf())
    private val overdueIncome = mutableDoubleStateOf(0.0)
    private val overdueExpenses = mutableDoubleStateOf(0.0)
    private val overdueExpanded = mutableStateOf(true)

    // History
    private val history =
        mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())

    private val account = mutableStateOf<LegacyAccount?>(null)
    private val category = mutableStateOf<Category?>(null)
    private val initWithTransactions = mutableStateOf(false)
    private val treatTransfersAsIncomeExpense = mutableStateOf(false)
    private val accountNameConfirmation = mutableStateOf(selectEndTextFieldValue(""))
    private val enableDeletionButton = mutableStateOf(false)
    private val skipAllModalVisible = mutableStateOf(false)
    private val deleteModal1Visible = mutableStateOf(false)

    private val deletion = AccountDeletionSessions()
    private val selection = com.fernwallet.ui.selection.SelectionHost(bulkActions, viewModelScope)
    private val tags = mutableStateOf<ImmutableList<com.fernwallet.data.model.Tag>>(persistentListOf())
    private val choosePeriodModal = mutableStateOf<ChoosePeriodModalData?>(null)

    @Composable
    override fun uiState(): TransactionsState {
        return TransactionsState(
            period = getPeriod(),
            baseCurrency = getBaseCurrency(),
            currency = getCurrency(),
            categories = getCategories(),
            accounts = getAccounts(),
            account = getAccount(),
            category = getCategory(),
            balance = getBalance(),
            balanceBaseCurrency = getBalanceBaseCurrency(),
            income = getIncome(),
            expenses = getExpenses(),
            initWithTransactions = getInitWithTransactions(),
            treatTransfersAsIncomeExpense = getTreatTransfersAsIncomeExpense(),
            history = getHistory(),
            upcoming = getUpcoming(),
            upcomingExpanded = getUpcomingExpanded(),
            upcomingIncome = getUpcomingIncome(),
            upcomingExpenses = getUpcomingExpenses(),
            overdue = getOverdue(),
            overdueExpanded = getOverdueExpanded(),
            overdueIncome = getOverdueIncome(),
            overdueExpenses = getOverdueExpenses(),
            enableDeletionButton = getEnableDeletionButton(),
            skipAllModalVisible = getSkipAllModalVisible(),
            deleteModal1Visible = getDeleteModal1Visible(),
            choosePeriodModal = getChoosePeriodModal(),
            missingRates = missingRates.value,
            loadedFor = loadedFor.value,
            balanceFor = balanceFor.value,
            balanceCurrent = balanceCurrent.value,
            selectedIds = selection.ids,
            selectionTotal = selection.total { selectedAmounts() },
            selectionBusy = selection.busy,
            tags = tags.value,
            accountDeletion = deletion.current?.let { session ->
                val load = session.load
                if (load is AccountDeletionSessions.Load.Loading) {
                    null
                } else {
                    val preview = (load as? AccountDeletionSessions.Load.Ready)?.preview
                    AccountDeletionUi(
                        session = session.id,
                        counts = preview?.let { DeletionCounts(it.transactions, it.plannedPaymentRules) },
                        // Stranded rows (no other account) are already counted in transactions.
                        transfers = preview?.transfers?.takeIf { t -> t.transfers.isNotEmpty() }?.toSummary()?.copy(
                            stranded = 0
                        ),
                        loadFailed = load is AccountDeletionSessions.Load.Failed,
                    )
                }
            },
        )
    }

    @Composable
    private fun getPeriod(): TimePeriod {
        return period.value
    }

    @Composable
    private fun getBaseCurrency(): String {
        return baseCurrency.value
    }

    @Composable
    private fun getAccount(): LegacyAccount? {
        return account.value
    }

    @Composable
    private fun getCurrency(): String {
        return currency.value
    }

    @Composable
    private fun getCategories(): ImmutableList<Category> {
        return categories.value
    }

    @Composable
    private fun getAccounts(): ImmutableList<LegacyAccount> {
        return accounts.value
    }

    @Composable
    private fun getCategory(): Category? {
        return category.value
    }

    @Composable
    private fun getBalance(): Double {
        return balance.doubleValue
    }

    @Composable
    private fun getBalanceBaseCurrency(): Double? {
        return balanceBaseCurrency.value
    }

    @Composable
    private fun getIncome(): Double {
        return income.doubleValue
    }

    @Composable
    private fun getExpenses(): Double {
        return expenses.doubleValue
    }

    @Composable
    private fun getInitWithTransactions(): Boolean {
        return initWithTransactions.value
    }

    @Composable
    private fun getTreatTransfersAsIncomeExpense(): Boolean {
        return treatTransfersAsIncomeExpense.value
    }

    @Composable
    private fun getUpcomingExpenses(): Double {
        return upcomingExpenses.doubleValue
    }

    @Composable
    private fun getUpcoming(): ImmutableList<Transaction> {
        return upcoming.value
    }

    @Composable
    private fun getUpcomingExpanded(): Boolean {
        return upcomingExpanded.value
    }

    @Composable
    private fun getUpcomingIncome(): Double {
        return upcomingIncome.doubleValue
    }

    @Composable
    private fun getHistory(): ImmutableList<TransactionHistoryItem> {
        return history.value
    }

    @Composable
    private fun getOverdue(): ImmutableList<Transaction> {
        return overdue.value
    }

    @Composable
    private fun getOverdueExpanded(): Boolean {
        return overdueExpanded.value
    }

    @Composable
    private fun getOverdueIncome(): Double {
        return overdueIncome.doubleValue
    }

    @Composable
    private fun getOverdueExpenses(): Double {
        return overdueExpenses.doubleValue
    }

    @Composable
    private fun getEnableDeletionButton(): Boolean {
        return enableDeletionButton.value
    }

    @Composable
    private fun getSkipAllModalVisible(): Boolean {
        return skipAllModalVisible.value
    }

    @Composable
    private fun getDeleteModal1Visible(): Boolean {
        return deleteModal1Visible.value
    }

    @Composable
    private fun getChoosePeriodModal(): ChoosePeriodModalData? {
        return choosePeriodModal.value
    }

    private fun visibleTransactions(): List<Transaction> = history.value.filterIsInstance<Transaction>()

    private fun selectedAmounts(): List<com.fernwallet.domain.bulk.SelectedAmount> = visibleTransactions()
        .filter { it.id in selection.ids }
        .map { trn ->
            com.fernwallet.domain.bulk.SelectedAmount(
                trn.type,
                trn.amount,
                accounts.value.firstOrNull { it.id == trn.accountId }?.currency?.takeIf { it.isNotBlank() }
                    ?: baseCurrency.value,
            )
        }

    override fun onEvent(event: TransactionsEvent) {
        when (event) {
            is TransactionsEvent.ToggleSelect -> selection.toggle(event.id)
            TransactionsEvent.ClearSelection -> selection.clear()
            is TransactionsEvent.Bulk -> {
                selection.retain(visibleTransactions().map { it.id })
                selection.run(event.change)
            }

            is TransactionsEvent.Delete -> delete(event.screen, event.keepTransfers, event.session)
            is TransactionsEvent.EditAccount -> editAccount(
                event.screen,
                event.account,
                event.newBalance
            )

            is TransactionsEvent.EditCategory -> editCategory(event.updatedCategory)
            is TransactionsEvent.NextMonth -> nextMonth(event.screen)
            is TransactionsEvent.PayOrGet -> payOrGet(event.screen, event.transaction)
            is TransactionsEvent.PreviousMonth -> previousMonth(event.screen)
            is TransactionsEvent.SetPeriod -> setPeriod(event.screen, event.period)
            is TransactionsEvent.SkipTransaction -> skipTransaction(event.screen, event.transaction)
            is TransactionsEvent.SkipTransactions -> skipTransactions(
                event.screen,
                event.transactions
            )

            is TransactionsEvent.UpdateAccountDeletionState -> updateAccountDeletionState(
                event.confirmationText
            )

            is TransactionsEvent.SetOverdueExpanded -> setOverdueExpanded(event.expanded)
            is TransactionsEvent.SetUpcomingExpanded -> setUpcomingExpanded(event.expanded)
            is TransactionsEvent.SetSkipAllModalVisible -> setSkipAllModalVisible(event.visible)
            is TransactionsEvent.OnDeleteModal1Visible -> setDeleteModal1Visible(event.delete)
            is TransactionsEvent.OnChoosePeriodModalData -> setChoosePeriodModalData(event.data)
        }
    }

    // Loads everything first and publishes it in one snapshot: one recomposition when the data
    // lands, instead of a dozen spread over the screen transition.
    @Suppress("LongMethod")
    private suspend fun initForAccount(screen: TransactionsScreen, accountId: UUID) {
        val initialAccount = ioThread {
            accountDao.findById(accountId)?.toLegacyDomain()
        } ?: return // deleted meanwhile: nothing to show, and the screen is being left
        val range = period.value.toRange(fernContext.startDayOfMonth, timeConverter, timeProvider)
        val accountCurrency = initialAccount.currency?.takeIf { it.isNotBlank() } ?: currency.value

        val account = accountRepository.findById(AccountId(accountId)) ?: return

        val includeTransfersInCalc =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false)
        val base = baseCurrency.value
        val previousBalanceInBase = balanceBaseCurrency.value

        // Off the main thread, so the screen's opening animation keeps its frames. The rows are shown as soon as
        // they are read; the balance, which goes through the account's whole history, follows.
        coroutineScope {
            val balanceValue = async(Dispatchers.Default) {
                calcAccBalanceAct(CalcAccBalanceAct.Input(account = account)).balance.toDouble()
            }
            val data = computationThread {
                coroutineScope {
                    val incomeExpensePair = async {
                        calcAccIncomeExpenseAct(
                            CalcAccIncomeExpenseAct.Input(
                                account = account,
                                range = range.toCloseTimeRange(),
                                includeTransfersInCalc = includeTransfersInCalc
                            )
                        ).incomeExpensePair
                    }
                    val historyValue = async {
                        (
                            accTrnsAct then {
                                trnsWithDateDivsAct(
                                    LegacyTrnsWithDateDivsAct.Input(
                                        baseCurrency = base,
                                        transactions = with(transactionMapper) {
                                            it.map {
                                                val tags =
                                                    tagRepository.findByIds(it.tags).toImmutableLegacyTags()
                                                it.toEntity().toLegacyDomain(tags = tags)
                                            }
                                        }
                                    )
                                )
                            }
                            )(
                            AccTrnsAct.Input(
                                accountId = initialAccount.id,
                                range = range.toCloseTimeRange()
                            )
                        ).toImmutableList()
                    }
                    val due = async {
                        ioThread {
                            with(transactionMapper) {
                                DueValues(
                                    upcomingIncome = accountLogic.calculateUpcomingIncome(initialAccount, range),
                                    upcomingExpenses = accountLogic.calculateUpcomingExpenses(initialAccount, range),
                                    upcoming = accountLogic.upcoming(initialAccount, range)
                                        .map { it.toEntity().toLegacyDomain() }.toImmutableList(),
                                    overdueIncome = accountLogic.calculateOverdueIncome(initialAccount, range),
                                    overdueExpenses = accountLogic.calculateOverdueExpenses(initialAccount, range),
                                    overdue = accountLogic.overdue(initialAccount, range)
                                        .map { it.toEntity().toLegacyDomain() }.toImmutableList(),
                                )
                            }
                        }
                    }
                    AccountValues(
                        income = incomeExpensePair.await().income.toDouble(),
                        expenses = incomeExpensePair.await().expense.toDouble(),
                        history = historyValue.await(),
                        due = due.await(),
                    )
                }
            }
            Snapshot.withMutableSnapshot {
                this@TransactionsViewModel.account.value = initialAccount
                currency.value = accountCurrency
                income.doubleValue = data.income
                expenses.doubleValue = data.expenses
                history.value = data.history
                upcomingIncome.doubleValue = data.due.upcomingIncome
                upcomingExpenses.doubleValue = data.due.upcomingExpenses
                upcoming.value = data.due.upcoming
                overdueIncome.doubleValue = data.due.overdueIncome
                overdueExpenses.doubleValue = data.due.overdueExpenses
                overdue.value = data.due.overdue
                loadedFor.value = screen
            }

            val balanceRead = balanceValue.await()
            val balanceInBase = if (base != accountCurrency) {
                computationThread {
                    exchangeAct(
                        ExchangeAct.Input(
                            data = ExchangeData(baseCurrency = base, fromCurrency = accountCurrency.toOption()),
                            amount = balanceRead.toBigDecimal()
                        )
                    ).getOrNull()?.toDouble()
                }
            } else {
                previousBalanceInBase
            }
            Snapshot.withMutableSnapshot {
                balance.doubleValue = balanceRead
                balanceBaseCurrency.value = balanceInBase
                balanceFor.value = screen
            }
        }
    }

    private class AccountValues(
        val income: Double,
        val expenses: Double,
        val history: ImmutableList<TransactionHistoryItem>,
        val due: DueValues,
    )

    private class DueValues(
        val upcomingIncome: Double,
        val upcomingExpenses: Double,
        val upcoming: ImmutableList<Transaction>,
        val overdueIncome: Double,
        val overdueExpenses: Double,
        val overdue: ImmutableList<Transaction>,
    )

    private suspend fun initForCategory(categoryId: UUID, accountFilterList: List<UUID>) {
        val accountFilterSet = accountFilterList.toSet()
        val initialCategory = ioThread {
            categoryRepository.findById(CategoryId(categoryId))
        } ?: return // deleted meanwhile: the screen is being left
        category.value = initialCategory
        val range = period.value.toRange(fernContext.startDayOfMonth, timeConverter, timeProvider)

        balance.doubleValue = ioThread {
            categoryLogic.calculateCategoryBalance(initialCategory, range, accountFilterSet)
        }

        income.doubleValue = ioThread {
            categoryLogic.calculateCategoryIncome(initialCategory, range, accountFilterSet)
        }

        expenses.doubleValue = ioThread {
            categoryLogic.calculateCategoryExpenses(initialCategory, range, accountFilterSet)
        }

        history.value = ioThread {
            categoryLogic.historyByCategoryAccountWithDateDividers(
                initialCategory,
                range,
                accountFilterSet = accountFilterList.toSet(),
            ).toImmutableList()
        }

        // Upcoming
        // TODO: Rework Upcoming to FP
        upcomingIncome.doubleValue = ioThread {
            categoryLogic.calculateUpcomingIncomeByCategory(initialCategory, range)
        }

        upcomingExpenses.doubleValue = ioThread {
            categoryLogic.calculateUpcomingExpensesByCategory(initialCategory, range)
        }

        upcoming.value = ioThread {
            categoryLogic.upcomingByCategoryLegacy(initialCategory, range).toImmutableList()
        }

        // Overdue
        // TODO: Rework Overdue to FP
        overdueIncome.doubleValue = ioThread {
            categoryLogic.calculateOverdueIncomeByCategory(initialCategory, range)
        }

        overdueExpenses.doubleValue = ioThread {
            categoryLogic.calculateOverdueExpensesByCategory(initialCategory, range)
        }

        overdue.value =
            ioThread {
                categoryLogic.overdueByCategoryLegacy(initialCategory, range).toImmutableList()
            }
    }

    private suspend fun initForCategoryWithTransactions(
        categoryId: UUID,
        accountFilterList: List<UUID>,
        transactions: List<Transaction>,
    ) {
        computationThread {
            initWithTransactions.value = true

            val trans = transactions.filter {
                it.type != TransactionType.TRANSFER && it.categoryId == categoryId
            }

            val accountFilterSet = accountFilterList.toSet()
            val initialCategory = ioThread {
                categoryRepository.findById(CategoryId(categoryId))
            } ?: return@computationThread // deleted meanwhile: the screen is being left
            category.value = initialCategory
            val range =
                period.value.toRange(fernContext.startDayOfMonth, timeConverter, timeProvider)

            val incomeTrans = transactions.filter {
                it.categoryId == categoryId && it.type == TransactionType.INCOME
            }

            val expenseTrans = transactions.filter {
                it.categoryId == categoryId && it.type == TransactionType.EXPENSE
            }

            balance.value = ioThread {
                categoryLogic.calculateCategoryBalance(
                    initialCategory,
                    range,
                    accountFilterSet,
                    transactions = trans
                )
            }

            income.value = ioThread {
                categoryLogic.calculateCategoryIncome(
                    incomeTransaction = incomeTrans,
                    accountFilterSet = accountFilterSet
                )
            }

            expenses.doubleValue = ioThread {
                categoryLogic.calculateCategoryExpenses(
                    expenseTransactions = expenseTrans,
                    accountFilterSet = accountFilterSet
                )
            }

            history.value = ioThread {
                categoryLogic.historyByCategoryAccountWithDateDividers(
                    initialCategory,
                    range,
                    accountFilterSet = accountFilterList.toSet(),
                    transactions = trans
                ).toImmutableList()
            }

            // Upcoming
            // TODO: Rework Upcoming to FP
            upcomingIncome.doubleValue = ioThread {
                categoryLogic.calculateUpcomingIncomeByCategory(initialCategory, range)
            }

            upcomingExpenses.doubleValue = ioThread {
                categoryLogic.calculateUpcomingExpensesByCategory(initialCategory, range)
            }

            upcoming.value = ioThread {
                categoryLogic.upcomingByCategoryLegacy(initialCategory, range).toImmutableList()
            }

            // Overdue
            // TODO: Rework Overdue to FP
            overdueIncome.doubleValue = ioThread {
                categoryLogic.calculateOverdueIncomeByCategory(initialCategory, range)
            }

            overdueExpenses.doubleValue = ioThread {
                categoryLogic.calculateOverdueExpensesByCategory(initialCategory, range)
            }

            overdue.value =
                ioThread {
                    categoryLogic.overdueByCategoryLegacy(initialCategory, range).toImmutableList()
                }
        }
    }

    private suspend fun initForUnspecifiedCategory() {
        val range = period.value.toRange(fernContext.startDayOfMonth, timeConverter, timeProvider)

        balance.doubleValue = ioThread {
            categoryLogic.calculateUnspecifiedBalance(range)
        }

        income.doubleValue = ioThread {
            categoryLogic.calculateUnspecifiedIncome(range)
        }

        expenses.doubleValue = ioThread {
            categoryLogic.calculateUnspecifiedExpenses(range)
        }

        history.value = ioThread {
            categoryLogic.historyUnspecified(range).toImmutableList()
        }

        // Upcoming
        upcomingIncome.doubleValue = ioThread {
            categoryLogic.calculateUpcomingIncomeUnspecified(range)
        }

        upcomingExpenses.value = ioThread {
            categoryLogic.calculateUpcomingExpensesUnspecified(range)
        }

        upcoming.value = ioThread {
            categoryLogic.upcomingUnspecifiedLegacy(range).toImmutableList()
        }

        // Overdue
        overdueIncome.doubleValue = ioThread {
            categoryLogic.calculateOverdueIncomeUnspecified(range)
        }

        overdueExpenses.doubleValue = ioThread {
            categoryLogic.calculateOverdueExpensesUnspecified(range)
        }

        overdue.value = ioThread { categoryLogic.overdueUnspecifiedLegacy(range).toImmutableList() }
    }

    private suspend fun initForAccountTransfersCategory(
        accountFilterList: List<UUID>,
        transactions: List<Transaction>,
    ) {
        initWithTransactions.value = true
        val accountTransferCategory = Category(
            name = NotBlankTrimmedString.unsafe(stringRes(R.string.account_transfers)),
            color = ColorInt(RedLight.toArgb()),
            icon = IconAsset.unsafe("transfer"),
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )
        category.value = accountTransferCategory
        val accountFilterIdSet = accountFilterList.toHashSet()
        val trans = transactions.filter {
            it.categoryId == null && (
                accountFilterIdSet.contains(it.accountId) || accountFilterIdSet.contains(
                    it.toAccountId
                )
                ) && it.type == TransactionType.TRANSFER
        }

        val historyIncomeExpense = calcTrnsIncomeExpenseAct(
            LegacyCalcTrnsIncomeExpenseAct.Input(
                transactions = trans,
                accounts = accountFilterList.mapNotNull { accID -> accounts.value.find { it.id == accID } },
                baseCurrency = baseCurrency.value
            )
        )

        income.doubleValue = historyIncomeExpense.transferIncome.toDouble()
        expenses.doubleValue = historyIncomeExpense.transferExpense.toDouble()
        balance.doubleValue = income.doubleValue - expenses.doubleValue
        history.value = trnsWithDateDivsAct(
            LegacyTrnsWithDateDivsAct.Input(
                baseCurrency = baseCurrency.value,
                transactions = transactions
            )
        ).toImmutableList()
    }

    /** Category totals include every account; an account's screen only converts its own currency. */
    private suspend fun missingRates(accountId: UUID?, baseCurrency: String): ImmutableList<String> {
        val missing = missingExchangeRatesAct(baseCurrency, withExcluded = true)
        val account = accountId?.let { id -> accounts.value.find { it.id == id } } ?: return missing.toImmutableList()
        val own = (account.currency ?: baseCurrency).trim().uppercase()
        return missing.filter { it == own }.toImmutableList()
    }

    private fun reset() {
        account.value = null
        category.value = null
    }

    private fun setUpcomingExpanded(expanded: Boolean) {
        upcomingExpanded.value = expanded
    }

    private fun setOverdueExpanded(expanded: Boolean) {
        overdueExpanded.value = expanded
    }

    private fun setPeriod(
        screen: TransactionsScreen,
        period: TimePeriod,
    ) {
        start(
            screen = screen,
            timePeriod = period,
            reset = false
        )
    }

    private fun setSkipAllModalVisible(visible: Boolean) {
        skipAllModalVisible.value = visible
    }

    private fun nextMonth(screen: TransactionsScreen) {
        val month = period.value.month
        val year = period.value.year ?: dateNowUTC().year
        if (month != null) {
            start(
                screen = screen,
                timePeriod = month.incrementMonthPeriod(fernContext, 1L, year),
                reset = false
            )
        }
    }

    private fun previousMonth(screen: TransactionsScreen) {
        val month = period.value.month
        val year = period.value.year ?: dateNowUTC().year
        if (month != null) {
            start(
                screen = screen,
                timePeriod = month.incrementMonthPeriod(fernContext, -1L, year),
                reset = false
            )
        }
    }

    private fun delete(screen: TransactionsScreen, keepTransfers: Boolean?, session: Long?) {
        val accountId = screen.accountId
        if (accountId != null) {
            // Synchronously: the dialog closes (and ends the session) right after sending this event.
            val ready = deletion.take(session, accountId) ?: return
            viewModelScope.launch {
                try {
                    deleteAccount(accountId, ready.preview, keepTransfers)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Account deletion failed; nothing was changed")
                    toaster.error(R.string.orphan_recovery_failed)
                } finally {
                    deletion.finished()
                }
            }
            return
        }
        viewModelScope.launch {
            try {
                screen.categoryId?.let { deleteCategory(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One database transaction: it rolled back, and the screen stays open on the category.
                Timber.e(e, "Category deletion failed; nothing was changed")
                toaster.error(R.string.orphan_recovery_failed)
            }
        }
    }

    private suspend fun deleteAccount(accountId: UUID, preview: AccountDeletionPreview?, keepTransfers: Boolean?) {
        ioThread {
            val id = AccountId(accountId)
            if (creditCardRepository.findByAccountId(id) != null) {
                // Keeps bill payments in the paying accounts instead of orphaning them.
                creditCardNotifications.cancelForCard(accountId)
                deleteCreditCardUseCase.delete(id, fallbackTitle = null)
            } else {
                preview ?: return@ioThread // an account's session is only ready with its preview
                val deleted = deleteAccountUseCase.delete(
                    preview = preview,
                    choice = keepTransfers?.let {
                        if (it) OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS else OrphanTransferChoice.DELETE
                    },
                    fallbackTitle = account.value?.takeIf { it.id == accountId }?.name?.let {
                        resourceProvider.getString(R.string.account_delete_transfer_title, it)
                    },
                )
                if (!deleted) {
                    // The preview the user answered is out of date: nothing was deleted.
                    toaster.show(R.string.account_delete_stale)
                    return@ioThread
                }
            }

            nav.back()
        }
    }

    private suspend fun deleteCategory(categoryId: UUID) {
        ioThread {
            deleteCategoryUseCase.delete(CategoryId(categoryId))

            nav.back()
        }
    }

    private fun setDeleteModal1Visible(delete: Boolean) {
        deleteModal1Visible.value = delete
        val session = deletion.open(startedFor?.accountId?.takeIf { delete })
        if (session != null) {
            viewModelScope.launch {
                val load = try {
                    ioThread {
                        val id = AccountId(session.account)
                        // A card keeps its own rule (payments stay in the paying accounts): no question.
                        val preview = if (creditCardRepository.findByAccountId(id) != null) {
                            null
                        } else {
                            deleteAccountUseCase.preview(id)
                        }
                        AccountDeletionSessions.Load.Ready(preview)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Couldn't load the account deletion preview")
                    AccountDeletionSessions.Load.Failed
                }
                // A late result for an older session or another account must not replace this one.
                deletion.loaded(session, load)
            }
        }
    }

    private fun setChoosePeriodModalData(data: ChoosePeriodModalData?) {
        choosePeriodModal.value = data
    }

    private fun editCategory(updatedCategory: Category) {
        viewModelScope.launch {
            categoryCreator.editCategory(updatedCategory) {
                category.value = it
            }
        }
    }

    private fun editAccount(
        screen: TransactionsScreen,
        account: LegacyAccount,
        newBalance: Double,
    ) {
        viewModelScope.launch {
            accountCreator.editAccount(account, newBalance) {
                start(
                    screen = screen,
                    timePeriod = period.value,
                    reset = false
                )
            }
        }
    }

    private fun payOrGet(screen: TransactionsScreen, transaction: Transaction) {
        viewModelScope.launch {
            plannedPaymentsLogic.payOrGetLegacy(transaction = transaction) {
                start(
                    screen = screen,
                    reset = false
                )
            }
        }
    }

    private fun skipTransaction(screen: TransactionsScreen, transaction: Transaction) {
        viewModelScope.launch {
            plannedPaymentsLogic.payOrGetLegacy(
                transaction = transaction,
                skipTransaction = true
            ) {
                start(
                    screen = screen,
                    reset = false
                )
            }
        }
    }

    private fun skipTransactions(screen: TransactionsScreen, transactions: List<Transaction>) {
        viewModelScope.launch {
            plannedPaymentsLogic.payOrGetLegacy(
                transactions = transactions,
                skipTransaction = true
            ) {
                start(
                    screen = screen,
                    reset = false
                )
            }
        }
    }

    private fun updateAccountDeletionState(confirmationText: String) {
        accountNameConfirmation.value = selectEndTextFieldValue(confirmationText)
        enableDeletionButton.value = account.value?.name == confirmationText ||
            category.value?.name?.value == confirmationText
    }

    fun start(
        screen: TransactionsScreen,
        timePeriod: TimePeriod? = fernContext.selectedPeriod,
        reset: Boolean = true,
    ) {
        startedFor = screen
        // Another screen's rows and balance are not this one's, also not after a load that was cancelled.
        if (loadedFor.value != screen) loadedFor.value = null
        if (balanceFor.value != screen) balanceFor.value = null
        balanceCurrent.value = false
        if (reset) {
            reset()
            // The first frame already has the account's colour and name (from the in-memory
            // cache Home keeps), so the opening card grows into the right header, not a grey one.
            screen.accountId?.let { id -> fernContext.accountMap[id] }?.let { cached ->
                account.value = cached
                cached.currency?.takeIf { it.isNotBlank() }?.let { currency.value = it }
            }
            screen.categoryId?.let { id -> fernContext.categoryMap[id] }?.let { category.value = it }
        }

        loadJob?.cancel() // a quicker, newer load must not be overwritten by this one
        loadJob = viewModelScope.launch {
            period.value = timePeriod ?: fernContext.selectedPeriod

            val baseCurrencyValue = baseCurrencyAct(Unit)
            baseCurrency.value = baseCurrencyValue
            // An account's currency is set with its data; resetting it here made the header flicker.
            if (screen.accountId == null || currency.value.isBlank()) currency.value = baseCurrency.value

            coroutineScope {
                launch { categories.value = categoryRepository.findAll().toImmutableList() }
                launch { tags.value = tagRepository.findAll().toImmutableList() }
                launch {
                    accounts.value = accountsAct(Unit)
                    missingRates.value = missingRates(screen.accountId, baseCurrencyValue) // reads the accounts
                }
            }
            initWithTransactions.value = false
            val held = nav.heldTransactions(screen.selectionId)
            treatTransfersAsIncomeExpense.value =
                sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false)

            when {
                screen.accountId != null -> {
                    initForAccount(screen, screen.accountId!!)
                }

                screen.categoryId != null && held.isEmpty() -> {
                    initForCategory(screen.categoryId!!, screen.accountIdFilterList)
                }
                // unspecifiedCategory==false is explicitly checked to accommodate for a temp
                // AccountTransfers Category during Reports Screen
                screen.categoryId != null && held.isNotEmpty() &&
                    screen.unspecifiedCategory == false -> {
                    initForCategoryWithTransactions(
                        screen.categoryId!!,
                        screen.accountIdFilterList,
                        held
                    )
                }

                screen.unspecifiedCategory == true && held.isNotEmpty() -> {
                    initForAccountTransfersCategory(
                        screen.accountIdFilterList,
                        held
                    )
                }

                screen.unspecifiedCategory == true -> {
                    initForUnspecifiedCategory()
                }

                else -> error("no id provided")
            }
            // An account that couldn't be read leaves the placeholders, not another screen's figures.
            if (screen.accountId == null || account.value?.id == screen.accountId) {
                loadedFor.value = screen
                balanceFor.value = screen
                balanceCurrent.value = true
            }
        }
    }
}
