package com.fernwallet.data.backup.auto

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.Wallet
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Recovery from what a killed process leaves in a folder whose listing can be stale, and the guarantee that no plain
 * file is being written when encryption is acknowledged. A "kill" is a write that fails with every later delete
 * failing too: what is left is what a dead process leaves, and the journal in the store is what it wrote before.
 */
class AutoBackupRecoveryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout(120, TimeUnit.SECONDS)

    private val folder = FakeBackupFolder()
    private val time = FakeTime()
    private val vault = FakeVault()
    private val gate = PlainWriteGate()

    /** One process: a runner and a controller sharing a store. A new Env on the same store and folder is a restart. */
    private inner class Env(
        val store: FakeAutoBackupStore = FakeAutoBackupStore(config()),
        credentials: BackupCredentialVault = vault,
        val gate: PlainWriteGate = PlainWriteGate(),
    ) {
        init {
            vault.store = store
        }

        val wallet = Wallet(tempFolder.newFolder()).also { runBlocking { it.seed() } }
        val folders = FakeFolders(folder)
        val controller = AutoBackupController(store, credentials, folders, mockk(relaxed = true), time, gate)
            .apply { plainWriteWaitMillis = 300 }
        val runner = AutoBackupRunner(wallet.useCase, store, credentials, folders, time, gate)
            .apply { waitForWalletMillis = 200 }

        fun run(): AutoBackupOutcome = runBlocking { runner.run() }
    }

    private fun config(keep: Int = 3) =
        AutoBackupConfig(enabled = true, folderUri = "content://tree/b", folderName = "B", keep = keep)

    private suspend fun Wallet.seed() {
        val bank = AccountEntity(name = "Bank", currency = "EUR", color = 1)
        accounts.save(bank)
        transactions.save(
            TransactionEntity(
                accountId = bank.id,
                type = TransactionType.EXPENSE,
                amount = 1.5,
                title = "Lunch",
                dateTime = Instant.EPOCH
            )
        )
    }

    private fun name(at: String, ext: String = "zip") = "FernWalletAuto_$at.$ext"
    private val now get() = name("20261214-103000")
    private val finals get() = folder.entries.values.filter { BackupFileNames.isComplete(it.name) }
    private fun laterRun() {
        time.now = time.now.plusSeconds(120)
    }

    /** Runs once and dies in the write: the file and marker are left, every delete after it fails. */
    private fun Env.killedInTheWrite(cutAfter: Int? = null): AutoBackupOutcome = runBlocking {
        folder.cutWriteAfter = cutAfter
        folder.beforeWrite = {
            folder.failDelete = true
            if (cutAfter == null) throw IOException("killed")
        }
        runner.run().also {
            folder.beforeWrite = {}
            folder.cutWriteAfter = null
            folder.failDelete = false
        }
    }

    // region a stale listing never makes a marker go

    @Test
    fun `recovery deletes a killed run's file by id even when the listing doesn't show it, then its marker`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config(keep = 2))
        val old = folder.put(name("20261201-000000"))
        Env(store).killedInTheWrite().shouldBeInstanceOf<AutoBackupOutcome.Failed>()
        val file = finals.single { it.id != old.id }
        folder.names().contains(BackupFileNames.marker(now)) shouldBe true
        folder.hiddenFromListing = { it.id == file.id } // a cached listing from before the file existed
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(file.id) shouldBe false
        folder.names().none { it.endsWith(".incomplete") } shouldBe true
        folder.entries.containsKey(old.id) shouldBe true
        store.unfinished() shouldBe emptyList()
    }

    @Test
    fun `a marker whose file can't be deleted yet stays, however the listing looks, until it can be`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config())
        Env(store).killedInTheWrite().shouldBeInstanceOf<AutoBackupOutcome.Failed>()
        val file = finals.single()
        folder.failDeleteIf = { it == file.name }
        folder.hiddenFromListing = { it.id == file.id }
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.names().contains(BackupFileNames.marker(now)) shouldBe true
        store.unfinished().map { it.name } shouldBe listOf(now)

        folder.failDeleteIf = { false }
        folder.hiddenFromListing = { false }
        laterRun()
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.names().none { it == now || it.endsWith(".incomplete") } shouldBe true
        store.unfinished() shouldBe emptyList()
    }

    @Test
    fun `a marker whose file may exist stays, and so does a file the listing then shows under its name`() {
        val store = FakeAutoBackupStore(config())
        val marker = folder.put(BackupFileNames.marker(now), ByteArray(0))
        store.saveUnfinished(UnfinishedBackup(now, markerId = marker.id, fileMayExist = true))

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.entries.containsKey(marker.id) shouldBe true // nothing in the listing proves there is no file

        // The listing has caught up and shows a file with that name. It may be a valid backup (a name clash), and its
        // id is not the journal's: it is not deleted.
        val file = folder.put(now)
        laterRun()
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(marker.id) shouldBe true
        folder.entries.containsKey(file.id) shouldBe true
        store.unfinished().single().name shouldBe now
    }

    @Test
    fun `a marker whose file was never made is removed`() {
        val store = FakeAutoBackupStore(config())
        val marker = folder.put(BackupFileNames.marker(now), ByteArray(0))
        store.saveUnfinished(UnfinishedBackup(now, markerId = marker.id, fileMayExist = false))

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(marker.id) shouldBe false
        store.unfinished() shouldBe emptyList()
    }

    @Test
    fun `a file is never deleted because it has the name of an unfinished one`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config(keep = 2))
        val older = folder.put(name("20261201-000000"))
        // A valid backup with the name this run will pick, that a cached listing doesn't show yet.
        val clash = folder.put(now, ByteArray(500))
        folder.hiddenFromListing = { it.id == clash.id }
        folder.diesInCreate = { it.contains(" (1)").not() && it == now }
        val dying = Env(store)
        thread(isDaemon = true) { runBlocking { dying.runner.run() } }
        folder.diedInCreate.await(20, TimeUnit.SECONDS) shouldBe true
        val renamed = folder.entries.values.single { it.name.contains("(1)") && !it.name.endsWith(".incomplete") }
        folder.diesInCreate = { false }
        folder.hiddenFromListing = { false } // the listing has caught up: both files are shown
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        // Neither is deleted (a name is not ownership, and the id of ours is unknown), the marker stays, and neither
        // is counted: counted, they would push the older good backup out.
        folder.entries.containsKey(clash.id) shouldBe true
        folder.entries.containsKey(renamed.id) shouldBe true
        folder.names().contains(BackupFileNames.marker(now)) shouldBe true
        folder.entries.containsKey(older.id) shouldBe true
        store.unfinished().single().fileMayExist shouldBe true
    }

    @Test
    fun `a file next to a marker is kept out of retention under its own name and under the provider's (1)`() {
        fun file(id: String, name: String) = BackupFolderFile(id, name, 0L, 10L)
        val newest = file("new", name("20261214-103000"))
        val files = listOf(
            file("a", name("20261201-000000")),
            file("b", name("20261202-000000")),
            file("x", name("20261203-000000", "zip")),
            file("x1", "FernWalletAuto_20261203-000000 (1).zip"),
            file("m", BackupFileNames.marker(name("20261203-000000"))),
            newest,
        )

        BackupFileNames.obsolete(files, newest, keep = 2).map { it.id } shouldBe listOf("a")
        BackupFileNames.obsolete(files, newest, keep = 1).map { it.id } shouldBe listOf("a", "b")
    }

    // endregion

    // region documents are followed by id, not name

    @Test
    fun `a file the provider renamed is removed by id and never counted`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config(keep = 2))
        val old = folder.put(name("20261201-000000"))
        // A backup with the name the run will pick that a stale listing doesn't show: the provider renames the new one.
        val clash = folder.put(now)
        folder.hiddenFromListing = { it.id == clash.id }
        folder.failDeleteIf = { it.contains("(1)") } // the cleanup of the renamed file fails, as in a killed process
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Failed>()
        val renamed = folder.entries.values.single { it.name.contains("(1)") && !it.name.endsWith(".incomplete") }
        folder.hiddenFromListing = { false }
        folder.failDeleteIf = { it == renamed.name }
        laterRun()

        // Names don't pair "(1).zip" with the marker, and deleting it fails: only the journal says it isn't a backup.
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(old.id) shouldBe true
        folder.entries.containsKey(clash.id) shouldBe true
        folder.entries.containsKey(renamed.id) shouldBe true // can't be deleted yet, and was never counted

        folder.failDeleteIf = { false }
        laterRun()
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.entries.containsKey(renamed.id) shouldBe false
    }

    @Test
    fun `an unfinished file known only to the journal is not counted when the listing lacks its marker`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config(keep = 2))
        val old = folder.put(name("20261201-000000"))
        Env(store).killedInTheWrite().shouldBeInstanceOf<AutoBackupOutcome.Failed>()
        val unfinished = finals.single { it.id != old.id }
        val marker = folder.entries.values.single { it.name.endsWith(".incomplete") }
        folder.failDeleteIf = { it == unfinished.name }
        folder.hiddenFromListing = { it.id == marker.id } // the stale listing: a file with no marker next to it
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        // Counted, it would have been the newest of the others and the older good backup would have been deleted.
        folder.entries.containsKey(old.id) shouldBe true
        folder.entries.containsKey(unfinished.id) shouldBe true
    }

    @Test
    fun `a failed lookup keeps everything for the next run`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config())
        Env(store).killedInTheWrite().shouldBeInstanceOf<AutoBackupOutcome.Failed>()
        val before = folder.names()
        folder.failFind = IOException("provider busy")
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.names().containsAll(before) shouldBe true
        store.unfinished().size shouldBe 1

        folder.failFind = null
        laterRun()
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.names().none { it == now || it.endsWith(".incomplete") } shouldBe true
        store.unfinished() shouldBe emptyList()
    }

    @Test
    fun `a file the provider made and then couldn't name is removed by id even if the listing hides it`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config())
        folder.createThenFail = { if (it == now) BackupFolderCleanupException() else null }
        val env = Env(store)

        env.run().shouldBeInstanceOf<AutoBackupOutcome.Failed>()

        val made = finals.single()
        store.unfinished().single().fileId shouldBe made.id
        folder.createThenFail = { null }
        folder.hiddenFromListing = { it.id == made.id }
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(made.id) shouldBe false
        folder.names().none { it.endsWith(".incomplete") } shouldBe true
    }

    @Test
    fun `a published file is not taken for an unfinished one when the process dies before it forgets it`() {
        val store = FakeAutoBackupStore(config())
        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        val published = finals.single()
        // The rename happened; the journal still has its `.part`.
        store.saveUnfinished(UnfinishedBackup(BackupFileNames.partial(published.name), fileId = published.id))
        laterRun()

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(published.id) shouldBe true
        store.unfinished() shouldBe emptyList()
    }

    @Test
    fun `a marker the provider renamed is removed by id and no file is made`() {
        folder.supportsRename = false
        val store = FakeAutoBackupStore(config())
        folder.put(BackupFileNames.marker(now), ByteArray(0)) // hidden: the run takes the same name
        folder.hiddenFromListing = { BackupFileNames.isMarker(it.name) && !it.name.contains("(1)") }

        Env(store).run().shouldBeInstanceOf<AutoBackupOutcome.Failed>()

        folder.created.contains(now) shouldBe false
        folder.names().none { it.contains("(1)") } shouldBe true
        store.unfinished() shouldBe emptyList()
    }

    // endregion

    // region no plain file is being written when encryption is acknowledged

    private fun Env.runInThread(): Pair<Thread, () -> AutoBackupOutcome?> {
        var outcome: AutoBackupOutcome? = null
        val t = thread { outcome = runBlocking { runner.run() } }
        return t to { outcome }
    }

    @Test
    fun `encryption isn't turned on while a plain backup is being written, and nothing changed says so`() {
        val env = Env()
        val inside = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        folder.beforeWrite = {
            inside.countDown()
            letGo.await(20, TimeUnit.SECONDS)
        }
        val (run, outcome) = env.runInThread()
        inside.await(20, TimeUnit.SECONDS) shouldBe true

        env.controller.enableEncryption(GoodPassword.copyOf()) shouldBe AutoBackupError.BACKUP_RUNNING

        env.store.config().encrypted shouldBe false
        vault.hasCredential() shouldBe false
        letGo.countDown()
        run.join(20_000)
        outcome().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        // The plain file was complete before encryption was acknowledged. After it, nothing plain is made.
        BackupCrypto.isEncrypted(finals.single().bytes) shouldBe false
        env.controller.enableEncryption(GoodPassword.copyOf()) shouldBe null
        folder.created.clear()
        laterRun()
        env.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.created.none { it.contains(".zip") } shouldBe true
        BackupCrypto.isEncrypted(finals.single { it.name.endsWith(".fernbak") }.bytes) shouldBe true
    }

    @Test
    fun `encryption is acknowledged only after the plain backup that was being written is complete`() {
        val env = Env()
        env.controller.plainWriteWaitMillis = 20_000
        val inside = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        folder.beforeWrite = {
            inside.countDown()
            letGo.await(20, TimeUnit.SECONDS)
        }
        val (run, _) = env.runInThread()
        inside.await(20, TimeUnit.SECONDS) shouldBe true
        var acknowledged: AutoBackupError? = AutoBackupError.NOT_CHANGED
        var filesAtAck = -1
        val enable = thread {
            acknowledged = env.controller.enableEncryption(GoodPassword.copyOf())
            filesAtAck = finals.size
        }
        Thread.sleep(300)
        env.store.config().encrypted shouldBe false // still waiting

        letGo.countDown()
        run.join(20_000)
        enable.join(20_000)

        acknowledged shouldBe null
        filesAtAck shouldBe 1 // the plain file was published first; nothing plain was left in flight
        env.store.config().encrypted shouldBe true
    }

    @Test
    fun `a plain backup can't start while encryption is being turned on`() {
        val inside = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        val slowVault = object : BackupCredentialVault by vault {
            override fun wrap(password: CharArray): String {
                inside.countDown()
                letGo.await(20, TimeUnit.SECONDS)
                return vault.wrap(password)
            }
        }
        val env = Env(credentials = slowVault)
        // The run has read plain settings and built its backup; it is about to write when encryption starts to be
        // turned on.
        val built = CountDownLatch(1)
        val go = CountDownLatch(1)
        env.store.afterRevisionRead = {
            if (it == 2) {
                built.countDown()
                go.await(20, TimeUnit.SECONDS)
            }
        }
        val (run, outcome) = env.runInThread()
        built.await(20, TimeUnit.SECONDS) shouldBe true
        val enable = thread { env.controller.enableEncryption(GoodPassword.copyOf()) }
        inside.await(20, TimeUnit.SECONDS) shouldBe true

        go.countDown()
        run.join(20_000)

        outcome() shouldBe AutoBackupOutcome.Skipped
        folder.created shouldBe emptyList()
        letGo.countDown()
        enable.join(20_000)
        env.store.afterRevisionRead = {}
        env.store.config().encrypted shouldBe true
        laterRun()
        env.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.created.none { it.contains(".zip") } shouldBe true
    }

    @Test
    fun `plain leftovers of a killed run are removed before any encrypted backup is published`() {
        val store = FakeAutoBackupStore(config())
        Env(store).killedInTheWrite(cutAfter = 100).shouldBeInstanceOf<AutoBackupOutcome.Failed>()
        val leftover = folder.entries.values.single()
        (leftover.bytes.size > 0 && leftover.bytes[0] == 'P'.code.toByte()) shouldBe true // plain ZIP bytes
        val env = Env(store)

        env.controller.enableEncryption(GoodPassword.copyOf()) shouldBe null
        laterRun()
        env.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(leftover.id) shouldBe false
        folder.entries.values.all { BackupCrypto.isEncrypted(it.bytes) } shouldBe true
        store.unfinished() shouldBe emptyList()
    }

    // endregion
}
