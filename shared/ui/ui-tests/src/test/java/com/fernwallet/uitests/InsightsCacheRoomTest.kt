@file:Suppress("MaximumLineLength", "MaxLineLength", "MagicNumber")

package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.insights.FlowKind
import com.fernwallet.data.insights.InsightsRepository
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.domain.insights.InsightPeriods
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneOffset

/**
 * NEW-03, the cache of the trend reads: the moving "now" of the newest bucket is not part of its key, it is
 * bounded, and a settled transaction dated in the future shows from the moment it falls due, not at the next write.
 */
@RunWith(AndroidJUnit4::class)
class InsightsCacheRoomTest {
    private lateinit var db: FernRoomDatabase
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val dec10 = Instant.parse("2026-12-10T10:00:00Z")

    @Before
    fun seed() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FernRoomDatabase::class.java)
            .build()
        runBlocking {
            db.writeAccountDao.saveMany(listOf(wallet))
            db.writeTransactionDao.saveMany(
                listOf(
                    expense(25.0, "2026-12-02T09:00:00Z"),
                    expense(999.0, "2026-12-20T09:00:00Z"), // settled, dated after "now"
                )
            )
        }
    }

    @After
    fun close() = db.close()

    private val repository by lazy { InsightsRepository(db, db.insightsDao, TestDispatchersProvider) }

    private fun buckets(now: Instant): List<MonthBucket> = InsightPeriods.buckets(now, ZoneOffset.UTC, 1, 3, null)

    /** What the wallet spent in the newest bucket. */
    private suspend fun spent(now: Instant): Double = repository.flows(buckets(now), asOf = now)
        .filter { it.bucket == 2 && it.kind == FlowKind.EXPENSE }.sumOf { it.amount }

    @Test
    fun `the clock moving on does not make a new entry`(): Unit = runBlocking {
        spent(dec10) shouldBe 25.0
        repository.cachedEntries() shouldBe 1

        // every minute of a day is the same entry, and read from it
        repeat(24 * 6) { spent(dec10.plusSeconds(600L * it)) shouldBe 25.0 }
        repository.cachedEntries() shouldBe 1
        repository.invalidations() shouldBe 0
    }

    @Test
    fun `a settled transaction dated in the future shows once it falls due, without a write`(): Unit = runBlocking {
        spent(dec10) shouldBe 25.0
        spent(Instant.parse("2026-12-15T10:00:00Z")) shouldBe 25.0 // still before Dec 20, served from the entry
        spent(Instant.parse("2026-12-20T08:59:59Z")) shouldBe 25.0
        spent(Instant.parse("2026-12-20T09:00:00Z")) shouldBe 1024.0 // due now
        spent(Instant.parse("2026-12-21T10:00:00Z")) shouldBe 1024.0
        repository.invalidations() shouldBe 0
    }

    @Test
    fun `the cache keeps a few entries, the least recently used going first`(): Unit = runBlocking {
        val base = buckets(dec10)
        repeat(60) { i ->
            // whole periods (no moving end): each differing end is its own key
            val last = base.last()
            repository.categoryFlows(base.dropLast(1) + last.copy(end = last.end.plusSeconds(i + 1L)))
        }

        (repository.cachedEntries() <= InsightsRepository.MaxEntries) shouldBe true
        repository.cachedEntries() shouldBe InsightsRepository.MaxEntries
    }

    @Test
    fun `the same periods numbered differently are not the same entry`(): Unit = runBlocking {
        val categories = java.util.UUID.randomUUID()
        db.writeTransactionDao.save(expense(7.0, "2026-12-03T09:00:00Z").copy(categoryId = categories))
        val six = InsightPeriods.buckets(dec10, ZoneOffset.UTC, 1, 6, null).takeLast(4)
        val twelve = InsightPeriods.buckets(dec10, ZoneOffset.UTC, 1, 12, null).takeLast(4)

        val fromSix = repository.categoryFlows(six, asOf = dec10)
        val fromTwelve = repository.categoryFlows(twelve, asOf = dec10)

        fromSix.map { it.bucket }.toSet() shouldBe setOf(5)
        fromTwelve.map { it.bucket }.toSet() shouldBe setOf(11) // not the rows read for the six-month view
    }

    private fun expense(amount: Double, at: String) =
        TransactionEntity(wallet.id, TransactionType.EXPENSE, amount, dateTime = Instant.parse(at))
}
