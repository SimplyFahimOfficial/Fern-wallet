package com.fernwallet.data.repository

import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.DeleteOperation
import com.fernwallet.data.db.currentTransactionEnd
import com.fernwallet.data.model.sync.Identifiable
import com.fernwallet.data.model.sync.UniqueId
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

class RepositoryMemoFactory @Inject constructor(
    private val dataObserver: DataObserver,
    private val dispatchers: DispatchersProvider,
) {
    fun <T : Identifiable<TID>, TID : UniqueId> createMemo(
        getDataWriteSaveEvent: (List<T>) -> DataWriteEvent,
        getDateWriteDeleteEvent: (DeleteOperation<TID>) -> DataWriteEvent
    ): RepositoryMemo<T, TID> = RepositoryMemo(
        dataObserver = dataObserver,
        dispatchers = dispatchers,
        getDataWriteSaveEvent = getDataWriteSaveEvent,
        getDataWriteDeleteEvent = getDateWriteDeleteEvent,
    )
}

/**
 * A cache of one repository's items that is safe to use from any number of coroutines (ARCH-05).
 *
 * All state is one immutable [Snapshot] in an [AtomicReference]: readers see a consistent map that is
 * never modified afterwards, and every change is a compare-and-set that bumps the snapshot's version.
 * A read that went to the database installs its result only if nothing changed while it ran, so a
 * slow read can never bring back a deleted item or overwrite a newer one. A bulk write (backup import,
 * data wipe) shows up as a new [DataObserver.allDataChangeGeneration] and empties the cache.
 *
 * Writes never put their value into the cache and never wait for anything: they let go of what the
 * cache holds for the item (and of the claim that it holds everything) once the database call
 * returned, however it ended, and again when the enclosing database transaction is over, because a
 * read that ran inside it could have seen data that was then rolled back, and a read that began
 * before the commit could have seen the old data. Holding a lock across the database call is what
 * this design avoids: inside a Room transaction, that lock and the database's writer lock were taken in
 * opposite orders by two coroutines, which deadlocked. The next read of the item loads what was
 * committed.
 */
class RepositoryMemo<T : Identifiable<TID>, TID : UniqueId> internal constructor(
    private val dataObserver: DataObserver,
    private val dispatchers: DispatchersProvider,
    private val getDataWriteSaveEvent: (List<T>) -> DataWriteEvent,
    private val getDataWriteDeleteEvent: (DeleteOperation<TID>) -> DataWriteEvent,
) {
    private class Snapshot<T, TID>(
        val generation: Int,
        val version: Long,
        val items: Map<TID, T>,
        val complete: Boolean,
    )

    private val state = AtomicReference(Snapshot<T, TID>(dataObserver.allDataChangeGeneration, 0, emptyMap(), false))

    /** An immutable view; later changes don't change it. */
    val items: Map<TID, T>
        get() = current().items

    val findAllMemoized: Boolean
        get() = current().complete

    // The current snapshot, emptied first if a bulk write bypassed the repositories.
    private fun current(): Snapshot<T, TID> {
        while (true) {
            val s = state.get()
            val generation = dataObserver.allDataChangeGeneration
            if (s.generation == generation) return s
            val fresh = Snapshot<T, TID>(generation, s.version + 1, emptyMap(), false)
            if (state.compareAndSet(s, fresh)) return fresh
        }
    }

    /** Forgets [ids] (everything when null) and that the cache holds every item. */
    private fun forget(ids: Collection<TID>?) {
        while (true) {
            val s = current()
            val items = if (ids == null) emptyMap() else s.items - ids.toSet()
            if (state.compareAndSet(s, Snapshot(s.generation, s.version + 1, items, complete = false))) return
        }
    }

    /** Called after a write's database call returned or failed; and once more when its transaction ends. */
    private suspend fun forgetAfterWrite(ids: Collection<TID>?) {
        forget(ids)
        currentTransactionEnd()?.afterEnd { forget(ids) }
    }

    suspend fun findAll(
        findAllOperation: suspend () -> List<T>,
        sortMemo: Collection<T>.() -> List<T>,
    ): List<T> {
        // Inside a transaction the cache is neither read nor written: it holds committed data, the
        // transaction sees its own uncommitted changes, and what it sees may still be rolled back.
        val keep = currentTransactionEnd() == null
        val before = current()
        if (keep && before.complete) return sortMemo(before.items.values)
        return withContext(dispatchers.io) {
            findAllOperation().also { loaded ->
                if (!keep) return@also
                // Only if nothing changed meanwhile; otherwise the next call loads again.
                val all = loaded.associateBy { it.id }
                state.compareAndSet(before, Snapshot(before.generation, before.version + 1, all, true))
            }
        }
    }

    suspend fun findById(
        id: TID,
        findByIdOperation: suspend (TID) -> T?
    ): T? {
        val keep = currentTransactionEnd() == null
        val before = current()
        if (keep) before.items[id]?.let { return it }
        return withContext(dispatchers.io) {
            findByIdOperation(id)?.also { item ->
                if (!keep) return@also
                val items = before.items + (item.id to item)
                state.compareAndSet(before, Snapshot(before.generation, before.version + 1, items, before.complete))
            }
        }
    }

    suspend fun findByIds(
        ids: List<TID>,
        findByIdOperation: suspend (TID) -> T?
    ): List<T> = ids.mapNotNull { id -> findById(id, findByIdOperation) }

    suspend fun save(
        value: T,
        writeOperation: suspend (T) -> Unit,
    ) {
        withContext(dispatchers.io) {
            try {
                writeOperation(value)
            } finally {
                forgetAfterWrite(listOf(value.id))
            }
            dataObserver.post(getDataWriteSaveEvent(listOf(value)))
        }
    }

    suspend fun saveMany(
        values: List<T>,
        writeOperation: suspend (List<T>) -> Unit,
    ) {
        withContext(dispatchers.io) {
            try {
                writeOperation(values)
            } finally {
                forgetAfterWrite(values.map { it.id })
            }
            dataObserver.post(getDataWriteSaveEvent(values))
        }
    }

    suspend fun deleteById(
        id: TID,
        deleteByIdOperation: suspend (TID) -> Unit,
    ) {
        withContext(dispatchers.io) {
            try {
                deleteByIdOperation(id)
            } finally {
                forgetAfterWrite(listOf(id))
            }
            dataObserver.post(
                getDataWriteDeleteEvent(DeleteOperation.Just(listOf(id)))
            )
        }
    }

    suspend fun deleteAll(
        deleteAllOperation: suspend () -> Unit,
    ) {
        withContext(dispatchers.io) {
            try {
                deleteAllOperation()
            } finally {
                forgetAfterWrite(null)
            }
            dataObserver.post(getDataWriteDeleteEvent(DeleteOperation.All))
        }
    }
}
