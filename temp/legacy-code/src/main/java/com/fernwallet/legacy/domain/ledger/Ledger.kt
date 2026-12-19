package com.fernwallet.legacy.domain.ledger

import arrow.core.toOption
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.model.creditcard.CreditCard
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.legacy.datamodel.ExchangeRate
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import com.fernwallet.wallet.domain.pure.exchange.ExchangeData
import com.fernwallet.wallet.domain.pure.exchange.exchange
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject

/**
 * The ledger (ARCH-02, PR-06): balances, period income and expense, and their totals in one
 * currency, for Home, Accounts, the Balance screen and the balance widget. Loads its inputs once per
 * calculation (accounts, the settled history, the period, cards and rates), instead of two queries,
 * a mapping pass and a rate query per account and per total.
 *
 * - Money: `BigDecimal` from the stored `Double` (as [com.fernwallet.data.temp.migration.getValue]); nothing
 *   here rounds. Conversion is [exchange] (DECIMAL128), the only conversion function.
 * - A currency without a usable rate (none, zero, negative, not finite) is never counted as 0 or 1:1:
 *   it's left out of the total and named in [LedgerTotal.missingRates].
 * - Account inclusion (unchanged): the balance counts accounts in the balance; "with excluded" counts
 *   every account; income and expense count accounts in the balance and credit cards, whose spending
 *   counts even when they're excluded.
 */
class Ledger @Inject constructor(
    private val accountMapper: AccountMapper,
    private val accountDao: AccountDao,
    private val settingsDao: SettingsDao,
    private val transactionDao: TransactionDao,
    private val transactionMapper: TransactionMapper,
    private val creditCardRepository: CreditCardRepository,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val transactionRunner: DbTransactionRunner,
    private val dispatchers: DispatchersProvider,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
) {
    /**
     * Balances up to now, with income and expense in [period] (none when null).
     *
     * Every input is read fresh in one database transaction, so a write that commits meanwhile is
     * either in all of them or in none (the period can't contain a transaction the balances lack, nor
     * can a card's details differ from its history). Nothing comes from a repository memo: accounts
     * are mapped from their rows, the transactions are mapped against those accounts, and the base
     * currency is the committed setting ([fallbackBaseCurrency] is used only when there is no settings
     * row). Accounts without a currency of their own take it. The sums run on the default dispatcher,
     * off the caller's (Home calls from Main), and cancellation stops the result.
     */
    suspend fun load(
        fallbackBaseCurrency: String = CurrencyRepository.FALLBACK_DEFAULT_CURRENCY,
        period: ClosedTimeRange? = null,
    ): LedgerSnapshot {
        val allTime = ClosedTimeRange.allTimeFern(timeProvider)
        val read = transactionRunner.run {
            LedgerInputs(
                base = settingsDao.findFirstOrNull()?.currency?.let(AssetCode::from)?.getOrNull()?.code
                    ?: fallbackBaseCurrency,
                accounts = accountDao.findAll(),
                history = transactionDao.findAllBetween(allTime.from, allTime.to),
                period = period?.let { transactionDao.findAllBetween(it.from, it.to) }.orEmpty(),
                cards = creditCardRepository.findAll(),
                rates = exchangeRatesDao.findAllRates()
                    .associate { (it.baseCurrency to it.currency) to it.toLegacyDomain() },
            )
        }
        return withContext(dispatchers.default) {
            // An account without a usable currency of its own takes the committed base currency. Set on
            // the row, so the mapper never asks CurrencyRepository (its memo can lag behind the settings,
            // and its lookup would be one more settings query per such account inside the transaction).
            val accounts = read.accounts
                .map { it.copy(currency = it.currency?.let(AssetCode::from)?.getOrNull()?.code ?: read.base) }
                .mapNotNull { with(accountMapper) { it.toDomain() }.getOrNull() }
                .sortedBy(Account::orderNum)
            // The same rows and rules as TransactionRepository (rows that don't map are dropped), but
            // against this snapshot's accounts, not the repository's memo.
            val byId = accounts.associateBy { it.id }
            suspend fun List<TransactionEntity>.mapRows(): List<Transaction> =
                mapNotNull { with(transactionMapper) { it.toDomainUsing(findAccount = byId::get) }.getOrNull() }
            ledgerSnapshot(
                baseCurrency = read.base,
                accounts = accounts,
                cards = read.cards,
                history = read.history.mapRows(),
                period = read.period.mapRows(),
                openingOutstanding = openingOutstanding(read.cards, allTime),
                rates = read.rates,
            )
        }
    }

    private class LedgerInputs(
        val base: String,
        val accounts: List<AccountEntity>,
        val history: List<TransactionEntity>,
        val period: List<TransactionEntity>,
        val cards: List<CreditCard>,
        val rates: Map<Pair<String, String>, ExchangeRate>,
    )

    /** Same rule as CalcAccBalanceAct: part of the card's balance from its opening date on, never a transaction. */
    private fun openingOutstanding(cards: List<CreditCard>, range: ClosedTimeRange): Map<AccountId, BigDecimal> =
        cards.filter {
            val opening = with(timeConverter) { it.openingDate.atStartOfDay().toUTC() }
            !opening.isBefore(range.from) && !opening.isAfter(range.to)
        }.associate { it.accountId to it.openingOutstanding }
}

/** Sums of one account's transactions, in the account's currency. */
class AccountSums {
    var balance: BigDecimal = BigDecimal.ZERO
        private set
    var income: BigDecimal = BigDecimal.ZERO
        private set
    var expense: BigDecimal = BigDecimal.ZERO
        private set
    var transfersIn: BigDecimal = BigDecimal.ZERO
        private set
    var transfersOut: BigDecimal = BigDecimal.ZERO
        private set

