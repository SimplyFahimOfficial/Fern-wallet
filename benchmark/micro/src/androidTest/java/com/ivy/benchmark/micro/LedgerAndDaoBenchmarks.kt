package com.ivy.benchmark.micro

import android.content.Context
import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import arrow.core.NonEmptyList
import arrow.core.nonEmptyListOf
import com.ivy.benchmark.seed.BenchmarkSeed
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.model.AccountId
import com.ivy.data.model.Expense
import com.ivy.data.model.Income
import com.ivy.data.model.PositiveValue
import com.ivy.data.model.Transaction
import com.ivy.data.model.TransactionId
import com.ivy.data.model.TransactionMetadata
import com.ivy.data.model.Transfer
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.legacy.domain.ledger.accountSums
import com.ivy.legacy.domain.pure.transaction.AccountValueFunctions
import com.ivy.wallet.domain.pure.transaction.foldTransactions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The queries Home, the account screen and search run on every reload, and the balance fold, on the
 * reference wallet (20,000 transactions, schema 133 with the PERF-02 indexes). The anchor date is
 * fixed, so every run, device and commit measures the identical data. The suspend DAO calls are
 * driven with `runBlocking`: that bridge costs the same in every run, so compare a benchmark only
 * with itself.
 */
@RunWith(AndroidJUnit4::class)
class LedgerAndDaoBenchmarks {
    @get:Rule
    val benchmark = BenchmarkRule()

    // The last day of a month, so the month below is complete in the seeded history.
    private val today = LocalDate.of(2026, 12, 31)
    private val wallet = BenchmarkSeed.generate(today)
    private lateinit var db: IvyRoomDatabase
    private val firstAccount = wallet.data.accounts.first().id

    @Before
    fun fillDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, IvyRoomDatabase::class.java).build()
        runBlocking {
            db.writeAccountDao.saveMany(wallet.data.accounts)
            db.writeCategoryDao.saveMany(wallet.data.categories)
            db.writePlannedPaymentRuleDao.saveMany(wallet.data.plannedPaymentRules)
            db.writeTransactionDao.saveMany(wallet.data.transactions)
        }
    }

    @After
    fun close(): Unit = db.close()

    private val monthStart = today.withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC)
    private val monthEnd = today.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)
    private val allTimeStart =
        today.minusYears(BenchmarkSeed.HISTORY_YEARS + 1).atStartOfDay().toInstant(ZoneOffset.UTC)

    /** Home's period: the transactions of one month, for every account. */
    @Test
    fun findAllBetweenMonth(): Unit = benchmark.measureRepeated {
        runBlocking { db.transactionDao.findAllBetween(monthStart, monthEnd) }
    }

    /** The all-time balance of one account loads its whole history, once per account per reload. */
    @Test
    fun findAllByAccountAllTime(): Unit = benchmark.measureRepeated {
        runBlocking { db.transactionDao.findAllByAccountAndBetween(firstAccount, allTimeStart, monthEnd) }
    }

    /** ...and the transfers into it, which the balance adds. */
    @Test
    fun findAllToAccountAllTime(): Unit = benchmark.measureRepeated {
        runBlocking { db.transactionDao.findAllToAccountAndBetween(firstAccount, allTimeStart, monthEnd) }
    }

    /** Search by title (the screen filters in memory today; this is the DAO equivalent). */
    @Test
    fun findByTitle(): Unit = benchmark.measureRepeated {
        runBlocking { db.transactionDao.findAllByTitleMatchingPattern("%${BenchmarkSeed.SEARCH_WORD}%") }
    }

    @Test
    fun countHappened(): Unit = benchmark.measureRepeated {
        runBlocking { db.transactionDao.countHappenedTransactions() }
    }

    /** Saving one transaction (an upsert of an existing row, so the table stays the same size). */
    @Test
    fun saveTransaction() {
        val row: TransactionEntity = wallet.data.transactions.first { it.dateTime != null }
        benchmark.measureRepeated { runBlocking { db.writeTransactionDao.save(row) } }
    }

    /** `foldTransactions` over one account's history: the legacy balance calculation (one loop since PR-06). */
    @Test
    fun foldOneAccount() {
        val history = model(
            wallet.data.transactions.filter {
                (it.accountId == firstAccount || it.toAccountId == firstAccount) && it.dateTime != null
            }
        )
        benchmark.measureRepeated { fold(history) }
    }

    /** The same fold over the whole wallet's size, to show how the cost grows with history. */
    @Test
    fun foldWholeWallet() {
        val history = model(wallet.data.transactions.filter { it.dateTime != null })
        benchmark.measureRepeated { fold(history) }
    }

    /** The ledger's one pass: every account's balance, income, expense and transfers (PR-06). */
    @Test
    fun ledgerWholeWallet() {
        val history = model(wallet.data.transactions.filter { it.dateTime != null })
        benchmark.measureRepeated { accountSums(history) }
    }

    private fun fold(history: List<Transaction>): NonEmptyList<BigDecimal> =
        foldTransactions(history, nonEmptyListOf(AccountValueFunctions::balance), firstAccount)

    private fun model(rows: List<TransactionEntity>): List<Transaction> {
        val currencies = wallet.data.accounts.associate { it.id to AssetCode.from(it.currency!!).getOrNull()!! }
        fun value(amount: Double, account: java.util.UUID) =
            PositiveValue(PositiveDouble.from(amount).getOrNull()!!, currencies.getValue(account))
        return rows.map {
            val from = AccountId(it.accountId)
            val common = Triple(TransactionId(it.id), it.dateTime!!, TransactionMetadata(null, null, null, null))
            val (id, time, metadata) = common
            when (it.type) {
                TransactionType.INCOME -> {
                    val amount = value(it.amount, it.accountId)
                    Income(id, null, null, null, time, true, metadata, emptyList(), amount, from)
                }
                TransactionType.EXPENSE -> {
                    val amount = value(it.amount, it.accountId)
                    Expense(id, null, null, null, time, true, metadata, emptyList(), amount, from)
                }
                TransactionType.TRANSFER -> {
                    val to = checkNotNull(it.toAccountId)
                    Transfer(
                        id, null, null, null, time, true, metadata, emptyList(),
                        from, value(it.amount, it.accountId), AccountId(to), value(checkNotNull(it.toAmount), to),
                    )
                }
            }
        }
    }
}
