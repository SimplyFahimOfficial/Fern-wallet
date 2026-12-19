package com.fernwallet.data.db

import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * Runs a multi-step write as one database transaction: every write inside [run] is committed
 * together, or none is (on an exception, or if the app is killed part-way). Nested calls join
 * the outer transaction.
 */
interface DbTransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

/**
 * Present in the coroutine context of the code that runs inside the outermost [RoomDbTransactionRunner.run].
 * Things that mirror the database (the repositories' caches) use [afterEnd] to look again once the
 * transaction has committed or rolled back, whatever happened to the data in between.
 */
class TransactionEnd internal constructor() : AbstractCoroutineContextElement(Key) {
    private val actions = CopyOnWriteArrayList<() -> Unit>()

    /** Runs [action] when the transaction is over: committed, rolled back or cancelled. Never suspends. */
    fun afterEnd(action: () -> Unit) {
        actions += action
    }

    internal fun finish(): Unit = actions.forEach { it() }

    companion object Key : CoroutineContext.Key<TransactionEnd>
}

/** The transaction the caller runs in, if any. */
suspend fun currentTransactionEnd(): TransactionEnd? = coroutineContext[TransactionEnd]

class RoomDbTransactionRunner @Inject constructor(
    private val db: FernRoomDatabase,
) : DbTransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T {
        if (coroutineContext[TransactionEnd] != null) return db.withTransaction { block() } // joins the outer one
        val end = TransactionEnd()
        try {
            return withContext(end) { db.withTransaction { block() } }
        } finally {
            // Committed or not, also when cancelled: the caches look at the database again.
            withContext(NonCancellable) { end.finish() }
        }
    }
}
