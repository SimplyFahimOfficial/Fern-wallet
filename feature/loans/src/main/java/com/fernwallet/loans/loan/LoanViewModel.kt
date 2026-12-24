package com.fernwallet.loans.loan

import com.fernwallet.legacy.LogoutLogic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.model.processByType
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.dao.read.LoanRecordDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.write.WriteLoanDao
import com.fernwallet.data.db.entity.LoanRecordEntity
import com.fernwallet.data.model.LoanType
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.frp.test.TestIdlingResource
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.legacy.domain.deprecated.logic.AccountCreator
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.getDefaultFIATCurrency
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.loans.loan.data.DisplayLoan
import com.fernwallet.loans.loan.data.isUnconverted
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.time.impl.DateTimePicker
import com.fernwallet.wallet.domain.action.account.AccountsAct
import com.fernwallet.wallet.domain.action.account.selectable
import com.fernwallet.wallet.domain.action.loan.LoansAct
import com.fernwallet.wallet.domain.deprecated.logic.LoanCreator
import com.fernwallet.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.fernwallet.wallet.domain.deprecated.logic.loantrasactions.LoanTransactionsLogic
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateLoanData
import com.fernwallet.wallet.ui.theme.modal.LoanModalData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID
import javax.inject.Inject

@Stable
@HiltViewModel
class LoanViewModel @Inject constructor(
    private val loanRecordDao: LoanRecordDao,
    private val settingsDao: SettingsDao,
    private val loanCreator: LoanCreator,
    private val logoutLogic: LogoutLogic,
    private val sharedPrefs: SharedPrefs,
    private val accountCreator: AccountCreator,
    private val loanTransactionsLogic: LoanTransactionsLogic,
    private val loansAct: LoansAct,
    private val accountsAct: AccountsAct,
    private val creditCardRepository: CreditCardRepository,
    private val loanWriter: WriteLoanDao,
    private val timeConverter: TimeConverter,
    private val timeProvider: TimeProvider,
    private val dateTimePicker: DateTimePicker,
    private val exchangeRatesLogic: ExchangeRatesLogic,
) : ComposeViewModel<LoanScreenState, LoanScreenEvent>() {

    private var baseCurrencyCode by mutableStateOf(getDefaultFIATCurrency().currencyCode)
    private var completedLoans by mutableStateOf<ImmutableList<DisplayLoan>>(persistentListOf())
    private var pendingLoans by mutableStateOf<ImmutableList<DisplayLoan>>(persistentListOf())
    private var accounts by mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private var closedCardIds by mutableStateOf<Set<UUID>>(emptySet())
    private var selectedAccount by mutableStateOf<Account?>(null)
    private var loanModalData by mutableStateOf<LoanModalData?>(null)
    private var reorderModalVisible by mutableStateOf(false)
    private var dateTime by mutableStateOf<Instant>(timeProvider.utcNow())
    private var selectedTab by mutableStateOf(LoanTab.PENDING)
    private var loaded by mutableStateOf(false)

    /** If true paid off loans will be visible */
    private var paidOffLoanVisibility by mutableStateOf(true)

    /** Contains all loans including both paidOff and pending*/
    private var allLoans: ImmutableList<DisplayLoan> = persistentListOf()
    private var defaultCurrencyCode = ""
    private var totalOweAmount = 0.0
    private var totalOwedAmount = 0.0
    private var missingRates by mutableStateOf<ImmutableList<String>>(persistentListOf())
    private var leftOutCurrencies by mutableStateOf<ImmutableList<String>>(persistentListOf())

    @Composable
    override fun uiState(): LoanScreenState {
        LaunchedEffect(Unit) {
            start()
        }

        return LoanScreenState(
            baseCurrency = getBaseCurrencyCode(),
            accounts = getAccounts(),
            selectedAccount = getSelectedAccount(),
            loanModalData = getLoanModalData(),
            reorderModalVisible = getReorderModalVisible(),
            totalOweAmount = getTotalOweAmount(totalOweAmount, defaultCurrencyCode),
            totalOwedAmount = getTotalOwedAmount(totalOwedAmount, defaultCurrencyCode),
            missingRates = missingRates,
            leftOutCurrencies = leftOutCurrencies,
            paidOffLoanVisibility = getPaidOffLoanVisibility(),
            dateTime = dateTime,
            selectedTab = getSelectedTab(),
            completedLoans = getCompletedLoans(),
            pendingLoans = getPendingLoans(),
            loaded = loaded,
        )
    }

    fun setTab(tab: LoanTab) {
        selectedTab = tab
    }

    @Composable
    private fun getSelectedTab(): LoanTab {
        return selectedTab
    }

    @Composable
    private fun getCompletedLoans(): ImmutableList<DisplayLoan> {
        return completedLoans
    }

    @Composable
    private fun getPendingLoans(): ImmutableList<DisplayLoan> {
        return pendingLoans
    }

    @Composable
    private fun getReorderModalVisible() = reorderModalVisible

    @Composable
    private fun getLoanModalData() = loanModalData

    @Composable
    private fun getBaseCurrencyCode(): String {
        return baseCurrencyCode
    }

    @Composable
    private fun getSelectedAccount() = selectedAccount

    @Composable
    // Closed credit cards aren't offered for new loans; [accounts] stays complete for currency lookups.
    private fun getAccounts(): ImmutableList<Account> = accounts.selectable(closedCardIds)

    @Composable
    private fun getPaidOffLoanVisibility(): Boolean = paidOffLoanVisibility

    override fun onEvent(event: LoanScreenEvent) {
        when (event) {
            is LoanScreenEvent.OnLoanCreate -> {
                createLoan(event.createLoanData)
            }

            is LoanScreenEvent.OnAddLoan -> {
                loanModalData = LoanModalData(
                    loan = null,
                    baseCurrency = baseCurrencyCode,
                    selectedAccount = selectedAccount
                )
            }

            is LoanScreenEvent.OnLoanModalDismiss -> {
                loanModalData = null
                dateTime = timeProvider.utcNow()
            }

            is LoanScreenEvent.OnReOrderModalShow -> {
                reorderModalVisible = event.show
            }

            is LoanScreenEvent.OnReordered -> {
                reorder(event.reorderedList)
            }

            is LoanScreenEvent.OnCreateAccount -> {
                createAccount(event.accountData)
            }

            LoanScreenEvent.OnTogglePaidOffLoanVisibility -> {
                updatePaidOffLoanVisibility()
            }

            is LoanScreenEvent.OnChangeDate -> {
                handleChangeDate()
            }

            is LoanScreenEvent.OnChangeTime -> {
                handleChangeTime()
            }

            is LoanScreenEvent.OnTabChanged -> {
                setTab(event.tab)
            }
        }
    }

    private fun start() {
        viewModelScope.launch(Dispatchers.Default) {
            TestIdlingResource.increment()

            dateTime = timeProvider.utcNow()

            defaultCurrencyCode = ioThread {
                settingsDao.findFirst().currency
            }.also {
                baseCurrencyCode = it
            }

            initialiseAccounts()

            val balances = mutableListOf<LoanBalance>()
            val leftOutRecordCurrencies = sortedSetOf<String>()
            allLoans = ioThread {
                loansAct(Unit)
                    .map { loan ->
                        val (paid, total, leftOut) = calculateAmountPaidAndTotalAmount(loan)
                        leftOutRecordCurrencies += leftOut
                        val amountPaid = paid.toDouble()
                        val loanTotalAmount = total.toDouble()
                        val percentPaid = if (loanTotalAmount != 0.0) {
                            amountPaid / loanTotalAmount
                        } else {
                            0.0
                        }
                        var currCode = findCurrencyCode(accounts, loan.accountId)

                        balances += LoanBalance(loan.type, total - paid, currCode)

                        DisplayLoan(
                            loan = loan,
                            loanTotalAmount = loanTotalAmount,
                            amountPaid = amountPaid,
                            currencyCode = currCode,
                            formattedDisplayText = "${amountPaid.format(currCode)} $currCode / ${
                                loanTotalAmount.format(
                                    currCode
                                )
                            } $currCode (${
                                percentPaid.times(
                                    100
                                ).format(2)
                            }%)",
                            percentPaid = percentPaid
                        )
                    }.toImmutableList()
            }
            val totals = loanTotals(balances) { amount, currency ->
                exchangeRatesLogic.convert(baseCurrency = defaultCurrencyCode, amount = amount, fromCurrency = currency)
            }
            totalOweAmount = totals.owe.toDouble()
            totalOwedAmount = totals.owed.toDouble()
            missingRates = totals.missingRates.toImmutableList()
            leftOutCurrencies = leftOutRecordCurrencies.toImmutableList()
            loadPendingLoans()
            loadCompletedLoans()
            loaded = true

            TestIdlingResource.decrement()
        }
    }

    private fun getTotalOwedAmount(totalOwedAmount: Double, currCode: String): String {
        return if (totalOwedAmount != 0.0) {
            "${totalOwedAmount.format(currCode)} $currCode"
        } else {
            ""
        }
    }

    private fun getTotalOweAmount(totalOweAmount: Double, currCode: String): String {
        return if (totalOweAmount != 0.0) {
            "${totalOweAmount.format(currCode)} $currCode"
        } else {
            ""
        }
    }

    private suspend fun initialiseAccounts() {
        val accountsList = accountsAct(Unit)
        closedCardIds = creditCardRepository.findClosedCardIds()
        accounts = accountsList
        selectedAccount = defaultAccountId(accountsList.selectable(closedCardIds))
        selectedAccount?.let {
            baseCurrencyCode = it.currency ?: defaultCurrencyCode
        }
    }

    private fun handleChangeDate() {
        dateTimePicker.pickDate(
            initialDate = loanModalData?.loan?.dateTime?.let {
                with(timeConverter) { it.toUTC() }
            } ?: timeProvider.utcNow()
        ) { localDate ->
            val localTime = loanModalData?.loan?.dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()

            updateDateTime(localDate.atTime(localTime))
        }
    }

    private fun handleChangeTime() {
        dateTimePicker.pickTime(
            initialTime = loanModalData?.loan?.dateTime?.let {
                with(timeConverter) { it.toLocalTime() }
            } ?: timeProvider.localTimeNow()
        ) { localTime ->
            val localDate = loanModalData?.loan?.dateTime?.let {
                with(timeConverter) { it.toLocalDate() }
            } ?: timeProvider.localDateNow()

            updateDateTime(localDate.atTime(localTime))
        }
    }

    private fun updateDateTime(newDateTime: LocalDateTime) {
        val newDateTimeUtc = with(timeConverter) { newDateTime.toUTC() }
        loanModalData?.let { currentData ->
            loanModalData = currentData.copy(
                loan = currentData.loan?.copy(
                    dateTime = newDateTime
                )
            )
            dateTime = newDateTimeUtc
        }
    }

    private fun createLoan(data: CreateLoanData) {
        val since = LogoutLogic.wipeCount.get() // when the user acted
        viewModelScope.launch {
            TestIdlingResource.increment()

            val uuid = loanCreator.create(data, since) {
                start()
            }

            uuid?.let {
                logoutLogic.unlessWiping(since) {
                    loanTransactionsLogic.Loan.createAssociatedLoanTransaction(data = data, loanId = it)
                }
            }

            TestIdlingResource.decrement()
        }
    }

    private fun reorder(newOrder: List<DisplayLoan>) {
        viewModelScope.launch {
            TestIdlingResource.increment()

            ioThread {
                newOrder.forEachIndexed { index, item ->
                    loanWriter.save(
                        item.loan.toEntity().copy(
                            orderNum = index.toDouble(),
                            isSynced = false
                        )
                    )
                }
            }
            start()

            TestIdlingResource.decrement()
        }
    }

    private fun loadCompletedLoans() {
        completedLoans = allLoans.filter { loan -> loan.percentPaid >= 1.0 }.toImmutableList()
    }

    private fun loadPendingLoans() {
        pendingLoans = allLoans.filter { loan -> loan.percentPaid < 1.0 }.toImmutableList()
    }

    private fun createAccount(data: CreateAccountData) {
        viewModelScope.launch {
            TestIdlingResource.increment()

            accountCreator.createAccount(data) {
                accounts = accountsAct(Unit)
            }

            TestIdlingResource.decrement()
        }
    }

    private fun defaultAccountId(
        accounts: List<Account>,
    ): Account? {
        val lastSelectedId =
            sharedPrefs.getString(SharedPrefs.LAST_SELECTED_ACCOUNT_ID, null)?.let {
                UUID.fromString(it)
            }

        lastSelectedId?.let { uuid ->
            return accounts.find { it.id == uuid }
        } ?: run {
            return if (accounts.isNotEmpty()) accounts[0] else null
        }
    }

    private fun findCurrencyCode(accounts: List<Account>, accountId: UUID?): String {
        return accountId?.let {
            accounts.find { account -> account.id == it }?.currency
        } ?: defaultCurrencyCode
    }

    /**
     *  Calculates the total amount paid and the total loan amount including any changes made to the loan.
     *  @return A Pair containing the total amount paid and the total loan amount.
     */
    private suspend fun calculateAmountPaidAndTotalAmount(loan: Loan): PaidAndTotal {
        val loanCurrency = findCurrencyCode(accounts, loan.accountId)
        val records = ioThread { loanRecordDao.findAllByLoanId(loanId = loan.id) }
        return paidAndTotal(
            loanAmount = loan.amount,
            records = records,
            // An account that is gone has no known currency: its record is not called "another currency".
            currencyOf = { record ->
                if (record.accountId != null && accounts.none { it.id == record.accountId }) {
                    loanCurrency
                } else {
                    findCurrencyCode(accounts, record.accountId)
                }
            },
            loanCurrency = loanCurrency,
        )
    }

    private fun updatePaidOffLoanVisibility() {
        paidOffLoanVisibility = paidOffLoanVisibility.not()
    }
}

