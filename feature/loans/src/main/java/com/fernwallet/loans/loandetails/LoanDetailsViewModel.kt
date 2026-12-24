package com.fernwallet.loans.loandetails

import com.fernwallet.legacy.LogoutLogic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.LoanRecordDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.write.WriteLoanDao
import com.fernwallet.data.db.dao.write.WriteLoanRecordDao
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.frp.test.TestIdlingResource
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.legacy.datamodel.LoanRecord
import com.fernwallet.legacy.datamodel.temp.toLegacy
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.domain.deprecated.logic.AccountCreator
import com.fernwallet.legacy.domain.deprecated.logic.loantrasactions.MissingLoanRateException
import com.fernwallet.legacy.utils.computationThread
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.loans.loan.data.DisplayLoanRecord
import com.fernwallet.loans.loan.data.figures
import com.fernwallet.loans.loan.data.unconvertedCurrencies
import com.fernwallet.loans.loandetails.events.DeleteLoanModalEvent
import com.fernwallet.loans.loandetails.events.LoanDetailsScreenEvent
import com.fernwallet.loans.loandetails.events.LoanModalEvent
import com.fernwallet.loans.loandetails.events.LoanRecordModalEvent
import com.fernwallet.navigation.LoanDetailsScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.time.impl.DateTimePicker
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.account.selectable
import com.fernwallet.wallet.domain.action.loan.LoanByIdAct
import com.fernwallet.wallet.domain.deprecated.logic.LoanRecordCreator
import com.fernwallet.wallet.domain.deprecated.logic.loantrasactions.LoanTransactionsLogic
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateLoanRecordData
import com.fernwallet.wallet.domain.deprecated.logic.model.EditLoanRecordData
import com.fernwallet.wallet.ui.theme.modal.LoanModalData
import com.fernwallet.wallet.ui.theme.modal.LoanRecordModalData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject

@Stable
@HiltViewModel
class LoanDetailsViewModel @Inject constructor(
    private val loanRecordDao: LoanRecordDao,
    private val loanRecordCreator: LoanRecordCreator,
    private val settingsDao: SettingsDao,
    private val transactionRepository: TransactionRepository,
    private val transactionMapper: TransactionMapper,
    private val accountCreator: AccountCreator,
    private val loanTransactionsLogic: LoanTransactionsLogic,
    private val nav: Navigation,
    private val accountsAct: AccountsAct,
    private val creditCardRepository: CreditCardRepository,
    private val loanByIdAct: LoanByIdAct,
    private val timeConverter: TimeConverter,
    private val timeProvider: TimeProvider,
    private val dateTimePicker: DateTimePicker,
    private val transactionRunner: DbTransactionRunner,
    private val loanWriter: WriteLoanDao,
    private val logoutLogic: LogoutLogic,
    private val loanRecordWriter: WriteLoanRecordDao,
    private val toaster: Toaster,
) : ComposeViewModel<LoanDetailsScreenState, LoanDetailsScreenEvent>() {

    private val baseCurrency = mutableStateOf("")
    private val loan = mutableStateOf<Loan?>(null)
    private val closedCardIds = mutableStateOf<Set<UUID>>(emptySet())
    private val displayLoanRecords =
        mutableStateOf<ImmutableList<DisplayLoanRecord>>(persistentListOf())
    private val loanTotalAmount = mutableDoubleStateOf(0.0)
    private val amountPaid = mutableDoubleStateOf(0.0)
    private val accounts = mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private val loanInterestAmountPaid = mutableDoubleStateOf(0.0)
    private val leftOutCurrencies = mutableStateOf<ImmutableList<String>>(persistentListOf())
    private val selectedLoanAccount = mutableStateOf<Account?>(null)
    private var associatedTransaction: Transaction? = null
    private val createLoanTransaction = mutableStateOf(false)
    private var defaultCurrencyCode = ""
    private val loanModalData = mutableStateOf<LoanModalData?>(null)
    // A record is saved asynchronously while its form stays open; a second tap meanwhile saves nothing.
    private var savingRecord = false
    private val loanRecordModalData = mutableStateOf<LoanRecordModalData?>(null)
    private val waitModalVisible = mutableStateOf(false)
    private val isDeleteModalVisible = mutableStateOf(false)
    private var dateTime = mutableStateOf<Instant>(timeProvider.utcNow())
    lateinit var screen: LoanDetailsScreen

    @Composable
    override fun uiState(): LoanDetailsScreenState {
        LaunchedEffect(Unit) {
            start()
        }

        return LoanDetailsScreenState(
            baseCurrency = baseCurrency.value,
            loan = loan.value,
            displayLoanRecords = displayLoanRecords.value,
            loanTotalAmount = loanTotalAmount.doubleValue,
            amountPaid = amountPaid.doubleValue,
            loanAmountPaid = loanInterestAmountPaid.doubleValue,
            leftOutCurrencies = leftOutCurrencies.value,
            // Full list stays in [accounts] so existing records on a closed card still resolve.
            accounts = accounts.value.selectable(
                closedCardIds.value,
                setOfNotNull(loan.value?.accountId) + displayLoanRecords.value.mapNotNull { it.loanRecord.accountId },
            ),
            selectedLoanAccount = selectedLoanAccount.value,
            createLoanTransaction = createLoanTransaction.value,
            loanModalData = loanModalData.value,
            loanRecordModalData = loanRecordModalData.value,
            waitModalVisible = waitModalVisible.value,
            isDeleteModalVisible = isDeleteModalVisible.value,
            dateTime = dateTime.value
        )
    }

    override fun onEvent(event: LoanDetailsScreenEvent) {
        when (event) {
            is LoanRecordModalEvent -> handleLoanRecordModalEvents(event)
            is LoanModalEvent -> handleLoanModalEvents(event)
            is DeleteLoanModalEvent -> handleDeleteLoanModalEvents(event)
            is LoanDetailsScreenEvent -> handleLoanDetailsScreenEvents(event)
        }
    }

    private fun handleLoanRecordModalEvents(event: LoanDetailsScreenEvent) {
        when (event) {
            is LoanRecordModalEvent.OnClickLoanRecord -> {
                loanRecordModalData.value = LoanRecordModalData(
                    loanRecord = event.displayLoanRecord.loanRecord,
                    baseCurrency = event.displayLoanRecord.loanRecordCurrencyCode,
                    selectedAccount = event.displayLoanRecord.account,
                    createLoanRecordTransaction = event.displayLoanRecord.loanRecordTransaction,
                    isLoanInterest = event.displayLoanRecord.loanRecord.interest,
                    loanAccountCurrencyCode = event.displayLoanRecord.loanCurrencyCode
                )
            }

            is LoanRecordModalEvent.OnCreateLoanRecord -> {
                createLoanRecord(event.loanRecordData)
            }

            is LoanRecordModalEvent.OnDeleteLoanRecord -> {
                deleteLoanRecord(event.loanRecord)
            }

            LoanRecordModalEvent.OnDismissLoanRecord -> {
                closeRecordForm()
            }

            is LoanRecordModalEvent.OnEditLoanRecord -> {
                editLoanRecord(event.loanRecordData)
            }

            is LoanRecordModalEvent.OnChangeDate -> {
                handleChangeDate()
            }
            is LoanRecordModalEvent.OnChangeTime -> {
                handleChangeTime()
            }
            else -> {}
        }
    }

    private fun handleLoanModalEvents(event: LoanDetailsScreenEvent) {
        when (event) {
            LoanModalEvent.OnDismissLoanModal -> {
                loanModalData.value = null
                dateTime.value = timeProvider.utcNow()
            }

            is LoanModalEvent.OnEditLoanModal -> {
                editLoan(event.loan, event.createLoanTransaction)
            }

            LoanModalEvent.PerformCalculation -> {
                waitModalVisible.value = true
            }

            LoanModalEvent.OnChangeDate -> {
                handleLoanChangeDate()
            }

            LoanModalEvent.OnChangeTime -> {
                handleLoanChangeTime()
            }

            else -> {}
        }
    }

    private fun handleDeleteLoanModalEvents(event: LoanDetailsScreenEvent) {
        when (event) {
            DeleteLoanModalEvent.OnDeleteLoan -> {
                deleteLoan()
                isDeleteModalVisible.value = false
            }

            is DeleteLoanModalEvent.OnDismissDeleteLoan -> {
                isDeleteModalVisible.value = event.isDeleteModalVisible
            }

            else -> {}
        }
    }

    private fun handleLoanDetailsScreenEvents(event: LoanDetailsScreenEvent) {
        when (event) {
            LoanDetailsScreenEvent.OnAmountClick -> {
                loanModalData.value = LoanModalData(
                    loan = loan.value,
                    baseCurrency = baseCurrency.value,
                    autoFocusKeyboard = false,
                    autoOpenAmountModal = true,
                    selectedAccount = selectedLoanAccount.value,
                    createLoanTransaction = createLoanTransaction.value
                )
            }

            LoanDetailsScreenEvent.OnEditLoanClick -> {
                loanModalData.value = LoanModalData(
                    loan = loan.value,
                    baseCurrency = baseCurrency.value,
                    autoFocusKeyboard = false,
                    selectedAccount = selectedLoanAccount.value,
                    createLoanTransaction = createLoanTransaction.value
                )
            }

            LoanDetailsScreenEvent.OnAddRecord -> {
                loanRecordModalData.value = LoanRecordModalData(
                    loanRecord = null,
                    baseCurrency = baseCurrency.value,
                    selectedAccount = selectedLoanAccount.value
                )
            }

            is LoanDetailsScreenEvent.OnCreateAccount -> {
                createAccount(event.data)
            }

            else -> {}
        }
    }

    private fun start() {
        deleting = false // the ViewModel outlives a deleted loan's screen
        load(loanId = screen.loanId)
    }

    private fun load(loanId: UUID) {
        viewModelScope.launch {
            TestIdlingResource.increment()

            dateTime.value = timeProvider.utcNow()

            defaultCurrencyCode = ioThread {
                settingsDao.findFirst().currency
            }.also {
                baseCurrency.value = it
            }

            accounts.value = accountsAct(Unit)
            closedCardIds.value = creditCardRepository.findClosedCardIds()

            loan.value = loanByIdAct(loanId)

            loan.value?.let { loan ->
                selectedLoanAccount.value = accounts.value.find {
                    loan.accountId == it.id
                }

                selectedLoanAccount.value?.let { acc ->
                    baseCurrency.value = acc.currency ?: defaultCurrencyCode
                }
            }

            computationThread {
                displayLoanRecords.value =
                    ioThread { loanRecordDao.findAllByLoanId(loanId = loanId) }.map {
                        val trans = ioThread {
                            transactionRepository.findLoanRecordTransaction(
                                it.id
                            )
                        }

                        val account = findAccount(
                            accounts = accounts.value,
                            accountId = it.accountId,
                        )

                        DisplayLoanRecord(
                            it.toLegacyDomain(),
                            account = account,
                            loanRecordTransaction = trans != null,
                            loanRecordCurrencyCode = account?.currency ?: defaultCurrencyCode,
                            loanCurrencyCode = selectedLoanAccount.value?.currency
                                ?: defaultCurrencyCode
                        )
                    }.toImmutableList()
            }

            computationThread {
                // Calculated off the state first, then assigned, to keep the number of compose re-draws down.
                val records = displayLoanRecords.value
                val figures = records.figures(loan.value?.amount ?: 0.0)
                amountPaid.doubleValue = figures.paid
                loanInterestAmountPaid.doubleValue = figures.interestPaid
                loanTotalAmount.doubleValue = figures.total
                leftOutCurrencies.value = records.unconvertedCurrencies().toImmutableList()
            }

            associatedTransaction = ioThread {
                transactionRepository.findLoanTransaction(loanId = loan.value!!.id).let {
                    it?.toLegacy(transactionMapper)
                }
            }

            associatedTransaction?.let {
                createLoanTransaction.value = true
            } ?: run {
                createLoanTransaction.value = false
            }

            TestIdlingResource.decrement()
        }
    }

    fun editLoan(loan: Loan, createLoanTransaction: Boolean = false) {
        // Taken here, when the user acted: every write below is refused if a wipe ran since.
        val since = LogoutLogic.wipeCount.get()
        viewModelScope.launch {
            TestIdlingResource.increment()
            try {
                // The records' conversions, the linked transaction and the loan itself are saved together, or none is:
                // conversions into a currency the loan never took would be counted as if it were its own (FIN-03).
                val saved = ioThread {
                    logoutLogic.unlessWiping(since) {
                        transactionRunner.run {
                            this@LoanDetailsViewModel.loan.value?.let {
                                loanTransactionsLogic.Loan.recalculateLoanRecords(
                                    oldLoanAccountId = it.accountId,
                                    newLoanAccountId = loan.accountId,
                                    loanId = loan.id
                                )
                            }

                            loanTransactionsLogic.Loan.editAssociatedLoanTransaction(
                                loan = loan,
                                createLoanTransaction = createLoanTransaction,
                                transaction = associatedTransaction
                            )

                            // As LoanCreator.edit: a loan without a name or an amount is not saved.
                            if (loan.name.isNotBlank() && loan.amount > 0.0) {
                                loanWriter.save(loan.toEntity().copy(isSynced = false))
                            }
                        }
                    }
                }
                if (saved != null) load(loanId = loan.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: MissingLoanRateException) {
                toaster.error(R.string.loan_rate_missing, e.from, e.to)
            } catch (e: Exception) {
                Timber.e(e, "Saving the loan failed; nothing was changed")
                toaster.error(R.string.save_failed)
            } finally {
                // The "changing the account" dialog ends with the attempt, whichever way it went.
                waitModalVisible.value = false
                TestIdlingResource.decrement()
            }
        }
    }

    private var deleting = false

    private fun deleteLoan() {
        val loan = loan.value ?: return
        if (deleting) return
        deleting = true

        viewModelScope.launch {
            TestIdlingResource.increment()
            try {
                // The loan, its records and its transactions are deleted together, or none of them is.
                ioThread {
                    transactionRunner.run {
                        loanTransactionsLogic.Loan.deleteAssociatedLoanTransactions(loan.id)
                        loanRecordDao.findAllByLoanId(loan.id).forEach { loanRecordWriter.deleteById(it.id) }
                        loanWriter.deleteById(loan.id)
                    }
                }
                nav.back()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Deleting the loan failed; nothing was changed")
                deleting = false
                toaster.error(R.string.delete_failed)
            } finally {
                TestIdlingResource.decrement()
            }
        }
    }

    private fun createLoanRecord(data: CreateLoanRecordData) {
        if (loan.value == null) return
        val loanId = loan.value?.id ?: return
        val localLoan = loan.value!!
        if (savingRecord) return
        savingRecord = true
        val since = LogoutLogic.wipeCount.get() // when the user acted, before any calculation below

        viewModelScope.launch {
            TestIdlingResource.increment()
            var refused = false
            try {
                val modifiedData = data.copy(
                    convertedAmount = loanTransactionsLogic.LoanRecord.calculateConvertedAmount(
                        data = data,
                        loanAccountId = localLoan.accountId
                    )
                )

                val loanRecordUUID = loanRecordCreator.create(
                    loanId = loanId,
                    data = modifiedData,
                    since = since,
                ) {
                    load(loanId = loanId)
                }

                loanRecordUUID?.let {
                    logoutLogic.unlessWiping(since) {
                        loanTransactionsLogic.LoanRecord.createAssociatedLoanRecordTransaction(
                            data = modifiedData,
                            loan = localLoan,
                            loanRecordId = it
                        )
                    }
                }
            } catch (e: MissingLoanRateException) {
                // Nothing was saved: a record without its conversion would be counted at face value. The form
                // stays open with what was typed, so the rate can be added and the record saved again.
                refused = true
                toaster.error(R.string.loan_rate_missing, e.from, e.to)
            } finally {
                finishRecordSave(refused)
            }
        }
    }

    private fun editLoanRecord(editLoanRecordData: EditLoanRecordData) {
        if (savingRecord) return
        savingRecord = true
        val since = LogoutLogic.wipeCount.get() // when the user acted, before any calculation below
        viewModelScope.launch {
            val loanRecord = editLoanRecordData.newLoanRecord
            TestIdlingResource.increment()
            var refused = false
            try {
                val localLoan: Loan = loan.value ?: return@launch

                val convertedAmount = loanTransactionsLogic.LoanRecord.calculateConvertedAmount(
                    loanAccountId = localLoan.accountId,
                    newLoanRecord = editLoanRecordData.newLoanRecord,
                    oldLoanRecord = editLoanRecordData.originalLoanRecord,
                    reCalculateLoanAmount = editLoanRecordData.reCalculateLoanAmount
                )

                val modifiedLoanRecord =
                    editLoanRecordData.newLoanRecord.copy(convertedAmount = convertedAmount)

                logoutLogic.unlessWiping(since) {
                    loanTransactionsLogic.LoanRecord.editAssociatedLoanRecordTransaction(
                        loan = localLoan,
                        createLoanRecordTransaction = editLoanRecordData.createLoanRecordTransaction,
                        loanRecord = loanRecord,
                    )
                }

                loanRecordCreator.edit(modifiedLoanRecord, since) {
                    load(loanId = it.loanId)
                }
            } catch (e: MissingLoanRateException) {
                refused = true
                toaster.error(R.string.loan_rate_missing, e.from, e.to)
            } finally {
                finishRecordSave(refused)
            }
        }
    }

    /** The form closes once a save went through (or was dropped), but not when it was refused: nothing is lost. */
    private fun finishRecordSave(refused: Boolean) {
        savingRecord = false
        if (!refused) closeRecordForm()
        TestIdlingResource.decrement()
    }

    private fun closeRecordForm() {
        loanRecordModalData.value = null
        dateTime.value = timeProvider.utcNow()
    }

    private fun deleteLoanRecord(loanRecord: LoanRecord) {
        val loanId = loan.value?.id ?: return

        viewModelScope.launch {
            TestIdlingResource.increment()

            loanRecordCreator.delete(loanRecord) {
                load(loanId = loanId)
            }

            loanTransactionsLogic.LoanRecord.deleteAssociatedLoanRecordTransaction(loanRecordId = loanRecord.id)

            TestIdlingResource.decrement()
        }
    }

    private fun handleChangeDate() {
        dateTimePicker.pickDate(
            initialDate = loanRecordModalData.value?.loanRecord?.dateTime?.let {
                with(timeConverter) { it.toLocalDateTime().toUTC() }
            } ?: timeProvider.utcNow()
        ) { localDate ->

            val localTime = loanRecordModalData.value?.loanRecord?.dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()

            updateDateTime(localDate.atTime(localTime))
        }
    }

    private fun handleChangeTime() {
        dateTimePicker.pickTime(
            initialTime = loanRecordModalData.value?.loanRecord?.dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()
        ) { localTime ->
            val localDate = loanRecordModalData.value?.loanRecord?.dateTime?.let {
                with(timeConverter) { it.toLocalDate() }
            } ?: timeProvider.localDateNow()

            updateDateTime(localDate.atTime(localTime))
        }
    }

    private fun updateDateTime(newDateTime: LocalDateTime) {
        val newDateTimeUtc = with(timeConverter) { newDateTime.toUTC() }
        loanRecordModalData.value?.let { currentData ->
            loanRecordModalData.value = currentData.copy(
                loanRecord = currentData.loanRecord?.copy(
                    dateTime = newDateTimeUtc
                )
            )
            dateTime.value = newDateTimeUtc
        }
    }

    private fun handleLoanChangeDate() {
        dateTimePicker.pickDate(
            initialDate = loanModalData.value?.loan?.dateTime?.let {
                with(timeConverter) { it.toUTC() }
            } ?: timeProvider.utcNow()
        ) { localDate ->

            val localTime = loanModalData.value?.loan?.dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()

            updateLoanDateTime(localDate.atTime(localTime))
        }
    }

    private fun handleLoanChangeTime() {
        dateTimePicker.pickTime(
            initialTime = loanModalData.value?.loan?.dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()
        ) { localTime ->
            val localDate = loanModalData.value?.loan?.dateTime?.let {
                with(timeConverter) { it.toLocalDate() }
            } ?: timeProvider.localDateNow()

            updateLoanDateTime(localDate.atTime(localTime))
        }
    }

    private fun updateLoanDateTime(newDateTime: LocalDateTime) {
        val newDateTimeUtc = with(timeConverter) { newDateTime.toUTC() }
        loanModalData.value?.let { currentData ->
            loanModalData.value = currentData.copy(
                loan = currentData.loan?.copy(
                    dateTime = newDateTime
                )
            )
            dateTime.value = newDateTimeUtc
        }
    }

    fun onLoanTransactionChecked(boolean: Boolean) {
        createLoanTransaction.value = boolean
    }

    private fun createAccount(data: CreateAccountData) {
        viewModelScope.launch {
            TestIdlingResource.increment()

            accountCreator.createAccount(data) {
                accounts.value = accountsAct(Unit)
            }

            TestIdlingResource.decrement()
        }
    }

    private fun findAccount(
        accounts: List<Account>,
        accountId: UUID?,
    ): Account? {
        return accountId?.let { uuid ->
            accounts.find { acc ->
                acc.id == uuid
            }
        }
    }
}