    internal fun add(transaction: Transaction, account: AccountId) {
        when (transaction) {
            is Income -> transaction.value.amount.value.toBigDecimal().let {
                balance += it
                income += it
            }
            is Expense -> transaction.value.amount.value.toBigDecimal().let {
                balance -= it
                expense += it
            }
            // Each side at its own amount: the destination's is toAmount (the mapper falls back to amount).
            is Transfer -> {
                if (transaction.fromAccount == account) {
                    transaction.fromValue.amount.value.toBigDecimal().let {
                        balance -= it
                        transfersOut += it
                    }
                }
                if (transaction.toAccount == account) {
                    transaction.toValue.amount.value.toBigDecimal().let {
                        balance += it
                        transfersIn += it
                    }
                }
            }
        }
    }
}

/**
 * One pass over [transactions]: the sums of every account they touch. For each account, the same
 * values as folding its own transactions and the transfers into it with AccountValueFunctions.
 */
fun accountSums(transactions: List<Transaction>): Map<AccountId, AccountSums> {
    val sums = HashMap<AccountId, AccountSums>()
    for (trn in transactions) {
        val from = when (trn) {
            is Income -> trn.account
            is Expense -> trn.account
            is Transfer -> trn.fromAccount
        }
        sums.getOrPut(from, ::AccountSums).add(trn, from)
        if (trn is Transfer && trn.toAccount != from) {
            sums.getOrPut(trn.toAccount, ::AccountSums).add(trn, trn.toAccount)
        }
    }
    return sums
}

/** The currencies any of [totals] had to leave out, sorted: what a screen's notice names. */
fun missingRatesOf(vararg totals: LedgerTotal): List<String> =
    totals.flatMap { it.missingRates }.distinct().sorted()

/** A total in one currency: the sum of what could be converted, and the currencies that couldn't. */
data class LedgerTotal(
    val amount: BigDecimal,
    /** Sorted currency codes of accounts in the total that have no usable rate; empty when complete. */
    val missingRates: List<String>,
)

/**
 * @property balance all-time, in the account's currency, a card's opening outstanding included.
 * @property period income, expense and transfers in the requested period, in the account's currency.
 */
data class AccountLedger(
    val account: Account,
    val balance: BigDecimal,
    val period: AccountSums,
)

class LedgerSnapshot(
    val baseCurrency: String,
    /** In [AccountRepository.findAll] order. */
    val accounts: List<AccountLedger>,
    /** Settled transactions up to now, as loaded for the balances. */
    val history: List<Transaction>,
    private val rates: Map<Pair<String, String>, ExchangeRate>,
    /** The card details read with the same snapshot as [accounts] and [history]. */
    val cards: List<CreditCard> = emptyList(),
) {
    /** [amount] in [from] converted to [to], or null when there is no usable rate. */
    suspend fun convert(amount: BigDecimal, from: String, to: String = baseCurrency): BigDecimal? = exchange(
        data = ExchangeData(baseCurrency = baseCurrency, fromCurrency = from.toOption(), toCurrency = to),
        amount = amount,
        getExchangeRate = { base, currency -> rates[base to currency] },
    ).getOrNull()

    suspend fun balance(withExcluded: Boolean = false, currency: String = baseCurrency): LedgerTotal =
        total(accounts.filter { withExcluded || it.account.includeInBalance }, currency) { it.balance }

    suspend fun income(): LedgerTotal = total(incomeExpenseAccounts(), baseCurrency) { it.period.income }

    suspend fun expense(): LedgerTotal = total(incomeExpenseAccounts(), baseCurrency) { it.period.expense }

    private fun incomeExpenseAccounts(): List<AccountLedger> =
        accounts.filter { it.account.includeInBalance || it.account.type == AccountType.CREDIT_CARD }

    private suspend fun total(
        accounts: List<AccountLedger>,
        currency: String,
        amount: (AccountLedger) -> BigDecimal,
    ): LedgerTotal {
        var sum = BigDecimal.ZERO
        val missing = sortedSetOf<String>()
        for (item in accounts) {
            val code = item.account.asset.code
            // Checked with 1, not the amount: a zero amount needs no rate, but the account still can't be totalled.
            if (convert(BigDecimal.ONE, code, currency) == null) {
                missing += code
            } else {
                sum += requireNotNull(convert(amount(item), code, currency))
            }
        }
        return LedgerTotal(sum, missing.toList())
    }
}

/** The pure part of [Ledger.load]. Transactions of accounts not in [accounts] (deleted) are ignored. */
fun ledgerSnapshot(
    baseCurrency: String,
    accounts: List<Account>,
    history: List<Transaction>,
    period: List<Transaction>,
    openingOutstanding: Map<AccountId, BigDecimal>,
    rates: Map<Pair<String, String>, ExchangeRate>,
    cards: List<CreditCard> = emptyList(),
): LedgerSnapshot {
    fun cardOpening(account: Account): BigDecimal =
        openingOutstanding[account.id]?.takeIf { account.type == AccountType.CREDIT_CARD } ?: BigDecimal.ZERO
    val balances = accountSums(history)
    val periodSums = accountSums(period)
    return LedgerSnapshot(
        baseCurrency = baseCurrency,
        accounts = accounts.map { account ->
            AccountLedger(
                account = account,
                balance = (balances[account.id]?.balance ?: BigDecimal.ZERO) - cardOpening(account),
                period = periodSums[account.id] ?: AccountSums(),
            )
        },
        history = history,
        rates = rates,
        cards = cards,
    )
}
