package com.fernwallet.benchmark.micro

import android.content.Context
import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.model.TransactionType
import com.fernwallet.benchmark.seed.BenchmarkSeed
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.insights.InsightsSql
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.data.search.AmountContext
import com.fernwallet.data.search.AmountRange
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.data.search.TransactionFilterSql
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
 * PR-12: the grouped trend statements and the shared search filter on the reference wallet (20,000
 * transactions, five years). The trend queries read one row per month, account and kind, never the history;
 * the filters are the ones Search and Reports build. See docs/PERFORMANCE.md for the numbers.
 */
@RunWith(AndroidJUnit4::class)
class InsightsAndSearchBenchmarks {
    @get:Rule
    val benchmark = BenchmarkRule()

    private val today = LocalDate.of(2026, 12, 31)
    private val wallet = BenchmarkSeed.generate(today)
    private lateinit var db: FernRoomDatabase

    @Before
    fun fillDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        runBlocking {
            db.writeAccountDao.saveMany(wallet.data.accounts)
            db.writeCategoryDao.saveMany(wallet.data.categories)
            db.writeTransactionDao.saveMany(wallet.data.transactions)
        }
    }

    @After
    fun close(): Unit = db.close()

    private fun months(count: Int): List<MonthBucket> = List(count) { i ->
        val month = today.withDayOfMonth(1).minusMonths((count - 1 - i).toLong())
        MonthBucket(
            i,
            month.atStartOfDay().toInstant(ZoneOffset.UTC),
            month.plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC),
        )
    }

    @Test
    fun trendFlowsSixMonths(): Unit = benchmark.measureRepeated {
        runBlocking { db.insightsDao.flows(InsightsSql.flows(months(6)).toSupportQuery()) }
    }

    @Test
    fun trendFlowsTwelveMonths(): Unit = benchmark.measureRepeated {
        runBlocking { db.insightsDao.flows(InsightsSql.flows(months(12)).toSupportQuery()) }
    }

    /** "All history": every month of the five years, one statement. */
    @Test
    fun trendFlowsAllHistory(): Unit = benchmark.measureRepeated {
        runBlocking { db.insightsDao.flows(InsightsSql.flows(months(61)).toSupportQuery()) }
    }

    @Test
    fun trendCategoriesFourMonths(): Unit = benchmark.measureRepeated {
        runBlocking { db.insightsDao.categoryFlows(InsightsSql.categoryFlows(months(4)).toSupportQuery()) }
    }

    @Test
    fun searchText(): Unit = benchmark.measureRepeated {
        val query = TransactionFilterSql.build(TransactionFilter(includeText = listOf(BenchmarkSeed.SEARCH_WORD)))
        runBlocking { db.transactionDao.findAllByFilter(query.toSupportQuery()) }
    }

    @Test
    fun searchMonthAndType(): Unit = benchmark.measureRepeated {
        val month = months(1).single()
        val query = TransactionFilterSql.build(
            TransactionFilter(types = setOf(TransactionType.EXPENSE), from = month.start, to = month.end)
        )
        runBlocking { db.transactionDao.findAllByFilter(query.toSupportQuery()) }
    }

    @Test
    fun searchAmountRange(): Unit = benchmark.measureRepeated {
        val query = TransactionFilterSql.build(
            TransactionFilter(amount = AmountRange(BigDecimal(20), BigDecimal(50))),
            AmountContext(
                BenchmarkSeed.BASE_CURRENCY,
                BenchmarkSeed.rates.filterKeys { it != BenchmarkSeed.BASE_CURRENCY }
            ),
        )
        runBlocking { db.transactionDao.findAllByFilter(query.toSupportQuery()) }
    }
}
