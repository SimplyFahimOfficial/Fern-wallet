package com.ivy.data.insights

import android.annotation.SuppressLint
import androidx.room.InvalidationTracker
import com.ivy.base.threading.DispatchersProvider
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.dao.read.FlowRecord
import com.ivy.data.db.dao.read.InsightsDao
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The grouped reads of the trends, cached until a write (NEW-03). The cache is invalidated by Room itself:
 * any committed change to a table the figures come from (a save, an Undo, a backup import, a wipe, from any
 * screen or worker) bumps [generation], so no screen has to remember to say "data changed". A result is stored
 * with the generation it was read under, so a write that lands while a query runs makes that result stale at
 * once instead of caching it. Loading again after a write is the same few grouped statements.
 *
 * Exchange rates are deliberately not here: the rows are in each account's own currency and converted when the
 * figures are built, so a changed rate is picked up without a query.
 */
@Singleton
class InsightsRepository @Inject constructor(
    private val database: IvyRoomDatabase,
    private val dao: InsightsDao,
    private val dispatchers: DispatchersProvider,
) {
    private val generation = AtomicLong()
    private val cache = ConcurrentHashMap<Key, Entry>()

    init {
        database.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer("transactions", "accounts", "credit_cards") {
                override fun onInvalidated(tables: Set<String>) {
                    generation.incrementAndGet()
                    cache.clear()
                }
            }
        )
    }

    /** Income, expenses and transfers per bucket and account, the [OpeningBucket] rows first. */
    suspend fun flows(buckets: List<MonthBucket>): List<FlowRow> = cached(Key.Flows(buckets)) {
        dao.flows(InsightsSql.flows(buckets).toSupportQuery()).map { it.toRow() }
    }

    suspend fun categoryFlows(buckets: List<MonthBucket>): List<CategoryFlowRow> =
        cached(Key.Categories(buckets)) {
            dao.categoryFlows(InsightsSql.categoryFlows(buckets).toSupportQuery())
                .map { CategoryFlowRow(it.bucket, it.accountId, it.categoryId, it.total) }
        }

    /** Unpaid planned transactions due by [horizon], overdue ones included, as one bucket (index 0). */
    suspend fun planned(horizon: Instant): List<FlowRow> = withContext(dispatchers.io) {
        // Not cached: its bound moves with the clock, and it reads only the few unpaid rows.
        dao.flows(InsightsSql.planned(horizon.toEpochMilli()).toSupportQuery()).map { it.toRow() }
    }

    suspend fun firstTransactionAt(): Instant? = cached(Key.First) {
        listOfNotNull(dao.firstTransactionAt()?.let(Instant::ofEpochMilli))
    }.firstOrNull()

    /** How many writes have invalidated the cache so far; tests and benchmarks use it. */
    fun invalidations(): Long = generation.get()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: Key, load: suspend () -> List<T>): List<T> {
        // Room tells observers about a commit asynchronously; asking now means a read right after a write (an Undo,
        // an edit that closed its screen) can't be served the figures from before it.
        refreshNow()
        val startedAt = generation.get()
        val hit = cache[key]
        if (hit != null && hit.generation == startedAt) return hit.rows as List<T>
        val rows = withContext(dispatchers.io) { load() }
        // Stored only if no write happened while it ran; otherwise the next caller reads again.
        if (generation.get() == startedAt) cache[key] = Entry(startedAt, rows)
        return rows
    }

    /**
     * Room's public API only offers a refresh that is not waited for. `refresh` is marked for Room's own use (lint's
     * RestrictedApi) but is the one call that makes a read after a commit certain to see the commit; a test
     * (InsightsRoomTest, "a write after the first load shows in the next") fails if a Room upgrade changes it.
     */
    @SuppressLint("RestrictedApi")
    @Suppress("SpreadOperator") // three table names, once per read
    private suspend fun refreshNow() {
        database.invalidationTracker.refresh(*WatchedTables)
    }

    private fun FlowRecord.toRow(): FlowRow = FlowRow(
        bucket = bucket,
        accountId = accountId,
        kind = when (kind) {
            "INCOME" -> FlowKind.INCOME
            "EXPENSE" -> FlowKind.EXPENSE
            "TRANSFER" -> FlowKind.TRANSFER_OUT
            else -> FlowKind.TRANSFER_IN
        },
        amount = total,
    )

    private companion object {
        val WatchedTables = arrayOf("transactions", "accounts", "credit_cards")
    }

    private class Entry(val generation: Long, val rows: List<Any>)

    private sealed interface Key {
        data class Flows(val buckets: List<MonthBucket>) : Key
        data class Categories(val buckets: List<MonthBucket>) : Key
        data object First : Key
    }
}