/**
 * What was paid of a loan of [loanAmount] and its total with [records] (interest counts toward neither), summed
 * exactly: in `Double`, ten records of 0.1 sum to 0.999…, so a loan of 1 they pay off stayed pending at "100%".
 *
 * A record in another currency than [loanCurrency] counts through its stored conversion. One saved without it
 * (before a missing rate was refused) is left out and its currency listed in [PaidAndTotal.leftOut], never added
 * at its face value (FIN-03).
 */
internal fun paidAndTotal(
    loanAmount: Double,
    records: List<LoanRecordEntity>,
    currencyOf: (LoanRecordEntity) -> String = { "" },
    loanCurrency: String = "",
): PaidAndTotal {
    var paid = BigDecimal.ZERO
    var total = loanAmount.toBigDecimal()
    val leftOut = sortedSetOf<String>()
    records.filterNot { it.interest }.forEach { record ->
        val currency = currencyOf(record)
        if (isUnconverted(record.convertedAmount, currency, loanCurrency)) {
            leftOut += currency.trim().uppercase()
            return@forEach
        }
        val amount = (record.convertedAmount ?: record.amount).toBigDecimal()
        record.loanRecordType.processByType(
            decreaseAction = { paid += amount },
            increaseAction = { total += amount },
        )
    }
    return PaidAndTotal(paid, total, leftOut.toList())
}

