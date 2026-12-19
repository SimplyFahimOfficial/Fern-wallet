package com.fernwallet.accounts

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.creditcards.ui.CardUiMapper
import com.fernwallet.creditcards.ui.CreditCardTileUi
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.model.creditcard.CardStatus
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.domain.creditcard.CreditCardOverviewUseCase
import com.fernwallet.domain.features.Features
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.data.model.AccountData
import com.fernwallet.legacy.data.model.toCloseTimeRange
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

@Stable
@SuppressLint("StaticFieldLeak")
@HiltViewModel
class AccountsViewModel @Inject constructor(
    @ApplicationContext
    private val context: Context,
    private val fernContext: FernWalletCtx,
    private val sharedPrefs: SharedPrefs,
    private val ledger: Ledger,
    private val accountRepository: AccountRepository,
    private val dataObserver: DataObserver,
    private val features: Features,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val creditCardOverviewUseCase: CreditCardOverviewUseCase,
    private val cardUiMapper: CardUiMapper,
) : ComposeViewModel<AccountsState, AccountsEvent>() {
    private var baseCurrency by mutableStateOf("")
    private var accountsData by mutableStateOf<ImmutableList<AccountData>>(persistentListOf())
    private var totalBalanceWithExcluded by mutableStateOf("")
    private var totalBalanceWithExcludedText by mutableStateOf("")
    private var totalBalanceWithoutExcluded by mutableStateOf("")
    private var totalBalanceWithoutExcludedText by mutableStateOf("")
    private var reorderVisible by mutableStateOf(false)
    private var creditCards by mutableStateOf<ImmutableList<CreditCardTileUi>>(persistentListOf())
    private var loadJob: Job? = null
    private var cardsOutstandingTotal by mutableStateOf<Double?>(null)
    private var missingRates by mutableStateOf<ImmutableList<String>>(persistentListOf())

    init {
        viewModelScope.launch {
            dataObserver.writeEvents.collectLatest { event ->
                when (event) {
                    is DataWriteEvent.AccountChange -> {
                        onStart()
                    }

                    // Balances depend on transactions (e.g. one restored by Undo).
                    DataWriteEvent.TransactionsChanged -> {
                        onStart()
                    }

                    else -> {
                        // do nothing
                    }
                }
            }
        }
    }

    @Composable
    override fun uiState(): AccountsState {
        LaunchedEffect(Unit) {
            onStart()
        }

        return AccountsState(
            baseCurrency = getBaseCurrency(),
            accountsData = getAccountsData(),
            totalBalanceWithExcluded = getTotalBalanceWithExcluded(),
            totalBalanceWithExcludedText = getTotalBalanceWithExcludedText(),
            totalBalanceWithoutExcluded = getTotalBalanceWithoutExcluded(),
            totalBalanceWithoutExcludedText = getTotalBalanceWithoutExcludedText(),
            reorderVisible = getReorderVisible(),
            compactAccountsModeEnabled = getCompactAccountsMode(),
            hideTotalBalance = getHideTotalBalance(),
            creditCards = creditCards,
            cardsOutstandingTotal = cardsOutstandingTotal,
            today = timeProvider.localDateNow(),
            missingRates = missingRates,
        )
    }

    @Composable
    private fun getHideTotalBalance(): Boolean {
        return features.hideTotalBalance.asEnabledState()
    }

    @Composable
    private fun getBaseCurrency(): String {
        return baseCurrency
    }

    @Composable
    private fun getAccountsData(): ImmutableList<AccountData> {
        return accountsData
    }

    @Composable
    private fun getTotalBalanceWithExcluded(): String {
        return totalBalanceWithExcluded
    }

    @Composable
    private fun getTotalBalanceWithExcludedText(): String {
        return totalBalanceWithExcludedText
    }

    @Composable
    private fun getTotalBalanceWithoutExcluded(): String {
        return totalBalanceWithoutExcluded
    }

    @Composable
    private fun getTotalBalanceWithoutExcludedText(): String {
        return totalBalanceWithoutExcludedText
    }

    @Composable
    private fun getReorderVisible(): Boolean {
        return reorderVisible
    }

    @Composable
    private fun getCompactAccountsMode(): Boolean {
        return features.compactAccountsMode.asEnabledState()
    }

    override fun onEvent(event: AccountsEvent) {
        viewModelScope.launch(Dispatchers.Default) {
            when (event) {
                is AccountsEvent.OnReorder -> reorder(event.reorderedList)
                is AccountsEvent.OnReorderModalVisible -> reorderModalVisible(event.reorderVisible)
                AccountsEvent.Refresh -> onStart()
            }
        }
    }

    private suspend fun reorder(newOrder: List<AccountData>) {
        ioThread {
            newOrder.mapIndexed { index, accountData ->
                accountRepository.save(accountData.account.copy(orderNum = index.toDouble()))
            }
        }

        onStart()
    }

    /**
     * Reloads are requested on screen entry and on every account/card write (a single save can
     * emit several events). Only the newest load may publish its result: a slower, older load
     * finishing last would otherwise overwrite fresh data with stale data (e.g. an old card design).
     */
    @Synchronized
    private fun onStart() {
        val previous = loadJob
        loadJob = viewModelScope.launch(Dispatchers.Default) {
            previous?.cancelAndJoin()
            startInternally()
        }
    }

    private suspend fun startInternally() {
        val period = com.fernwallet.legacy.data.model.TimePeriod.currentMonth(
            startDayOfMonth = fernContext.startDayOfMonth
        ) // this must be monthly
        val range = period.toRange(fernContext.startDayOfMonth, timeConverter, timeProvider)

        // One ledger load for every account row, both totals, the cards and the notice.
        val ledgerSnapshot = ledger.load(period = range.toCloseTimeRange())
        // The currency the ledger calculated in (the committed setting) labels all of it.
        val baseCurrencyCode = ledgerSnapshot.baseCurrency

        val includeTransfersInCalc =
            sharedPrefs.getBoolean(SharedPrefs.TRANSFERS_AS_INCOME_EXPENSE, false)

        val accountsDataList = ledgerSnapshot.accounts.map { item ->
            val currency = item.account.asset.code
            AccountData(
                account = item.account,
                balance = item.balance.toDouble(),
                // null: shown in its own currency only (the same currency, or no rate).
                balanceBaseCurrency = if (currency == baseCurrencyCode) {
                    null
                } else {
                    ledgerSnapshot.convert(item.balance, currency)?.toDouble()
                },
                monthlyIncome = item.period.income
                    .plus(if (includeTransfersInCalc) item.period.transfersIn else BigDecimal.ZERO).toDouble(),
                monthlyExpenses = item.period.expense
                    .plus(if (includeTransfersInCalc) item.period.transfersOut else BigDecimal.ZERO).toDouble(),
            )
        }

        val withExcluded = ledgerSnapshot.balance(withExcluded = true)
        val totalBalanceWithExcludedAccounts = withExcluded.amount.toDouble()
        val totalBalanceWithoutExcludedAccounts = ledgerSnapshot.balance().amount.toDouble()

        val today = timeProvider.localDateNow()
        val cards = creditCardOverviewUseCase.loadAll(
            accounts = ledgerSnapshot.accounts.map { it.account },
            cards = ledgerSnapshot.cards,
            history = ledgerSnapshot.history,
        )
        val cardTiles = cards.map { cardUiMapper.tile(it, today) }
            .sortedWith(compareBy<CreditCardTileUi> { it.status == CardStatus.CLOSED }.thenBy { it.orderNum })
            .toImmutableList()
        // A card without a rate is left out, like in the balances; the notice names its currency.
        val outstandingTotal = cards.takeIf { it.isNotEmpty() }
            ?.mapNotNull { ledgerSnapshot.convert(it.overview.outstanding, it.account.asset.code) }
            ?.sumOf { it }?.toDouble()

        currentCoroutineContext().ensureActive()
        baseCurrency = baseCurrencyCode
        accountsData = accountsDataList.toImmutableList()
        creditCards = cardTiles
        cardsOutstandingTotal = outstandingTotal
        // Every account is in the "with excluded" total, so its notice covers the whole screen.
        missingRates = withExcluded.missingRates.toImmutableList()
        totalBalanceWithExcluded = totalBalanceWithExcludedAccounts.toString()
        totalBalanceWithExcludedText = context.getString(
            R.string.total,
            baseCurrencyCode,
            totalBalanceWithExcludedAccounts.format(
                baseCurrencyCode
            )
        )
        totalBalanceWithoutExcluded = totalBalanceWithoutExcludedAccounts.toString()
        totalBalanceWithoutExcludedText = context.getString(
            R.string.total_exclusive,
            baseCurrencyCode,
            totalBalanceWithoutExcludedAccounts.format(
                baseCurrencyCode
            )
        )
    }

    private fun reorderModalVisible(visible: Boolean) {
        reorderVisible = visible
    }
}
