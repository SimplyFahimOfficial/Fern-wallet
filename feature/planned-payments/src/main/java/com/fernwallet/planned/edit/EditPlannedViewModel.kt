package com.fernwallet.planned.edit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.Toaster
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.PlannedPaymentRuleDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.planned.TopUpPlannedPaymentsUseCase
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.domain.deprecated.logic.AccountCreator
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.navigation.EditPlannedScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.ui.R
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.account.selectable
import com.fernwallet.wallet.domain.deprecated.logic.CategoryCreator
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateCategoryData
import com.fernwallet.wallet.ui.theme.modal.RecurringRuleModalData
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import com.fernwallet.wallet.ui.theme.modal.edit.CategoryModalData
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import com.fernwallet.domain.forms.FormField
import com.fernwallet.domain.forms.FormIssue
import com.fernwallet.domain.forms.FormValidators
import com.fernwallet.domain.forms.errorFor
import kotlinx.coroutines.Job
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject

@Stable
@HiltViewModel
class EditPlannedViewModel @Inject constructor(
    private val accountDao: AccountDao,
    private val categoryRepository: CategoryRepository,
    private val settingsDao: SettingsDao,
    private val nav: Navigation,
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val topUpPlannedPayments: TopUpPlannedPaymentsUseCase,
    private val categoryCreator: CategoryCreator,
    private val accountCreator: AccountCreator,
    private val accountsAct: AccountsAct,
    private val creditCardRepository: CreditCardRepository,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val transactionRepository: TransactionRepository,
    private val timeConverter: TimeConverter,
    private val transactionRunner: DbTransactionRunner,
    private val logoutLogic: LogoutLogic,
    private val toaster: Toaster,
    private val savedState: SavedStateHandle,
) : ComposeViewModel<EditPlannedScreenState, EditPlannedScreenEvent>() {

    private var transactionType by mutableStateOf(TransactionType.INCOME)
    private var startDate by mutableStateOf<LocalDateTime?>(null)
    private var intervalN by mutableStateOf<Int?>(null)
    private var intervalType by mutableStateOf<IntervalType?>(null)
    private var oneTime by mutableStateOf(false)
    private var initialTitle by mutableStateOf<String?>(null)
    private var description by mutableStateOf<String?>(null)
    private var account by mutableStateOf<Account?>(null)
    private var category by mutableStateOf<Category?>(null)
    private var amount by mutableDoubleStateOf(0.0)
    private var currency by mutableStateOf("")
    private var categories by mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private var accounts by mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private var categoryModalVisible by mutableStateOf(false)
    private var descriptionModalVisible by mutableStateOf(false)
    private var deleteTransactionModalVisible by mutableStateOf(false)
    private var transactionTypeModalVisible by mutableStateOf(false)
    private var amountModalVisible by mutableStateOf(false)

    /** What stopped the last Save, shown under the amount and the schedule until the user changes something. */
    private var formIssues by mutableStateOf<List<FormIssue>>(emptyList())
    private var recurringRuleModalData by mutableStateOf<RecurringRuleModalData?>(null)
    private var categoryModalData by mutableStateOf<CategoryModalData?>(null)
    private var accountModalData by mutableStateOf<AccountModalData?>(null)

    private var loadedRule: PlannedPaymentRule? = null
    private var editMode = false
    private var title by mutableStateOf<String?>(null)
    private var draftJob: Job? = null
    private var closedCardIds: Set<UUID> = emptySet()
    private var usedAccountIds: Set<UUID> = emptySet()

    @Composable
    override fun uiState(): EditPlannedScreenState {
        return EditPlannedScreenState(
            currency = getCurrency(),
            categories = getCategories(),
            accounts = getAccounts(),
            transactionType = getTransactionType(),
            startDate = getStartDate(),
            intervalN = getIntervalN(),
            oneTime = getOneTime(),
            account = getAccount(),
            category = getCategory(),
            amount = getAmount(),
            initialTitle = getInitialTitle(),
            description = getDescription(),
            intervalType = getIntervalType(),
            categoryModalVisible = getCategoryModalVisibility(),
            categoryModalData = getCategoryModalData(),
            accountModalData = getAccountModalData(),
            deleteTransactionModalVisible = getDeleteTransactionModalVisibility(),
            descriptionModalVisible = getDescriptionModalVisibility(),
            amountModalVisible = getAmountModalVisibility(),
            transactionTypeModalVisible = getTransactionTypeModalVisibility(),
            recurringRuleModalData = getRecurringRuleModalData(),
            amountError = formIssues.errorFor(FormField.Amount),
            scheduleError = formIssues.errorFor(FormField.Schedule),
        )
    }

    @Composable
    private fun getCurrency(): String {
        return currency
    }

    @Composable
    private fun getCategories(): ImmutableList<Category> {
        return categories
    }

    @Composable
    private fun getAccounts(): ImmutableList<Account> {
        return accounts
    }

    @Composable
    private fun getTransactionType(): TransactionType {
        return transactionType
    }

    @Composable
    private fun getStartDate(): LocalDateTime? {
        return startDate
    }

    @Composable
    private fun getIntervalN(): Int? {
        return intervalN
    }

    @Composable
    private fun getIntervalType(): IntervalType? {
        return intervalType
    }

    @Composable
    private fun getOneTime(): Boolean {
        return oneTime
    }

    @Composable
    private fun getInitialTitle(): String? {
        return initialTitle
    }

    @Composable
    private fun getDescription(): String? {
        return description
    }

    @Composable
    private fun getAccount(): Account? {
        return account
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
    private fun getCategoryModalVisibility(): Boolean {
        return categoryModalVisible
    }

    @Composable
    private fun getDescriptionModalVisibility(): Boolean {
        return descriptionModalVisible
    }

    @Composable
    private fun getDeleteTransactionModalVisibility(): Boolean {
        return deleteTransactionModalVisible
    }

    @Composable
    private fun getTransactionTypeModalVisibility(): Boolean {
        return transactionTypeModalVisible
    }

    @Composable
    private fun getAmountModalVisibility(): Boolean {
        return amountModalVisible
    }

    @Composable
    private fun getCategoryModalData(): CategoryModalData? {
        return categoryModalData
    }

    @Composable
    private fun getAccountModalData(): AccountModalData? {
        return accountModalData
    }

    @Composable
    private fun getRecurringRuleModalData(): RecurringRuleModalData? {
        return recurringRuleModalData
    }

    override fun onEvent(event: EditPlannedScreenEvent) {
        // Changing the amount or the schedule may have fixed what was said about it.
        when (event) {
            is EditPlannedScreenEvent.OnAmountChanged ->
                formIssues = formIssues.filterNot { it.field == FormField.Amount }

            is EditPlannedScreenEvent.OnRuleChanged ->
                formIssues = formIssues.filterNot { it.field == FormField.Schedule }

            else -> Unit
        }
        when (event) {
            is EditPlannedScreenEvent.OnSave -> save()
            is EditPlannedScreenEvent.OnDelete -> delete()
            is EditPlannedScreenEvent.OnSetTransactionType ->
                updateTransactionType(event.newTransactionType)

            is EditPlannedScreenEvent.OnDescriptionChanged ->
                updateDescription(event.newDescription)

            is EditPlannedScreenEvent.OnCreateAccount -> createAccount(event.data)
            is EditPlannedScreenEvent.OnCreateCategory -> createCategory(event.data)
            is EditPlannedScreenEvent.OnAccountChanged -> updateAccount(event.newAccount)
            is EditPlannedScreenEvent.OnAmountChanged -> updateAmount(event.newAmount)
            is EditPlannedScreenEvent.OnTitleChanged -> updateTitle(event.newTitle)
            is EditPlannedScreenEvent.OnRuleChanged ->
                updateRule(event.startDate, event.oneTime, event.intervalN, event.intervalType)

            is EditPlannedScreenEvent.OnCategoryChanged -> updateCategory(event.newCategory)
            is EditPlannedScreenEvent.OnEditCategory -> editCategory(event.updatedCategory)
            is EditPlannedScreenEvent.OnCategoryModalVisible ->
                categoryModalVisible = event.visible

            is EditPlannedScreenEvent.OnCategoryModalDataChanged ->
                categoryModalData = event.categoryModalData

            is EditPlannedScreenEvent.OnAccountModalDataChanged ->
                accountModalData = event.accountModalData

            is EditPlannedScreenEvent.OnDescriptionModalVisible ->
                descriptionModalVisible = event.visible

            is EditPlannedScreenEvent.OnTransactionTypeModalVisible ->
                transactionTypeModalVisible = event.visible

            is EditPlannedScreenEvent.OnAmountModalVisible ->
                amountModalVisible = event.visible

            is EditPlannedScreenEvent.OnDeleteTransactionModalVisible ->
                deleteTransactionModalVisible = event.visible

            is EditPlannedScreenEvent.OnRecurringRuleModalDataChanged ->
                recurringRuleModalData = event.recurringRuleModalData
        }
    }

    fun start(screen: EditPlannedScreen) {
        // Starting again (rotation) resets the state below; the draft in the handle must not be overwritten by it.
        draftJob?.cancel()
        closing = false // the ViewModel outlives a closed screen
        viewModelScope.launch {
            transactionType = screen.type
            editMode = screen.plannedPaymentRuleId != null

            val existingRule = screen.plannedPaymentRuleId?.let {
                ioThread { plannedPaymentRuleDao.findById(it)?.toLegacyDomain() }
            }
            // Gone since the screen was opened (paid from its reminder, or its account deleted): nothing to edit.
            if (editMode && existingRule == null) {
                nav.back()
                return@launch
            }
            // Closed credit cards aren't offered for new planned payments (an edited rule keeps its card).
            closedCardIds = creditCardRepository.findClosedCardIds()
            usedAccountIds = setOfNotNull(existingRule?.accountId)
            val accounts = accountsAct(Unit).selectable(closedCardIds, usedAccountIds)
            if (accounts.isEmpty()) {
                nav.back()
                return@launch
            }
            this@EditPlannedViewModel.accounts = accounts
            categories = categoryRepository.findAll().toImmutableList()

            reset()

            // A draft of a rule that was written meanwhile is not applied: it would be saved twice.
            val draft = if (editMode) null else readDraft()
            loadedRule = existingRule ?: PlannedPaymentRule(
                id = draft?.ruleId ?: UUID.randomUUID(),
                startDate = null,
                intervalN = null,
                intervalType = null,
                oneTime = false,
                type = screen.type,
                amount = screen.amount?.toDoubleOrNull() ?: 0.0,
                accountId = screen.accountId?.takeIf { id -> accounts.any { it.id == id } } ?: accounts.first().id,
                categoryId = screen.categoryId,
                title = screen.title,
                description = screen.description
            )

            display(loadedRule!!)
            if (!editMode) restoreDraft(draft)
        }
    }

    /**
     * A new planned payment keeps what was typed in the entry's SavedStateHandle, so rotation, a
     * resize and process death don't lose it. The existing update functions re-apply each part; ids
     * that no longer exist are not applied. A saved rule never comes back (see [clearDraft]).
     */
    private suspend fun readDraft(): EditPlannedDraft? =
        EditPlannedDraft.fromBundle(savedState.get<Bundle>(EditPlannedDraft.KEY))
            ?.takeUnless { draft -> draft.ruleId?.let { ioThread { plannedPaymentRuleDao.findById(it) } } != null }

    private fun restoreDraft(draft: EditPlannedDraft?) {
        draftJob?.cancel()
        draft?.let(::applyDraft)
        draftJob = viewModelScope.launch {
            snapshotFlow { currentDraft() }.collect { savedState[EditPlannedDraft.KEY] = it?.toBundle() }
        }
    }

    private fun applyDraft(draft: EditPlannedDraft) {
        val amount = draft.amountOrNull() ?: return
        updateTransactionType(draft.type)
        draft.accountId?.let { id -> accounts.find { it.id == id } }?.let(::updateAccount)
        draft.categoryId?.let { id -> categories.find { it.id.value == id } }?.let(::updateCategory)
        updateTitle(draft.title)
        initialTitle = draft.title // what the title field shows
        updateDescription(draft.description)
        updateAmount(amount.toDouble())
        draft.startDate?.let { updateRule(it, draft.oneTime, draft.intervalN, draft.intervalType) }
    }

    private fun currentDraft(): EditPlannedDraft? {
        if (editMode || loadedRule == null) return null
        return EditPlannedDraft(
            ruleId = loadedRule?.id,
            type = transactionType,
            amount = amount.toBigDecimal().toPlainString(),
            title = title,
            description = description,
            accountId = account?.id,
            categoryId = category?.id?.value,
            startDate = startDate,
            intervalN = intervalN,
            intervalType = intervalType,
            oneTime = oneTime,
        )
    }

    /** Called once the rule is written: a saved rule must not come back as a draft. */
    private fun clearDraft() {
        draftJob?.cancel()
        savedState.remove<Bundle>(EditPlannedDraft.KEY)
    }

    private suspend fun display(rule: PlannedPaymentRule) {
        this.title = rule.title

        transactionType = rule.type
        startDate = with(timeConverter) { rule.startDate?.toLocalDateTime() }
        intervalN = rule.intervalN
        oneTime = rule.oneTime
        intervalType = rule.intervalType
        initialTitle = rule.title
        description = rule.description
        val selectedAccount = ioThread { accountDao.findById(rule.accountId)!!.toLegacyDomain() }
        account = selectedAccount
        category = rule.categoryId?.let {
            ioThread { categoryRepository.findById(CategoryId(it)) }
        }
        amount = rule.amount

        updateCurrency(account = selectedAccount)
    }

    private suspend fun updateCurrency(account: Account) {
        currency = account.currency ?: baseCurrency()
    }

    private suspend fun baseCurrency(): String = ioThread { settingsDao.findFirst().currency }

    private fun updateRule(
        startDate: LocalDateTime,
        oneTime: Boolean,
        intervalN: Int?,
        intervalType: IntervalType?
    ) {
        loadedRule = loadedRule().copy(
            startDate = with(timeConverter) { startDate.toUTC() },
            intervalN = intervalN,
            intervalType = intervalType,
            oneTime = oneTime
        )
        this@EditPlannedViewModel.startDate = startDate
        this@EditPlannedViewModel.intervalN = intervalN
        this@EditPlannedViewModel.intervalType = intervalType
        this@EditPlannedViewModel.oneTime = oneTime

        saveIfEditMode()
    }

    private fun updateAmount(newAmount: Double) {
        loadedRule = loadedRule().copy(
            amount = newAmount
        )
        this@EditPlannedViewModel.amount = newAmount

        saveIfEditMode()
    }

    private fun updateTitle(newTitle: String?) {
        loadedRule = loadedRule().copy(
            title = newTitle
        )
        this.title = newTitle

        saveIfEditMode()
    }

    private fun updateDescription(newDescription: String?) {
        loadedRule = loadedRule().copy(
            description = newDescription
        )
        this@EditPlannedViewModel.description = newDescription

        saveIfEditMode()
    }

    private fun updateCategory(newCategory: Category?) {
        loadedRule = loadedRule().copy(
            categoryId = newCategory?.id?.value
        )
        this@EditPlannedViewModel.category = newCategory

        saveIfEditMode()
    }

    private fun updateAccount(newAccount: Account) {
        loadedRule = loadedRule().copy(
            accountId = newAccount.id
        )
        this@EditPlannedViewModel.account = newAccount

        viewModelScope.launch {
            updateCurrency(account = newAccount)
        }

        saveIfEditMode()
    }

    private fun updateTransactionType(newTransactionType: TransactionType) {
        loadedRule = loadedRule().copy(
            type = newTransactionType
        )
        this@EditPlannedViewModel.transactionType = newTransactionType

        saveIfEditMode()
    }

    private fun saveIfEditMode() {
        if (editMode) {
            save(false)
        }
    }

    // Saves run one at a time; one that closes the screen also blocks further taps until it's done.
    private val saveLock = Mutex()
    private var closing = false

    private fun save(closeScreen: Boolean = true) {
        if (closing || !validate()) {
            return
        }
        if (closeScreen) closing = true
        val since = LogoutLogic.wipeCount.get()

        viewModelScope.launch {
            val saved = try {
                // Refused if "Delete all data" ran, or is running, since the user asked to save.
                saveLock.withLock { ioThread { saveInternal(since) } }.also {
                    if (!it) toaster.error(R.string.save_failed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Saving the planned payment failed; nothing was changed")
                toaster.error(R.string.save_failed)
                false
            }
            // Before closing, so a process that dies in between can't restore a draft of what was saved.
            if (saved) clearDraft()
            when {
                saved && closeScreen -> nav.back()
                !saved && closeScreen -> closing = false
            }
        }
    }

    /** The rule and its generated planned transactions are written in one database transaction. */
    private suspend fun saveInternal(since: Int): Boolean {
        loadedRule = loadedRule().copy(
            type = transactionType ?: error("no transaction type"),
            startDate = with(timeConverter) { startDate?.toUTC() }
                ?: error("no startDate"),
            intervalN = intervalN ?: error("no intervalN"),
            intervalType = intervalType ?: error("no intervalType"),
            categoryId = category?.id?.value,
            accountId = account?.id ?: error("no accountId"),
            title = title?.trim(),
            description = description?.trim(),
            amount = amount ?: error("no amount"),

            isSynced = false
        )

        val rule = loadedRule()
        return logoutLogic.unlessWiping(since) {
            transactionRunner.run {
                val entity = rule.toEntity()
                plannedPaymentRuleWriter.save(entity)
                topUpPlannedPayments.rebuild(entity)
            }
        } != null
    }

    private fun validate(): Boolean {
        if (transactionType == TransactionType.TRANSFER) {
            return false
        }

        formIssues = FormValidators.plannedPayment(
            amount = amount,
            hasSchedule = if (oneTime) validateOneTime() else validateRecurring(),
        )
        return formIssues.isEmpty()
    }

    private fun validateOneTime(): Boolean {
        return startDate != null
    }

    private fun validateRecurring(): Boolean {
        return startDate != null &&
            intervalN != null &&
            intervalN!! > 0 &&
            intervalType != null
    }

    private fun delete() {
        viewModelScope.launch {
            deleteTransactionModalVisible = false
            try {
                ioThread {
                    loadedRule?.let {
                        transactionRunner.run {
                            plannedPaymentRuleWriter.deleteById(it.id)
                            transactionRepository.deletedByRecurringRuleIdAndNoDateTime(
                                recurringRuleId = it.id
                            )
                        }
                    }
                }
                nav.back()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Deleting the planned payment failed; nothing was changed")
                toaster.error(R.string.delete_failed)
            }
        }
    }

    private fun createCategory(data: CreateCategoryData) {
        viewModelScope.launch {
            categoryCreator.createCategory(data) {
                categories = categoryRepository.findAll().toImmutableList()

                updateCategory(it)
            }
        }
    }

    private fun editCategory(updatedCategory: Category) {
        viewModelScope.launch {
            categoryCreator.editCategory(updatedCategory) {
                categories = categoryRepository.findAll().toImmutableList()
            }
        }
    }

    private fun createAccount(data: CreateAccountData) {
        viewModelScope.launch {
            accountCreator.createAccount(data) {
                accounts = accountsAct(Unit).selectable(closedCardIds, usedAccountIds)
            }
        }
    }

    private fun reset() {
        loadedRule = null

        initialTitle = null
        description = null
        category = null
    }

    private fun loadedRule() = loadedRule ?: error("Loaded transaction is null")
}
