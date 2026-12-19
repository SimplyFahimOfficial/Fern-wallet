@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.insights.InsightsSql
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.data.search.AmountContext
import com.fernwallet.data.search.AmountRange
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.data.search.TransactionFilterSql
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random

/**
 * PERF-04 / NEW-03 on a large wallet: 100,000 settled transactions over ten years, 12 accounts in three
 * currencies, run on real SQLite on the JVM. The numbers are printed (see docs/PERFORMANCE.md); the bounds
 * are far above what is measured, so they fail on a mistake in the plan (a table scan per month, the history
 * loaded into memory), not on a slow machine. The microbenchmarks in `benchmark/micro` give the device figures.
 */
@RunWith(AndroidJUnit4::class)
class LargeWalletRoomTest {
    private lateinit var db: FernRoomDatabase
    private val today = LocalDate.of(2026, 12, 31)
    private val currencies = listOf("USD", "EUR", "INR")
    private val accounts = List(12) {
        AccountEntity(name = "A$it", currency = currencies[it % 3], color = 0, orderNum = it.toDouble())
    }

    @Before
    fun seed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        val random = Random(7)
        val first = today.minusYears(10).atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        val last = today.atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        val words = listOf("Coffee", "Rent", "Groceries", "Taxi", "Lunch", "Books", "Fuel", "Gym")
        runBlocking {
            db.writeAccountDao.saveMany(accounts)
            repeat(100) { chunk ->
                db.writeTransactionDao.saveMany(
                    List(1_000) { i ->
                        val from = accounts[random.nextInt(accounts.size)]
                        val kind = random.nextInt(100)
                        val to = accounts[(accounts.indexOf(from) + 1 + random.nextInt(accounts.size - 1)) % accounts.size]
                        TransactionEntity(
                            accountId = from.id,
                            type = when {
                                kind < 8 -> TransactionType.TRANSFER
                                kind < 28 -> TransactionType.INCOME
                                else -> TransactionType.EXPENSE
                            },
                            amount = 1.0 + random.nextInt(50_000) / 100.0,
                            toAccountId = to.id.takeIf { kind < 8 },
                            toAmount = (1.0 + random.nextInt(50_000) / 100.0).takeIf { kind < 8 },
                            title = words[random.nextInt(words.size)] + " " + (chunk * 1_000 + i),
                            dateTime = Instant.ofEpochSecond(first + random.nextLong(last - first)),
                            categoryId = null,
                        )
                    }
                )
            }
        }
    }

    @After
    fun close() = db.close()

    private fun months(count: Int): List<MonthBucket> = List(count) { i ->
        val month = today.withDayOfMonth(1).minusMonths((count - 1 - i).toLong())
        MonthBucket(
            i,
            month.atStartOfDay().toInstant(ZoneOffset.UTC),
            month.plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC)
        )
    }

    private val BoundMillis = 5_000L

    private fun <T> timed(name: String, block: suspend () -> T): T {
        runBlocking { block() } // warm up the page cache and the JIT
        val start = System.nanoTime()
        val result = runBlocking { block() }
        val millis = (System.nanoTime() - start) / 1_000_000
        println("LARGE-WALLET $name: $millis ms")
        (millis < BoundMillis) shouldBe true
        return result
    }

    @Test
    fun `trend queries read a row per month and account, not the history`() {
        val six = timed("trend 6 months") { db.insightsDao.flows(InsightsSql.flows(months(6)).toSupportQuery()) }
        val twelve = timed("trend 12 months") { db.insightsDao.flows(InsightsSql.flows(months(12)).toSupportQuery()) }
        val all =
            timed("trend all (120 months)") { db.insightsDao.flows(InsightsSql.flows(months(120)).toSupportQuery()) }
        val categories = timed("categories 4 months") {
            db.insightsDao.categoryFlows(InsightsSql.categoryFlows(months(4)).toSupportQuery())
        }

        // 120 months x 12 accounts x (income, expense, transfer out, transfer in) at most, plus the opening rows
        val query = InsightsSql.flows(months(120))
        val plan = db.openHelper.writableDatabase
            .query("EXPLAIN QUERY PLAN ${query.sql}", query.args.toTypedArray())
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("detail"))) } }
        // each month is a range scan of the date index; a temporary index of the table would be the 1.9 s plan
        plan.none { it.contains("AUTOMATIC") || it.startsWith("SCAN TABLE transactions") } shouldBe true
        plan.count { it.contains("USING INDEX index_transactions_dateTime") } shouldBe 2
        (all.size <= 120 * 12 * 4 + 12 * 4) shouldBe true
        (six.size < all.size && twelve.size < all.size) shouldBe true
        (categories.size <= 4 * 12) shouldBe true
        // the sums are all the transactions there are: every row of the ten years lands in a bucket
        val total = all.filter { it.kind == "INCOME" || it.kind == "EXPENSE" }.sumOf { it.total }
        val expected = db.openHelper.readableDatabase
            .query("SELECT SUM(amount) FROM transactions WHERE type != 'TRANSFER'").use {
                it.moveToFirst()
            it.getDouble(0)
            }
        (Math.abs(total - expected) < 1e-3 * expected) shouldBe true
    }

    @Test
    fun `search by text, by month and type, and by amount`() {
        val coffee = timed("search text") {
            db.transactionDao.findAllByFilter(
                TransactionFilterSql.build(TransactionFilter(includeText = listOf("coffee 1"))).toSupportQuery()
            )
        }
        val month = months(1).single()
        val inMonth = timed("search month + type") {
            db.transactionDao.findAllByFilter(
                TransactionFilterSql.build(
                    TransactionFilter(types = setOf(TransactionType.EXPENSE), from = month.start, to = month.end)
                ).toSupportQuery()
            )
        }
        val priced = timed("search amount 20..50 USD") {
            db.transactionDao.findAllByFilter(
                TransactionFilterSql.build(
                    TransactionFilter(amount = AmountRange(BigDecimal(20), BigDecimal(50))),
                    AmountContext("USD", mapOf("EUR" to 0.92, "INR" to 83.0)),
                ).toSupportQuery()
            )
        }

        // the same filter with a rate table of 2,000 currencies: one bound string, so no variable limit and little extra time
        val manyRates = AmountContext(
            "USD",
            mapOf("EUR" to 0.92, "INR" to 83.0) + (0 until 2_000).associate { "ZA%04d".format(it) to 1.0 + it },
        )
        val pricedManyRates = timed("search amount 20..50 USD, 2000 rates") {
            db.transactionDao.findAllByFilter(
                TransactionFilterSql.build(TransactionFilter(amount = AmountRange(BigDecimal(20), BigDecimal(50))), manyRates)
                    .toSupportQuery()
            )
        }

        pricedManyRates.map { it.id }.toSet() shouldBe priced.map { it.id }.toSet()
        (coffee.isNotEmpty() && inMonth.isNotEmpty() && priced.isNotEmpty()) shouldBe true
        (inMonth.size < 1_000) shouldBe true // a month is about 1/120 of the history
    }
}
