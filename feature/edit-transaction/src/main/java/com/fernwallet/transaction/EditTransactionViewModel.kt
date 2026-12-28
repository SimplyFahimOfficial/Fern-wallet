package com.fernwallet.transaction

import com.fernwallet.base.trace.traceAsync
import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.Tag
import com.fernwallet.data.model.TagId
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.primitive.AssociationId
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.domain.features.Features
import com.fernwallet.legacy.data.EditTransactionDisplayLoan
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.temp.toDomain
import com.fernwallet.legacy.domain.deprecated.logic.AccountCreator
import com.fernwallet.legacy.domain.deprecated.logic.loantrasactions.MissingLoanRateException
import com.fernwallet.legacy.utils.computationThread
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.legacy.utils.toLowerCaseLocal
import com.fernwallet.legacy.utils.uiThread
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.time.impl.DateTimePicker
import com.fernwallet.wallet.domain.action.account.AccountByIdAct
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.account.selectable
import com.fernwallet.wallet.domain.action.transaction.TrnByIdAct
import com.fernwallet.wallet.domain.data.CustomExchangeRateState
import com.fernwallet.wallet.domain.deprecated.logic.CategoryCreator
import com.fernwallet.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.fernwallet.wallet.domain.deprecated.logic.SmartTitleSuggestionsLogic
import com.fernwallet.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.fernwallet.wallet.domain.deprecated.logic.loantrasactions.LoanTransactionsLogic
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateCategoryData
import com.fernwallet.wallet.domain.pure.exchange.ExchangeMathContext
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.domain.forms.FormField
import com.fernwallet.domain.forms.FormIssue
import com.fernwallet.domain.forms.FormValidators
import com.fernwallet.domain.forms.errorFor
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.ui.notice.NoticeController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

