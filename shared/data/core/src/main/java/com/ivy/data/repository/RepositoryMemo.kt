package com.ivy.data.repository

import com.ivy.base.threading.DispatchersProvider
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.DeleteOperation
import com.ivy.data.model.sync.Identifiable
import com.ivy.data.model.sync.UniqueId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * never modified afterwards, writers publish a new snapshot with compare-and-set. Every change bumps
 * the snapshot's version, and a read that went to the database installs its result only if no
 * write, delete or bulk invalidation happened while it was running, so a slow read can never bring
 * back a deleted item or overwrite a newer one. A bulk write (backup import, data wipe) shows up as
 * a new [DataObserver.allDataChangeGeneration] and empties the cache.
 *
 * Writes (save, delete) run one at a time, so the order they reach the database is the order they
 * reach the cache, and a delete publishes its removal twice: before the database call, and after it,
 * which also invalidates a read that began in between and could still see the row.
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

    private val writes = Mutex()

    private val state = AtomicReference(Snapshot<T, TID>(dataObserver.allDataChangeGeneration, 0, emptyMap(), false))

    /** An immutable view; later writes don't change it. */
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

    private inline fun update(change: (Map<TID, T>) -> Map<TID, T>) {
        while (true) {
            val s = current()
            val next = Snapshot(s.generation, s.version + 1, change(s.items), s.complete)
            if (state.compareAndSet(s, next)) return
        }
    }

    suspend fun findAll(
        findAllOperation: suspend () -> List<T>,
        sortMemo: Collection<T>.() -> List<T>,
    ): List<T> {
        val before = current()
        if (before.complete) return sortMemo(before.items.values)
        return withContext(dispatchers.io) {
            findAllOperation().also { loaded ->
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
        val before = current()
        before.items[id]?.let { return it }
        return withContext(dispatchers.io) {
            findByIdOperation(id)?.also { item ->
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
            writes.withLock {
                writeOperation(value)
                update { it + (value.id to value) }
            }
            dataObserver.post(getDataWriteSaveEvent(listOf(value)))
        }
    }

    suspend fun saveMany(
        values: List<T>,
        writeOperation: suspend (List<T>) -> Unit,
    ) {
        withContext(dispatchers.io) {
            writes.withLock {
                writeOperation(values)
                update { it + values.map { v -> v.id to v } }
            }
            dataObserver.post(getDataWriteSaveEvent(values))
        }
    }

    suspend fun deleteById(
        id: TID,
        deleteByIdOperation: suspend (TID) -> Unit,
    ) {
        withContext(dispatchers.io) {
            writes.withLock {
                update { it - id }
                deleteByIdOperation(id)
                // A read that began after the first removal may have seen the row; this makes it lose.
                update { it - id }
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
            writes.withLock {
                update { emptyMap() }
                deleteAllOperation()
                update { emptyMap() }
            }
            dataObserver.post(getDataWriteDeleteEvent(DeleteOperation.All))
        }
    }
}
