package com.fernwallet.data.repository

import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.DeleteOperation
import com.fernwallet.data.model.sync.Identifiable
import com.fernwallet.data.model.sync.UniqueId
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import org.junit.Test

internal data class Key(override val value: UUID) : UniqueId
internal data class Item(override val id: Key, val version: Int) : Identifiable<Key>

/** ARCH-05: the cache is used from many coroutines at once (Home reload, widget update, workers). */
class RepositoryMemoConcurrencyTest {
    private object Parallel : DispatchersProvider {
        override val main: CoroutineContext = Dispatchers.Default
        override val io: CoroutineContext = Dispatchers.Default
        override val default: CoroutineContext = Dispatchers.Default
    }

    private val observer = DataObserver()
    private val memo = RepositoryMemoFactory(observer, Parallel).createMemo<Item, Key>(
        // Not AllDataChange: that is the bulk write that empties the cache (tested separately).
        getDataWriteSaveEvent = { DataWriteEvent.SaveAccounts(emptyList()) },
        getDateWriteDeleteEvent = { DataWriteEvent.DeleteAccounts(DeleteOperation.All) },
    )

    private fun key(n: Int) = Key(UUID(0, n.toLong()))

    // What the repository's DAO would hold: writes land here, reads come from here.
    private val db = ConcurrentHashMap<Key, Item>()

    private suspend fun save(item: Item) = memo.save(item) { db[it.id] = it }

    private suspend fun loadAll() = memo.findAll({ db.values.toList() }, { toList() })

    @Test
    fun `many concurrent saves and reads never throw and end with every item`() = runBlocking<Unit> {
        val total = 400
        (0 until total).map { n ->
            async(Dispatchers.Default) {
                save(Item(key(n), 1))
                // Readers iterate the cache while the writers change it.
                loadAll()
                memo.items.values.sumOf { it.version }
            }
        }.awaitAll()

        // Writes only let go of what the cache held: the next read loads what the database has.
        loadAll().size shouldBe total
        memo.items.size shouldBe total
        memo.items.values.all { it.version == 1 } shouldBe true
    }

    @Test
    fun `a snapshot taken earlier does not change when the cache does`() = runBlocking<Unit> {
        save(Item(key(1), 1))
        loadAll()
        val before = memo.items

        save(Item(key(2), 1))
        memo.deleteById(key(1)) { db.remove(it) }

        before.keys shouldBe setOf(key(1))
        memo.items.keys shouldBe emptySet<Key>()
        loadAll().map { it.id } shouldBe listOf(key(2))
    }

    @Test
    fun `a slow read cannot bring back an item that was deleted while it ran`() = runBlocking<Unit> {
        save(Item(key(1), 1))
        val readStarted = CompletableDeferred<Unit>()
        val letReadFinish = CompletableDeferred<Unit>()

        val slowRead = async(Dispatchers.Default) {
            // A fresh memo entry would be read from the "database", which still has the old row.
            memo.findById(key(9)) {
                readStarted.complete(Unit)
                letReadFinish.await()
                Item(key(9), 1)
            }
        }
        readStarted.await()
        save(Item(key(9), 2)) // a newer write wins ...
        memo.deleteById(key(9)) { db.remove(it) } // ... and then the item is deleted
        letReadFinish.complete(Unit)
        slowRead.await()

        memo.items.containsKey(key(9)) shouldBe false
    }

    @Test
    fun `a slow findAll started before a write does not overwrite it`() = runBlocking<Unit> {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slow = async(Dispatchers.Default) {
            memo.findAll({
                started.complete(Unit)
                release.await()
                listOf(Item(key(1), 1)) // the database's view from before the write
            }, { toList() })
        }
        started.await()
        save(Item(key(1), 2))
        release.complete(Unit)
        slow.await()

        memo.items[key(1)] shouldBe null // the stale row was not installed
        memo.findAllMemoized shouldBe false // nor claimed as everything
        loadAll().single().version shouldBe 2
    }

    @Test
    fun `a bulk write empties the cache even while readers run`() = runBlocking<Unit> {
        (0 until 50).forEach { save(Item(key(it), 1)) }
        loadAll()

        val readers = (0 until 20).map { launch(Dispatchers.Default) { repeat(200) { memo.items.size } } }
        observer.post(DataWriteEvent.AllDataChange)
        readers.forEach { it.join() }

        memo.items.size shouldBe 0
        memo.findAllMemoized shouldBe false
    }

    @Test
    fun `a read that starts while a delete is running cannot bring the row back`() = runBlocking<Unit> {
        save(Item(key(4), 1))
        val deleteStarted = CompletableDeferred<Unit>()
        val finishDelete = CompletableDeferred<Unit>()
        val delete = async(Dispatchers.Default) {
            memo.deleteById(key(4)) {
                deleteStarted.complete(Unit)
                finishDelete.await() // the row is still in the database
                db.remove(it)
            }
        }
        deleteStarted.await()

        // Starts after the cache dropped the row, reads the row the database still has.
        val read = memo.findById(key(4)) { db[it] }
        read?.version shouldBe 1 // the caller may see it: the delete has not committed yet
        finishDelete.complete(Unit)
        delete.await()

        memo.items.containsKey(key(4)) shouldBe false
        memo.findById(key(4)) { db[it] } shouldBe null
    }

    @Test
    fun `a findAll that overlaps deleteAll does not refill the cache`() = runBlocking<Unit> {
        (1..3).forEach { save(Item(key(it), 1)) }
        val deleteStarted = CompletableDeferred<Unit>()
        val finishDelete = CompletableDeferred<Unit>()
        val deleteAll = async(Dispatchers.Default) {
            memo.deleteAll {
                deleteStarted.complete(Unit)
                finishDelete.await()
                db.clear()
            }
        }
        deleteStarted.await()
        val during = loadAll() // reads the rows the database still has
        during.size shouldBe 3
        finishDelete.complete(Unit)
        deleteAll.await()

        memo.items.size shouldBe 0
        loadAll().size shouldBe 0
    }

    @Test
    fun `overlapping writes of one item end with the cache and the database agreeing`() = runBlocking<Unit> {
        repeat(200) { round ->
            val writers = (1..8).map { version ->
                async(Dispatchers.Default) { save(Item(key(round), version)) }
            }
            writers.awaitAll()
            memo.findById(key(round)) { db[it] } shouldBe db[key(round)]
        }
    }
}