@Suppress("LargeClass")
@Stable
@SuppressLint("StaticFieldLeak")
@HiltViewModel
class EditTransactionViewModel @Inject constructor(
    @ApplicationContext
    private val context: Context,
    private val toaster: Toaster,
    private val loanDao: LoanDao,
    private val settingsDao: SettingsDao,
    private val nav: Navigation,
    private val sharedPrefs: SharedPrefs,
    private val exchangeRatesLogic: ExchangeRatesLogic,
    private val categoryCreator: CategoryCreator,
    private val accountCreator: AccountCreator,
    private val plannedPaymentsLogic: PlannedPaymentsLogic,
    private val smartTitleSuggestionsLogic: SmartTitleSuggestionsLogic,
    private val loanTransactionsLogic: LoanTransactionsLogic,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val trnByIdAct: TrnByIdAct,
    private val accountByIdAct: AccountByIdAct,
    private val transactionRepo: TransactionRepository,
    private val transactionMapper: TransactionMapper,
    private val tagRepository: TagRepository,
    private val tagMapper: TagMapper,
    private val features: Features,
    private val timeConverter: TimeConverter,
    private val timeProvider: TimeProvider,
    private val dateTimePicker: DateTimePicker,
    private val creditCardRepository: CreditCardRepository,
    private val undoController: NoticeController,
    private val dataObserver: DataObserver,
    private val transactionRunner: DbTransactionRunner,
    private val logoutLogic: LogoutLogic,
    private val savedState: SavedStateHandle,
) : ComposeViewModel<EditTransactionViewState, EditTransactionViewEvent>() {

    private var transactionType by mutableStateOf(TransactionType.EXPENSE)
    private var initialTitle by mutableStateOf<String?>(null)
    private var titleSuggestions by mutableStateOf(persistentSetOf<String>())
    private var currency by mutableStateOf("")
    private var description by mutableStateOf<String?>(null)
    private var dateTime by mutableStateOf<Instant?>(null)
    private var dueDate by mutableStateOf<Instant?>(null)
    private var accounts by mutableStateOf<ImmutableList<Account>>(persistentListOf())

    /** Closed credit cards: not offered in the account pickers... */
    private var closedCardIds: Set<UUID> = emptySet()

    /** ...unless this transaction already uses them. */
    private var usedAccountIds: Set<UUID> = emptySet()
    private var categories by mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private var tags by mutableStateOf<ImmutableList<Tag>>(persistentListOf())
    private var transactionAssociatedTags by mutableStateOf<ImmutableList<TagId>>(persistentListOf())
    private var account by mutableStateOf<Account?>(null)
    private var toAccount by mutableStateOf<Account?>(null)
    private var category by mutableStateOf<Category?>(null)
    private var amount by mutableDoubleStateOf(0.0)
    private var hasChanges by mutableStateOf(false)
    private var displayLoanHelper by mutableStateOf(EditTransactionDisplayLoan())

    private var paidHistory: Instant? = null

    // This is used to when the transaction is associated with a loan/loan record,
    // used to indicate the background updating of loan/loanRecord data
    private var backgroundProcessingStarted by mutableStateOf(false)

    private var customExchangeRateState by mutableStateOf(CustomExchangeRateState())

    /** What stopped the last Save, shown under the amount until the user changes something. */
    private var formIssues by mutableStateOf<List<FormIssue>>(emptyList())

    private var loadedTransaction: Transaction? = null
    private var editMode = false

    // Used for optimising in updating all loan/loanRecords
    private var accountsChanged = false

    private var title by mutableStateOf<String?>(null)
    private var draftJob: Job? = null
    private lateinit var baseUserCurrency: String
    private var tagSearchJob: Job? = null
    private val tagSearchDebounceTimeInMills: Long = 500

    // True from [preview] until [start] has loaded: what is on screen must not be cleared in between.
    private var previewing by mutableStateOf(false)

    /**
     * Shows what the tapped row already knew, before the database answers. Display only: nothing can be changed or
     * saved until [start] has loaded the stored transaction, which then replaces all of it.
     */
    fun preview(
        transaction: Transaction,
        account: Account,
        toAccount: Account?,
        category: Category?,
        knownAccounts: List<Account>,
    ) {
        if (loadedTransaction != null) return
        previewing = true
        accounts = knownAccounts.toImmutableList()
        baseUserCurrency = account.currency.orEmpty()
        show(transaction, DisplayLookups(account, toAccount, category, EditTransactionDisplayLoan()))
    }

    fun start(screen: EditTransactionScreen) {
        // Starting again (rotation) resets the state below; the draft in the handle must not be overwritten by it.
        draftJob?.cancel()
        viewModelScope.launch {
            editMode = screen.initialTransactionId != null

            baseUserCurrency = baseCurrency()

            val tagList = async { getAllTags() }

            val existingTransaction = screen.initialTransactionId?.let { trnByIdAct(it) }
            // A draft of a transaction that was written meanwhile is not applied: it would be saved twice.
            val draft = if (editMode) null else readDraft()
            // Closed credit cards keep their history but aren't offered for new transactions
            // (unless this transaction already uses them).
            closedCardIds = creditCardRepository.findClosedCardIds()
            usedAccountIds = setOfNotNull(existingTransaction?.accountId, existingTransaction?.toAccountId)
            val eligibleAccounts = eligible(accountsAct(Unit))
            // No usable account (none at all, or only closed cards): never fall back to closed cards.
            if (eligibleAccounts.isEmpty()) {
                closeScreen()
                return@launch
            }
            categories = sortCategories()

            reset()

            accounts = eligibleAccounts

            loadedTransaction = existingTransaction ?: Transaction(
                id = draft?.transactionId ?: UUID.randomUUID(),
                accountId = defaultAccountId(
                    screen = screen,
                    accounts = accounts
                ),
                categoryId = screen.categoryId,
                type = screen.type,
                amount = BigDecimal.ZERO,
                toAmount = BigDecimal.ZERO
            )

            tags = tagList.await()
            transactionAssociatedTags =
                tagRepository.findByAssociatedId(AssociationId(loadedTransaction().id)).map(Tag::id)
                    .toImmutableList()
            display(loadedTransaction!!)
            previewing = false
            if (!editMode) restoreDraft(draft)
        }
    }

    /**
     * A new transaction keeps what was typed in the entry's SavedStateHandle, so rotation, a resize
     * and process death don't lose it. The existing handlers re-apply each part, so ids and amounts
     * are validated like input; a draft that doesn't fit the data now (a deleted account) is partly or
     * not applied. A transaction that was saved never comes back (see [clearDraft]).
     */
    private suspend fun readDraft(): EditTransactionDraft? =
        EditTransactionDraft.fromBundle(savedState.get<Bundle>(EditTransactionDraft.KEY))
            ?.takeUnless { draft -> draft.transactionId?.let { trnByIdAct(it) } != null }

    private suspend fun restoreDraft(draft: EditTransactionDraft?) {
        draftJob?.cancel()
        if (draft != null) applyDraft(draft)
        draftJob = viewModelScope.launch {
            snapshotFlow { currentDraft() }.collect { savedState[EditTransactionDraft.KEY] = it?.toBundle() }
        }
    }

    private suspend fun applyDraft(draft: EditTransactionDraft) {
        val amount = draft.amountOrNull() ?: return
        onSetTransactionType(draft.type)
        draft.accountId?.let { id -> accounts.find { it.id == id } }?.let(::onAccountChanged)
        draft.toAccountId?.let { id -> accounts.find { it.id == id } }?.let(::onToAccountChanged)
        draft.categoryId?.let { categoryRepository.findById(CategoryId(it)) }?.let(::onCategoryChanged)
        onTitleChanged(draft.title)
        initialTitle = draft.title // what the title field shows
        onDescriptionChanged(draft.description)
        draft.dateTime?.let {
            loadedTransaction = loadedTransaction().copy(dateTime = it)
            dateTime = it
        }
        draft.dueDate?.let {
            loadedTransaction = loadedTransaction().copy(dueDate = it)
            dueDate = it
        }
        onAmountChanged(amount.toDouble())
        draft.exchangeRate?.toDoubleOrNull()?.let(::updateExchangeRate)
    }

    private fun currentDraft(): EditTransactionDraft? {
        if (editMode || loadedTransaction == null) return null
        return EditTransactionDraft(
            transactionId = loadedTransaction?.id,
            type = transactionType,
            amount = amount.toBigDecimal().toPlainString(),
            title = title,
            description = description,
            accountId = account?.id,
            toAccountId = toAccount?.id,
            categoryId = category?.id?.value,
            dateTime = dateTime,
            dueDate = dueDate,
            exchangeRate = customExchangeRateState.exchangeRate?.toBigDecimal()?.toPlainString(),
        )
    }

    /** Called once the transaction is written: a saved transaction must not come back as a draft. */
    private fun clearDraft() {
        draftJob?.cancel()
        savedState.remove<Bundle>(EditTransactionDraft.KEY)
    }

    @Composable
    override fun uiState(): EditTransactionViewState {
        return EditTransactionViewState(
            transactionType = getTransactionType(),
            initialTitle = getInitialTitle(),
            titleSuggestions = getTitleSuggestions(),
            currency = getCurrency(),
            description = getDescription(),
            dateTime = getDateTime(),
            dueDate = getDueDate(),
            accounts = getAccounts(),
            categories = getCategories(),
            account = getAccount(),
            toAccount = getToAccount(),
            category = getCategory(),
            amount = getAmount(),
            hasChanges = getHasChanges(),
            displayLoanHelper = getDisplayLoanHelper(),
            backgroundProcessingStarted = getBackgroundProcessingStarted(),
            customExchangeRateState = getCustomExchangeRateState(),
            amountError = formIssues.errorFor(FormField.Amount) ?: formIssues.errorFor(FormField.Rate),
            accountError = formIssues.errorFor(FormField.Account) ?: formIssues.errorFor(FormField.ToAccount),
            tags = getTags(),
            transactionAssociatedTags = getTransactionAssociatedTags(),
            previewing = previewing
        )
    }

    @Composable
    private fun getTransactionType(): TransactionType {
        return transactionType
    }

    @Composable
    private fun getInitialTitle(): String? {
        return initialTitle
    }

    @Composable
    private fun getTitleSuggestions(): ImmutableSet<String> {
        return if (features.showTitleSuggestions.asEnabledState()) {
            titleSuggestions
        } else {
            persistentSetOf()
        }
    }

    @Composable
    private fun getCurrency(): String {
        return currency
    }

    @Composable
    private fun getDescription(): String? {
        return description
    }

    @Composable
    private fun getDateTime(): Instant? {
        return dateTime
    }

    @Composable
    private fun getDueDate(): Instant? {
        return dueDate
    }

    @Composable
    private fun getAccounts(): ImmutableList<Account> {
        return accounts
    }

    @Composable
    private fun getCategories(): ImmutableList<Category> {
        return categories
    }

    @Composable
    private fun getAccount(): Account? {
        return account
    }

    @Composable
    private fun getToAccount(): Account? {
        return toAccount
    }

    @Composable
    private fun getCategory(): Category? {
        return category
    }

    @Composable
    private fun getAmount(): Double {
        return amount
    }

    @Composable
    private fun getHasChanges(): Boolean {
        return hasChanges
    }

    @Composable
    private fun getDisplayLoanHelper(): EditTransactionDisplayLoan {
        return displayLoanHelper
    }

    @Composable
    private fun getBackgroundProcessingStarted(): Boolean {
        return backgroundProcessingStarted
    }

    @Composable
    private fun getCustomExchangeRateState(): CustomExchangeRateState {
        return customExchangeRateState
    }

    @Composable
    private fun getTags(): ImmutableList<Tag> {
        return tags
    }

    @Composable
    private fun getTransactionAssociatedTags(): ImmutableList<TagId> {
        return transactionAssociatedTags
    }

    @Suppress("CyclomaticComplexMethod")
    override fun onEvent(event: EditTransactionViewEvent) {
        // What [preview] shows can't be changed until the stored transaction is loaded.
        if (previewing) return
        // Anything the user changes may have fixed what was said.
        if (event.mayFixFormIssue()) formIssues = emptyList()
        when (event) {
            is EditTransactionViewEvent.CreateAccount -> createAccount(event.data)
            is EditTransactionViewEvent.CreateCategory -> createCategory(event.data)
            EditTransactionViewEvent.Delete -> delete()
            EditTransactionViewEvent.Duplicate -> duplicate()
            is EditTransactionViewEvent.EditCategory -> editCategory(event.updatedCategory)
            is EditTransactionViewEvent.OnAccountChanged -> onAccountChanged(event.newAccount)
            is EditTransactionViewEvent.OnAmountChanged -> onAmountChanged(event.newAmount)
            is EditTransactionViewEvent.OnCategoryChanged -> onCategoryChanged(event.newCategory)
            is EditTransactionViewEvent.OnDescriptionChanged ->
                onDescriptionChanged(event.newDescription)

            is EditTransactionViewEvent.OnDueDateChanged -> onDueDateChanged(event.newDueDate)
            EditTransactionViewEvent.OnPayPlannedPayment -> onPayPlannedPayment()
            is EditTransactionViewEvent.OnChangeDate -> handleChangeDate()
            is EditTransactionViewEvent.OnChangeTime -> handleChangeTime()
            is EditTransactionViewEvent.OnSetTransactionType ->
                onSetTransactionType(event.newTransactionType)

            is EditTransactionViewEvent.OnTitleChanged -> onTitleChanged(event.newTitle)
            is EditTransactionViewEvent.OnToAccountChanged -> onToAccountChanged(event.newAccount)
            EditTransactionViewEvent.SwapAccounts -> onSwapAccounts()
            is EditTransactionViewEvent.Save -> save(event.closeScreen)
            is EditTransactionViewEvent.SetHasChanges -> setHasChanges(event.hasChangesValue)
            is EditTransactionViewEvent.UpdateExchangeRate -> updateExchangeRate(event.exRate)
            is EditTransactionViewEvent.TagEvent -> handleTagEvent(event)
        }
    }

    private fun handleTagEvent(event: EditTransactionViewEvent.TagEvent) {
        when (event) {
            is EditTransactionViewEvent.TagEvent.SaveTag -> onTagSaved(event.name)
            is EditTransactionViewEvent.TagEvent.OnTagSelect -> associateTagToTransaction(event.selectedTag)
            is EditTransactionViewEvent.TagEvent.OnTagDeSelect -> removeTagAssociation(event.selectedTag)
            is EditTransactionViewEvent.TagEvent.OnTagSearch -> searchTag(event.query)
            is EditTransactionViewEvent.TagEvent.OnTagDelete -> deleteTag(event.selectedTag)
            is EditTransactionViewEvent.TagEvent.OnTagEdit -> updateTagInformation(event.newTag)
        }
    }

    private fun eligible(all: List<Account>): ImmutableList<Account> =
        all.selectable(closedCardIds, usedAccountIds)

    private suspend fun defaultAccountId(
        screen: EditTransactionScreen,
        accounts: List<Account>,
    ): UUID {
        val requested = screen.accountId
        if (requested != null && accounts.any { it.id == requested }) {
            return requested
        }

        val lastSelectedId = sharedPrefs.getString(
            SharedPrefs.LAST_SELECTED_ACCOUNT_ID,
            null
        )?.let { UUID.fromString(it) }
        if (lastSelectedId != null && ioThread {
                accounts.find {
                    it.id == lastSelectedId
                }
            } != null
        ) {
            // use last selected account
            return lastSelectedId
        }

        return accounts.first().id
    }

    /**
     * Shows [transaction]. The editor takes input while this looks things up: input updates [loadedTransaction], so
     * the latest is what gets shown. Showing the one this started with reset an amount typed meanwhile to 0, also in
     * the draft that survives the process (seen as `EditorRecreationTest` failing on a slow CI runner).
     */
    private suspend fun display(transaction: Transaction) {
        val (shown, found) = lookUpLatest(transaction, latest = { loadedTransaction }, lookUp = ::lookUp)
        show(shown, found) // without suspending, so no input lands in between
    }

    private class DisplayLookups(
        val account: Account,
        val toAccount: Account?,
        val category: Category?,
        val loan: EditTransactionDisplayLoan,
    )

    private suspend fun lookUp(transaction: Transaction): DisplayLookups = DisplayLookups(
        account = accountByIdAct(transaction.accountId)!!,
        toAccount = transaction.toAccountId?.let { accountByIdAct(it) },
        category = transaction.categoryId?.let { categoryRepository.findById(CategoryId(it)) },
        loan = getDisplayLoanHelper(trans = transaction),
    )

    private fun show(transaction: Transaction, found: DisplayLookups) {
        this.title = transaction.title

        transactionType = transaction.type
        initialTitle = transaction.title
        dateTime = transaction.dateTime
        description = transaction.description
        dueDate = transaction.dueDate
        paidHistory = transaction.paidFor
        account = found.account
        toAccount = found.toAccount
        category = found.category
        amount = transaction.amount.toDouble()
        currency = found.account.currency ?: baseUserCurrency

        customExchangeRateState = if (transaction.toAccountId == null) {
            CustomExchangeRateState()
        } else {
            // Not `/`: it keeps toAmount's scale, so 1956.0 / 1000.0 was 2.0 and the rate drifted on edit.
            val exchangeRate = transaction.toAmount.divide(transaction.amount, ExchangeMathContext)
            val toAccountCurrency =
                accounts.find { acc -> acc.id == transaction.toAccountId }?.currency
            CustomExchangeRateState(
                showCard = toAccountCurrency != account?.currency,
                exchangeRate = exchangeRate.toDouble(),
                convertedAmount = transaction.toAmount.toDouble(),
                toCurrencyCode = toAccountCurrency,
                fromCurrencyCode = currency
            )
        }

        displayLoanHelper = found.loan
    }

    private suspend fun getDisplayLoanHelper(trans: Transaction): EditTransactionDisplayLoan {
        if (trans.loanId == null) {
            return EditTransactionDisplayLoan()
        }

        val loan =
            ioThread { loanDao.findById(trans.loanId!!) } ?: return EditTransactionDisplayLoan()
        val isLoanRecord = trans.loanRecordId != null

        val loanWarningDescription = if (isLoanRecord) {
            context.getString(
                R.string.note_transaction_associated_with_loan_record_of_loan,
                loan.name
            )
        } else {
            context.getString(
                R.string.note_you_are_trying_to_change_the_account_associated_with_the_loan,
                loan.name
            )
        }

        val loanCaption =
            if (isLoanRecord) {
                context.getString(
                    R.string.this_transaction_is_associated_with_loan_record,
                    loan.name
                )
            } else {
                context.getString(
                    R.string.this_transaction_is_associated_with_loan,
                    loan.name
                )
            }

        return EditTransactionDisplayLoan(
            isLoan = true,
            isLoanRecord = isLoanRecord,
            loanCaption = loanCaption,
            loanWarningDescription = loanWarningDescription
        )
    }

    private fun onAmountChanged(newAmount: Double) {
        viewModelScope.launch {
            loadedTransaction = loadedTransaction().copy(
                amount = newAmount.toBigDecimal()
            )
            amount = newAmount
            updateCustomExchangeRateState(amt = newAmount)

            saveIfEditMode()
        }
    }

    private fun onTitleChanged(newTitle: String?) {
        loadedTransaction = loadedTransaction().copy(
            title = newTitle
        )
        this.title = newTitle

        saveIfEditMode()

        updateTitleSuggestions(newTitle)
    }

    private fun onDescriptionChanged(newDescription: String?) {
        loadedTransaction = loadedTransaction().copy(
            description = newDescription
        )
        description = newDescription

        saveIfEditMode()
    }

    private fun onAccountChanged(newAccount: Account) {
        viewModelScope.launch {
            loadedTransaction = loadedTransaction().copy(
                accountId = newAccount.id
            )
            account = newAccount

            updateCustomExchangeRateState(fromAccount = newAccount)

            viewModelScope.launch {
                updateCurrency(account = newAccount)
            }

            accountsChanged = true

            // update last selected account
            sharedPrefs.putString(SharedPrefs.LAST_SELECTED_ACCOUNT_ID, newAccount.id.toString())

            saveIfEditMode()

            updateTitleSuggestions()
        }
    }

    private suspend fun updateCurrency(account: Account) {
        currency = account.currency ?: baseCurrency()
    }

    private fun onSwapAccounts() {
        val from = account ?: return
        val to = toAccount ?: return
        viewModelScope.launch {
            loadedTransaction = loadedTransaction().copy(accountId = to.id, toAccountId = from.id)
            account = to
            toAccount = from
            accountsChanged = true
            updateCurrency(account = to)
            // Saves in edit mode once both sides are set.
            updateCustomExchangeRateState(toAccountValue = from, fromAccount = to, resetRate = true)
            saveIfEditMode()
        }
    }

    private fun onToAccountChanged(newAccount: Account) {
        viewModelScope.launch {
            loadedTransaction = loadedTransaction().copy(
                toAccountId = newAccount.id
            )
            toAccount = newAccount
            updateCustomExchangeRateState(toAccountValue = newAccount)

            saveIfEditMode()
        }
    }

    private fun onDueDateChanged(newDueDate: LocalDateTime?) {
        val newDueDateUtc = with(timeConverter) { newDueDate?.toUTC() }
        loadedTransaction = loadedTransaction().copy(
            dueDate = newDueDateUtc
        )
        dueDate = newDueDateUtc

        saveIfEditMode()
    }

    private fun handleChangeDate() {
        dateTimePicker.pickDate(
            initialDate = loadedTransaction?.dateTime,
        ) { localDate ->
            val localTime = loadedTransaction().dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()
            loadedTransaction = loadedTransaction().copy(
                date = localDate,
            )
            updateDateTime(localDate.atTime(localTime))
        }
    }

    private fun handleChangeTime() {
        dateTimePicker.pickTime(
            initialTime = loadedTransaction?.dateTime?.let {
                with(timeConverter) {
                    it.toLocalDateTime()
                }
            }?.toLocalTime()
        ) { localTime ->
            val localDate = loadedTransaction().dateTime?.let {
                with(timeConverter) { it.toLocalDate() }
            } ?: timeProvider.localDateNow()
            loadedTransaction = loadedTransaction().copy(
                time = localTime,
            )
            updateDateTime(localDate.atTime(localTime))
        }
    }

    private fun updateDateTime(newDateTime: LocalDateTime) {
        val newDateTimeUtc = with(timeConverter) { newDateTime.toUTC() }
        loadedTransaction = loadedTransaction().copy(
            dateTime = newDateTimeUtc,
        )
        dateTime = newDateTimeUtc

        saveIfEditMode()
    }

    private fun onSetTransactionType(newTransactionType: TransactionType) {
        loadedTransaction = loadedTransaction().copy(
            type = newTransactionType
        )
        transactionType = newTransactionType
        saveIfEditMode()
    }

    private fun onPayPlannedPayment() {
        viewModelScope.launch {
            plannedPaymentsLogic.payOrGetLegacy(
                transaction = loadedTransaction(),
                syncTransaction = false
            ) { paidTransaction ->
                loadedTransaction = paidTransaction
                paidHistory = paidTransaction.paidFor
                dueDate = paidTransaction.dueDate
                dateTime = paidTransaction.dateTime

                saveIfEditMode(
                    closeScreen = true
                )
            }
        }
    }

    /**
     * Deletes right away and offers Undo (a slip is fixed with one tap) instead of asking first.
     * The Undo restores the exact row, then tells lists and balances to reload.
     */
    private fun delete() {
        viewModelScope.launch {
            ioThread {
                val deleted = loadedTransaction?.let {
                    transactionRepo.deleteByIdRestorable(TransactionId(it.id))
                }
                closeScreen()
                if (deleted != null) {
                    undoController.show(text = R.string.transaction_deleted) {
                        deleted.restore()
                        dataObserver.post(DataWriteEvent.TransactionsChanged)
                        true
                    }
                }
            }
        }
    }

    private fun duplicate() {
        if (closing) return
        closing = true
        val since = LogoutLogic.wipeCount.get()
        viewModelScope.launch {
            // The copy and its tags are saved together, or neither is.
            val saved = savedOrReported(since) {
                val id = UUID.randomUUID()
                val copy = loadedTransaction()
                    .duplicated(id, timeProvider.utcNow())
                    .toDomain(transactionMapper) ?: return@savedOrReported false
                val tags = tagRepository.findByIds(transactionAssociatedTags)
                transactionRunner.run {
                    transactionRepo.save(copy)
                    tags.forEach { tagRepository.associateTagToEntity(AssociationId(id), it.id) }
                }
                true
            }
            if (saved) closeScreen() else closing = false
        }
    }

    /**
     * Runs a save on the IO thread. Returns true only if it committed; otherwise says so (the form
     * stays as it is, so the user can retry). Cancellation is not a failure and is rethrown.
     */
    private suspend fun savedOrReported(since: Int, save: suspend () -> Boolean): Boolean {
        var reported = false
        val saved = try {
            // Refused (not saved) if "Delete all data" ran, or is running, since the user asked to save.
            ioThread { logoutLogic.unlessWiping(since, save) ?: false }
        } catch (e: CancellationException) {
            throw e
        } catch (e: MissingLoanRateException) {
            // A loan record can't be converted: the whole save was rolled back, and the user is told which rate.
            toaster.error(R.string.loan_rate_missing, e.from, e.to)
            reported = true
            false
        } catch (e: Exception) {
            Timber.e(e, "Saving the transaction failed; nothing was changed")
            false
        }
        if (!saved && !reported) toaster.error(R.string.save_failed)
        return saved
    }

    private fun createCategory(data: CreateCategoryData) {
        viewModelScope.launch {
            categoryCreator.createCategory(data) {
                categories = sortCategories()

                // Select the newly created category
                onCategoryChanged(it)
            }
        }
    }

    private fun onCategoryChanged(newCategory: Category?) {
        loadedTransaction = loadedTransaction().copy(
            categoryId = newCategory?.id?.value
        )
        category = newCategory

        saveIfEditMode()

        updateTitleSuggestions()
    }

    private fun updateTitleSuggestions(title: String? = loadedTransaction().title) {
        viewModelScope.launch {
            titleSuggestions = ioThread {
                smartTitleSuggestionsLogic.suggest(
                    title = title,
                    categoryId = category?.id?.value,
                    accountId = account?.id
                )
            }.toPersistentSet()
        }
    }

    private fun editCategory(updatedCategory: Category) {
        viewModelScope.launch {
            categoryCreator.editCategory(updatedCategory) {
                categories = sortCategories()
            }
        }
    }

    private fun createAccount(data: CreateAccountData) {
        viewModelScope.launch {
            accountCreator.createAccount(data) {
                accounts = eligible(accountsAct(Unit))
            }
        }
    }

    private fun save(closeScreen: Boolean = true) {
        if (closing || !validTransaction()) {
            return
        }
        if (closeScreen) closing = true
        val since = LogoutLogic.wipeCount.get()

        viewModelScope.launch {
            val saved = saveLock.withLock { saveInternal(since) }
            // Before closing, so a process that dies in between can't restore a draft of what was saved.
            if (saved) clearDraft()
            when {
                saved && closeScreen -> closeScreen()
                !saved && closeScreen -> closing = false
            }
        }
    }

    /** The transaction and its loan's changes are written in one database transaction. */
    private suspend fun saveInternal(since: Int): Boolean = traceAsync("FernSaveTransaction") { saveTraced(since) }

    private suspend fun saveTraced(since: Int): Boolean = savedOrReported(since) {
        val amount = amount.toBigDecimal()

        loadedTransaction = loadedTransaction().copy(
            accountId = account?.id ?: error("no accountId"),
            toAccountId = toAccount?.id,
            toAmount = customExchangeRateState.convertedAmount?.toBigDecimal()
                ?: amount,
            title = title?.trim(),
            description = description?.trim(),
            amount = amount,
            type = transactionType,
            dueDate = dueDate,
            paidFor = paidHistory,
            dateTime = when {
                loadedTransaction().dateTime == null &&
                    dueDate == null -> {
                    timeProvider.utcNow()
                }

                else -> loadedTransaction().dateTime
            },
            categoryId = category?.id?.value,
            isSynced = false
        )

        // Not storable (e.g. its account was deleted meanwhile): write nothing, say so.
        val transaction = loadedTransaction().toDomain(transactionMapper) ?: return@savedOrReported false
        transactionRunner.run {
            if (loadedTransaction?.loanId != null) {
                loanTransactionsLogic.updateAssociatedLoanData(
                    loadedTransaction!!.copy(),
                    onBackgroundProcessingStart = {
                        backgroundProcessingStarted = true
                    },
                    onBackgroundProcessingEnd = {
                        backgroundProcessingStarted = false
                    },
                    accountsChanged = accountsChanged
                )
            }
            transactionRepo.save(transaction)
        }
        // Reset Counter, only once the loan's records were saved with the new account
        accountsChanged = false
        true
    }

    @JvmName("setHasChangesMethod")
    private fun setHasChanges(hasChangesValue: Boolean) {
        hasChanges = hasChangesValue
    }

    private suspend fun baseCurrency(): String = ioThread { settingsDao.findFirst().currency }

    private fun closeScreen() {
        if (nav.backStackEmpty()) {
            nav.resetBackStack()
            nav.navigateTo(MainScreen)
        } else {
            nav.back()
        }
    }

    // The reason is said under the amount (see the screen), not in a toast that is gone by the time it is read.
    private fun validTransaction(): Boolean {
        formIssues = FormValidators.transaction(
            amount = amount,
            isTransfer = transactionType == TransactionType.TRANSFER,
            fromAccountId = account?.id,
            toAccountId = toAccount?.id,
            rateMissing = customExchangeRateState.showCard && customExchangeRateState.convertedAmount == null,
        )
        return formIssues.isEmpty()
    }

    private fun EditTransactionViewEvent.mayFixFormIssue(): Boolean = when (this) {
        is EditTransactionViewEvent.OnAmountChanged,
        is EditTransactionViewEvent.OnAccountChanged,
        is EditTransactionViewEvent.OnToAccountChanged,
        is EditTransactionViewEvent.OnSetTransactionType,
        is EditTransactionViewEvent.UpdateExchangeRate,
        EditTransactionViewEvent.SwapAccounts -> true
        else -> false
    }

    // Saves run one at a time (edit mode saves on every change); one that closes the screen, or a
    // duplicate, also blocks further taps until it has finished, so the screen can't close twice.
    private val saveLock = Mutex()
    private var closing = false

    private fun reset() {
        closing = false
        loadedTransaction = null
        hasChanges = false
        if (previewing) return // what is shown stays until [display] replaces it

        initialTitle = null
        description = null
        dueDate = null
        category = null
    }

    private fun loadedTransaction() = loadedTransaction ?: error("Loaded transaction is null")

    private fun updateExchangeRate(exRate: Double?) {
        viewModelScope.launch {
            updateCustomExchangeRateState(exchangeRate = exRate, resetRate = exRate == null)
        }
    }

    private suspend fun updateCustomExchangeRateState(
        toAccountValue: Account? = null,
        fromAccount: Account? = null,
        amt: Double? = null,
        exchangeRate: Double? = null,
        resetRate: Boolean = false
    ) {
        computationThread {
            val toAcc = toAccountValue ?: toAccount
            val fromAcc = fromAccount ?: account

            val toAccCurrencyCode = toAcc?.currency ?: baseUserCurrency
            val fromAccCurrencyCode = fromAcc?.currency ?: baseUserCurrency

            if (toAcc == null || fromAcc == null || (toAccCurrencyCode == fromAccCurrencyCode)) {
                customExchangeRateState = CustomExchangeRateState()
                return@computationThread
            }

            val exRate = exchangeRate
                ?: if (isCustomExchangeRateCurrencyCodeMatchingWithSourceAndDestinationAccountCurrencyCode(
                        toAccCurrencyCode = toAccCurrencyCode,
                        fromAccCurrencyCode = fromAccCurrencyCode
                    ) && !resetRate
                ) {
                    customExchangeRateState.exchangeRate
                } else {
                    exchangeRatesLogic.convertAmount(
                        baseCurrency = baseUserCurrency,
                        amount = 1.0,
                        fromCurrency = fromAccCurrencyCode,
                        toCurrency = toAccCurrencyCode
                    )
                }

            val amount = amt ?: amount

            val customTransferExchangeRateState = CustomExchangeRateState(
                showCard = true,
                toCurrencyCode = toAccCurrencyCode,
                fromCurrencyCode = fromAccCurrencyCode,
                exchangeRate = exRate,
                // No rate (none saved, never 1:1): nothing converted until the user enters one.
                convertedAmount = exRate?.let { it * amount }
            )

            customExchangeRateState = customTransferExchangeRateState
            uiThread {
                saveIfEditMode()
            }
        }
    }

    private fun isCustomExchangeRateCurrencyCodeMatchingWithSourceAndDestinationAccountCurrencyCode(
        toAccCurrencyCode: String,
        fromAccCurrencyCode: String
    ): Boolean {
        return customExchangeRateState.showCard &&
            toAccCurrencyCode == customExchangeRateState.toCurrencyCode &&
            fromAccCurrencyCode == customExchangeRateState.fromCurrencyCode
    }

    private fun saveIfEditMode(closeScreen: Boolean = false) {
        if (editMode) {
            hasChanges = true

            save(closeScreen)
        }
    }

    private suspend fun getAllTags(): ImmutableList<Tag> =
        tagRepository.findAll().toImmutableList()

    /** A tag write requested before "Delete all data" ran is dropped: it would restore erased data. */
    private fun launchTagWrite(write: suspend () -> Unit) {
        val since = LogoutLogic.wipeCount.get()
        viewModelScope.launch(Dispatchers.IO) { logoutLogic.unlessWiping(since, write) }
    }

    private fun onTagSaved(name: String) {
        val since = LogoutLogic.wipeCount.get()
        viewModelScope.launch(Dispatchers.IO) {
            NotBlankTrimmedString.from(name.toLowerCaseLocal())
                .onRight {
                    logoutLogic.unlessWiping(since) {
                        tagRepository.save(with(tagMapper) { createNewTag(name = it) })
                    }
                    this@EditTransactionViewModel.tags = getAllTags()
                }

            saveIfEditMode()
        }
    }

    private fun associateTagToTransaction(selectedTag: Tag) {
        launchTagWrite {
            val associatedId = AssociationId(loadedTransaction().id)
            tagRepository.associateTagToEntity(associatedId, selectedTag.id)
            transactionAssociatedTags =
                tagRepository.findByAssociatedId(associatedId).map(Tag::id).toImmutableList()
        }
    }

    private fun associateTagToTransaction(selectedTag: Tag, id: UUID) {
        launchTagWrite {
            val associatedId = AssociationId(id)
            tagRepository.associateTagToEntity(associatedId, selectedTag.id)
            transactionAssociatedTags =
                tagRepository.findByAssociatedId(associatedId).map(Tag::id).toImmutableList()
        }
    }

    private fun removeTagAssociation(selectedTag: Tag) {
        viewModelScope.launch(Dispatchers.IO) {
            val associatedId = AssociationId(loadedTransaction().id)
            tagRepository.removeTagAssociation(associatedId, selectedTag.id)
            transactionAssociatedTags =
                tagRepository.findByAssociatedId(associatedId).map(Tag::id).toImmutableList()
        }
    }

    private fun searchTag(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            tagSearchJob?.cancelAndJoin()
            delay(tagSearchDebounceTimeInMills) // Debounce effect
            tagSearchJob = launch(Dispatchers.IO) {
                NotBlankTrimmedString.from(query.toLowerCaseLocal())
                    .onRight {
                        tags =
                            tagRepository.findByText(text = it.value).toImmutableList()
                    }
                    .onLeft {
                        tags = tagRepository.findAll().toImmutableList()
                    }
            }
        }
    }

    private fun deleteTag(selectedTag: Tag) {
        viewModelScope.launch(Dispatchers.IO) {
            tagRepository.deleteById(selectedTag.id)
            tags = tagRepository.findAll().toImmutableList()
        }
    }

    private fun updateTagInformation(newTag: Tag) {
        launchTagWrite {
            tagRepository.save(newTag)
            tags = tagRepository.findAll().toImmutableList()
        }
    }

    private suspend fun sortCategories(): ImmutableList<Category> {
        val categories = categoryRepository.findAll()
        return if (shouldSortCategoriesAscending()) {
            categories.sortedBy { it.name.value }.toImmutableList()
        } else {
            categories.toImmutableList()
        }
    }

    private suspend fun shouldSortCategoriesAscending(): Boolean {
        return features.sortCategoriesAscending.isEnabled(context)
    }
}

/**
 * [lookUp] of [initial]; if [latest] changed while it suspended, of the latest instead, until they agree. A [latest]
 * of null (cleared meanwhile) keeps what was looked up last.
 */
internal suspend fun <T : Any, R> lookUpLatest(initial: T, latest: () -> T?, lookUp: suspend (T) -> R): Pair<T, R> {
    var shown = initial
    var found = lookUp(shown)
    var now = latest()
    while (now != null && now != shown) {
        shown = now
        found = lookUp(shown)
        now = latest()
    }
    return shown to found
}
