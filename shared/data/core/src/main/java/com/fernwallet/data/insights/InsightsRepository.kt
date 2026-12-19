package com.fernwallet.data.insights

import android.annotation.SuppressLint
import androidx.room.InvalidationTracker
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.dao.read.FlowRecord
import com.fernwallet.data.db.dao.read.InsightsDao
import kotlinx.coroutines.withContext
import java.time.Instant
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
 * The newest bucket ("so far") ends at the clock, which would make every read a new key. It is keyed by its
 * start instead, and an entry also remembers the instant it was read for and when the next settled transaction
 * is dated: until then the clock moving on cannot change the figures, after it (a transaction dated in the
 * future that has come due) it is read again. At most [MaxEntries] entries are kept, the least recently used
 * going first.
 *
 * Exchange rates are deliberately not here: the rows are in each account's own currency and converted when the
 * figures are built, so a changed rate is picked up without a query.
 */
@Singleton
class InsightsRepository @Inject constructor(
    private val database: FernRoomDatabase,
    private val dao: InsightsDao,
    private val dispatchers: DispatchersProvider,
) {
    private val generation = AtomicLong()

    // Access-ordered: the eldest entry is the one used least recently. Guarded by itself.
    private val cache = object : LinkedHashMap<Key, Entry>(MaxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>): Boolean = size > MaxEntries
    }

    init {
        database.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer("transactions", "accounts", "credit_cards") {
                override fun onInvalidated(tables: Set<String>) {
                    generation.incrementAndGet()
                    synchronized(cache) { cache.clear() }
                }
            }
        )
    }

    /**
     * Income, expenses and transfers per bucket and account, the [OpeningBucket] rows first.
     * @param asOf the clock when the last bucket ends at "now" (see `InsightPeriods.buckets`); null when the
     * buckets are whole periods.
     */
    suspend fun flows(buckets: List<MonthBucket>, asOf: Instant? = null): List<FlowRow> =
        cached(Key.Flows(starts(buckets), buckets.lastEndOrNull(asOf), asOf != null), asOf) {
            dao.flows(InsightsSql.flows(buckets).toSupportQuery()).map { it.toRow() }
        }

    suspend fun categoryFlows(buckets: List<MonthBucket>, asOf: Instant? = null): List<CategoryFlowRow> =
        cached(Key.Categories(starts(buckets), buckets.lastEndOrNull(asOf), asOf != null), asOf) {
            dao.categoryFlows(InsightsSql.categoryFlows(buckets).toSupportQuery())
                .map { CategoryFlowRow(it.bucket, it.accountId, it.categoryId, it.total) }
        }

    // The index is part of the key: the same four periods are 2..5 of six months and 8..11 of twelve, and the rows
    // carry the index they were read with.
    private fun starts(buckets: List<MonthBucket>): List<Pair<Int, Instant>> = buckets.map { it.index to it.start }

    /** The last bucket's end is part of the key only when it is a fixed date, not the moving clock. */
    private fun List<MonthBucket>.lastEndOrNull(asOf: Instant?): Instant? = if (asOf == null) last().end else null

    /** Unpaid planned transactions due by [horizon], overdue ones included, as one bucket (index 0). */
    suspend fun planned(horizon: Instant): List<FlowRow> = withContext(dispatchers.io) {
        // Not cached: its bound moves with the clock, and it reads only the few unpaid rows.
        dao.flows(InsightsSql.planned(horizon.toEpochMilli()).toSupportQuery()).map { it.toRow() }
    }

    suspend fun firstTransactionAt(): Instant? = cached(Key.First, null) {
        listOfNotNull(dao.firstTransactionAt()?.let(Instant::ofEpochMilli))
    }.firstOrNull()

    /** How many writes have invalidated the cache so far; tests and benchmarks use it. */
    fun invalidations(): Long = generation.get()

    /** How many entries are held (at most [MaxEntries]); tests use it. */
    fun cachedEntries(): Int = synchronized(cache) { cache.size }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: Key, asOf: Instant?, load: suspend () -> List<T>): List<T> {
        // Room tells observers about a commit asynchronously; asking now means a read right after a write (an Undo,
        // an edit that closed its screen) can't be served the figures from before it.
        refreshNow()
        val startedAt = generation.get()
        val nowMs = asOf?.toEpochMilli()
        val hit = synchronized(cache) { cache[key] }
        if (hit != null && hit.generation == startedAt && hit.validAt(nowMs)) return hit.rows as List<T>
        val rows = withContext(dispatchers.io) { load() }
        val dueAt = when (nowMs) {
            null -> Long.MAX_VALUE
            else -> withContext(dispatchers.io) { dao.nextTransactionAfter(nowMs) ?: Long.MAX_VALUE }
        }
        // Stored only if no write happened while it ran; otherwise the next caller reads again.
        synchronized(cache) {
            if (generation.get() == startedAt) cache[key] = Entry(startedAt, nowMs ?: Long.MIN_VALUE, dueAt, rows)
        }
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

    /** [readAt] and [dueAt]: the figures hold for a clock in `[readAt, dueAt)`. */
    private class Entry(val generation: Long, val readAt: Long, val dueAt: Long, val rows: List<Any>) {
        fun validAt(nowMs: Long?): Boolean = nowMs == null || nowMs in readAt until dueAt
    }

    private sealed interface Key {
        data class Flows(val starts: List<Pair<Int, Instant>>, val end: Instant?, val openEnd: Boolean) : Key
        data class Categories(val starts: List<Pair<Int, Instant>>, val end: Instant?, val openEnd: Boolean) : Key
        data object First : Key
    }

    companion object {
        const val MaxEntries = 16
        private val WatchedTables = arrayOf("transactions", "accounts", "credit_cards")
    }
}