internal data class PaidAndTotal(val paid: BigDecimal, val total: BigDecimal, val leftOut: List<String>)

/** What is still to pay of one loan, in its own currency. */
internal class LoanBalance(val type: LoanType, val remaining: BigDecimal, val currency: String)

/** "You owe" and "You are owed" in the base currency, and the currencies left out of both for lack of a rate. */
internal data class LoanTotals(val owe: BigDecimal, val owed: BigDecimal, val missingRates: List<String>)

/**
 * Adds up [balances] with [toBase] (null: no usable rate). A loan without a rate is left out, never added 1:1, and
 * its currency is listed so the screen says the totals are incomplete. A settled loan needs no rate.
 */
internal suspend fun loanTotals(
    balances: List<LoanBalance>,
    toBase: suspend (amount: BigDecimal, currency: String) -> BigDecimal?,
): LoanTotals {
    var owe = BigDecimal.ZERO
    var owed = BigDecimal.ZERO
    val missing = sortedSetOf<String>()
    balances.filter { it.remaining.signum() != 0 }.forEach { balance ->
        val converted = toBase(balance.remaining, balance.currency)
        when {
            converted == null -> missing += balance.currency.trim().uppercase()
            balance.type == LoanType.BORROW -> owe += converted
            else -> owed += converted
        }
    }
    return LoanTotals(owe, owed, missing.toList())
}
