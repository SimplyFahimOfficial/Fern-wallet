package com.fernwallet.wallet

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.DeleteOperation
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.model.sync.Identifiable
import com.fernwallet.data.model.sync.UniqueId
import com.fernwallet.data.repository.RepositoryMemoFactory
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.coroutines.CoroutineContext

private data class RowId(override val value: UUID) : UniqueId
private data class Row(override val id: RowId, val name: String) : Identifiable<RowId>

/**
 * ARCH-05 on the real transaction path (Room, Robolectric): the cache never holds a lock while it waits
 * for the database, and what it holds is what was committed, whether a transaction commits, rolls back
 * or a write is cancelled.
 */
@RunWith(AndroidJUnit4::class)
class RepositoryMemoTransactionTest {
    private object Parallel : DispatchersProvider {
        override val main: CoroutineContext = Dispatchers.Default
        override val io: CoroutineContext = Dispatchers.IO
        override val default: CoroutineContext = Dispatchers.Default
    }

    private lateinit var db: FernRoomDatabase
    private lateinit var dbName: String
    private lateinit var runner: RoomDbTransactionRunner
    private val observer = DataObserver()
    private val memo = RepositoryMemoFactory(observer, Parallel).createMemo<Row, RowId>(
        getDataWriteSaveEvent = { DataWriteEvent.SaveAccounts(emptyList()) },
        getDateWriteDeleteEvent = { DataWriteEvent.DeleteAccounts(DeleteOperation.All) },
    )

    @Before
    fun setUp() {
        // A file, not an in-memory database: that one has a single connection, so a read could not
        // run while a transaction is open, and the interleavings below could not happen.
        val context = ApplicationProvider.getApplicationContext<Context>()
        dbName = "memo-test-${UUID.randomUUID()}.db"
        db = Room.databaseBuilder(context, FernRoomDatabase::class.java, dbName).build()
        runner = RoomDbTransactionRunner(db)
    }

    @After
    fun tearDown() {
        db.close()
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(dbName)
    }

    private fun id(n: Int) = RowId(UUID(0, n.toLong()))

    private suspend fun write(row: Row) =
        db.writeAccountDao.save(AccountEntity(name = row.name, color = 0, id = row.id.value))

    private suspend fun read(id: RowId): Row? =
        db.accountDao.findById(id.value)?.let { Row(RowId(it.id), it.name) }

    private suspend fun save(row: Row) = memo.save(row) { write(it) }

    private suspend fun find(id: RowId) = memo.findById(id) { read(it) }

    @Test
    fun `a write inside a transaction and a write outside it never wait for each other`() = runBlocking<Unit> {
        val firstSaved = CompletableDeferred<Unit>()
        val otherIsWriting = CompletableDeferred<Unit>()

        withTimeout(20_000) {
            val inside = launch(Dispatchers.Default) {
                runner.run {
                    save(Row(id(1), "first"))
                    firstSaved.complete(Unit)
                    // The other write is now inside the cache's write call, waiting for the database.
                    otherIsWriting.await()
                    save(Row(id(2), "second"))
                }
            }
            val outside = launch(Dispatchers.Default) {
                firstSaved.await()
                memo.save(Row(id(3), "third")) {
                    otherIsWriting.complete(Unit)
                    write(it)
                }
            }
            inside.join()
            outside.join()
        }

        listOf(1, 2, 3).map { find(id(it))?.name } shouldBe listOf("first", "second", "third")
    }

    @Test
    fun `a transaction reads its update while an outside reader caches the old value`() = runBlocking<Unit> {
        save(Row(id(1), "old"))
        val updated = CompletableDeferred<Unit>()
        val outsideCached = CompletableDeferred<Unit>()

        withTimeout(20_000) {
            val inside = launch(Dispatchers.Default) {
                runner.run {
                    write(Row(id(1), "new")) // not through the memo: nothing evicts the old entry
                    updated.complete(Unit)
                    outsideCached.await()
                    // The cache holds "old" now; the transaction must neither get it nor publish its own read.
                    find(id(1))?.name shouldBe "new"
                    memo.findAll({ listOfNotNull(read(id(1))) }, { toList() }).map { it.name } shouldBe listOf("new")
                }
            }
            launch(Dispatchers.Default) {
                updated.await()
                find(id(1))?.name shouldBe "old" // the committed value, cached
                memo.items[id(1)]?.name shouldBe "old"
                outsideCached.complete(Unit)
            }.join()
            inside.join()
        }

        // Nothing the transaction read was published (the direct write left "old" in place on purpose).
        memo.items[id(1)]?.name shouldBe "old"
        memo.findAllMemoized shouldBe false
    }

    @Test
    fun `a rolled back transaction leaves nothing in the cache, even what was read inside it`() = runBlocking<Unit> {
        save(Row(id(1), "old"))
        find(id(1))?.name shouldBe "old"

        runCatching {
            runner.run {
                save(Row(id(1), "new"))
                save(Row(id(2), "never"))
                find(id(2))?.name shouldBe "never" // seen inside the transaction
                memo.findAll({ listOf(read(id(1))!!, read(id(2))!!) }, { toList() }).size shouldBe 2
                error("rolled back")
            }
        }

        find(id(1))?.name shouldBe "old"
        find(id(2)) shouldBe null
        memo.findAll({ listOfNotNull(read(id(1)), read(id(2))) }, { toList() }).map { it.name } shouldBe listOf("old")
    }

    @Test
    fun `a read that began before the commit cannot keep the old row after it`() = runBlocking<Unit> {
        save(Row(id(1), "old"))
        val written = CompletableDeferred<Unit>()
        val readDone = CompletableDeferred<Unit>()

        val writer = launch(Dispatchers.Default) {
            runner.run {
                save(Row(id(1), "new"))
                written.complete(Unit)
                readDone.await() // commits only after the other read finished
            }
        }
        written.await()
        find(id(1))?.name shouldBe "old" // another connection: the commit has not happened
        readDone.complete(Unit)
        writer.join()

        find(id(1))?.name shouldBe "new"
    }

    @Test
    fun `a cancelled write does not leave the old row cached`() = runBlocking<Unit> {
        save(Row(id(1), "old"))
        find(id(1))?.name shouldBe "old"
        val writing = CompletableDeferred<Unit>()

        val job = launch(Dispatchers.Default) {
            memo.save(Row(id(1), "new")) {
                write(it)
                writing.complete(Unit)
                awaitCancellation()
            }
        }
        writing.await()
        job.cancelAndJoin()

        memo.items.containsKey(id(1)) shouldBe false
        find(id(1))?.name shouldBe "new" // what the database has
    }

    @Test
    fun `a delete inside a transaction that rolls back keeps the row`() = runBlocking<Unit> {
        save(Row(id(1), "kept"))
        find(id(1))

        runCatching {
            runner.run {
                memo.deleteById(id(1)) { db.writeAccountDao.deleteById(it.value) }
                find(id(1)) shouldBe null
                error("rolled back")
            }
        }

        find(id(1))?.name shouldBe "kept"
    }

    @Test
    fun `a bulk write empties the cache, also the rows a transaction committed`() = runBlocking<Unit> {
        runner.run { save(Row(id(1), "a")) }
        find(id(1))
        observer.post(DataWriteEvent.AllDataChange)

        memo.items.size shouldBe 0
        memo.findAllMemoized shouldBe false
    }
}
