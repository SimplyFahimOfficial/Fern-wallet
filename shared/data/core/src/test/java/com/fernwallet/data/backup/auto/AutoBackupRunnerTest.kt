package com.fernwallet.data.backup.auto

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.Wallet
import com.fernwallet.data.backup.contentsOf
import com.fernwallet.data.backup.pngOf
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * NEW-01: what a scheduled run leaves in the folder, whatever goes wrong. The wallet, the backup code and the
 * folder rules are real; the folder, the store, the clock and the Keystore are in memory.
 */
class AutoBackupRunnerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    // A deadlock fails the test instead of hanging the build.
    @get:Rule
    val timeout: Timeout = Timeout(60, TimeUnit.SECONDS)

    private val folder = FakeBackupFolder()
    private val time = FakeTime()
    private val vault = FakeVault()

    private fun config(encrypted: Boolean = false, keep: Int = 3, enabled: Boolean = true) = AutoBackupConfig(
        enabled = enabled,
        folderUri = "content://tree/backups",
        folderName = "Backups",
        keep = keep,
        encrypted = encrypted,
    )

    private class Setup(val wallet: Wallet, val store: FakeAutoBackupStore, val runner: AutoBackupRunner)

    private fun setup(config: AutoBackupConfig = config()): Setup {
        val wallet = Wallet(tempFolder.newFolder())
        runBlocking { wallet.seed() }
        val store = FakeAutoBackupStore(config)
        vault.store = store
        val runner = AutoBackupRunner(
            wallet.useCase,
            store,
            vault,
            FakeFolders(folder),
            time,
            PlainWriteGate(),
        ).apply { waitForWalletMillis = 200 }
        return Setup(wallet, store, runner)
    }

    private suspend fun Wallet.seed() {
        val logo = media.add("logo.png", pngOf())
        val bank = AccountEntity(name = "Bank", currency = "EUR", color = 1, customLogoPath = logo)
        accounts.save(bank)
        transactions.save(
            TransactionEntity(
                accountId = bank.id,
                type = TransactionType.EXPENSE,
                amount = 12.5,
                title = "Lunch ☕",
                dateTime = Instant.EPOCH
            )
        )
    }

    private val complete get() = folder.entries.values.filter { BackupFileNames.isComplete(it.name) }
    private fun backupName(at: String, ext: String = "zip") = "FernWalletAuto_$at.$ext"

    // region a good run

    @Test
    fun `a run writes a complete backup that restores, and records it`() = runBlocking<Unit> {
        val s = setup()

        val outcome = s.runner.run()

        outcome.shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.names() shouldBe listOf(backupName("20261214-103000"))
        folder.names().none { it.endsWith(".part") } shouldBe true
        val restored = Wallet(tempFolder.newFolder())
        restored.import(complete.single().bytes).failure shouldBe null
        restored.accounts.findAll().map { it.name } shouldBe listOf("Bank")
        contentsOf(complete.single().bytes).media.size shouldBe 1
        s.store.status().lastSuccessAt shouldBe time.now.toEpochMilli()
        s.store.status().lastFailure shouldBe null
        s.store.status().lastFileName shouldBe backupName("20261214-103000")
    }

    @Test
    fun `an encrypted run writes only an encrypted file and restores with the password`() = runBlocking<Unit> {
        vault.save(GoodPassword)
        val s = setup(config(encrypted = true))

        val outcome = s.runner.run()

        outcome.shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        folder.names() shouldBe listOf(backupName("20261214-103000", "fernbak"))
        val bytes = complete.single().bytes
        BackupCrypto.isEncrypted(bytes) shouldBe true
        String(bytes, Charsets.ISO_8859_1).contains("Lunch") shouldBe false
        val restored = Wallet(tempFolder.newFolder())
        restored.import(bytes, GoodPassword).failure shouldBe null
        restored.transactions.findAll().size shouldBe 1
    }

    @Test
    fun `a run with the feature off or no folder does nothing`() = runBlocking<Unit> {
        setup(config(enabled = false)).runner.run() shouldBe AutoBackupOutcome.Skipped
        setup(AutoBackupConfig(enabled = true, folderUri = null)).runner.run() shouldBe AutoBackupOutcome.Skipped

        folder.entries.size shouldBe 0
    }

    // endregion

    // region no silent fallback to plain text

    @Test
    fun `an unreadable password fails the run and writes nothing, not even a plain file`() = runBlocking<Unit> {
        folder.put(backupName("20261201-000000", "fernbak"))
        val s = setup(config(encrypted = true))
        vault.unreadable = true

        val outcome = s.runner.run()

        outcome shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.CREDENTIALS_UNAVAILABLE, retry = false)
        folder.names() shouldBe listOf(backupName("20261201-000000", "fernbak"))
        s.store.status().lastFailure shouldBe AutoBackupFailure.CREDENTIALS_UNAVAILABLE
    }

    @Test
    fun `encryption on and no password saved at all also writes nothing`() = runBlocking<Unit> {
        val s = setup(config(encrypted = true))

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.CREDENTIALS_UNAVAILABLE, retry = false)

        folder.entries.size shouldBe 0
    }

    // endregion

    // region failures keep the last good backup

    @Test
    fun `a revoked permission is reported and nothing is touched`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.accessible = false

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.PERMISSION_REVOKED, retry = false)

        folder.entries.keys shouldBe setOf(old.id)
        s.store.status().lastFailure shouldBe AutoBackupFailure.PERMISSION_REVOKED
    }

    @Test
    fun `a permission revoked during the run is reported the same`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.beforeWrite = {
            folder.accessible = false
            throw BackupFolderUnavailableException()
        }

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.PERMISSION_REVOKED, retry = false)

        folder.accessible = true
        folder.entries.keys shouldBe setOf(old.id) // the unfinished file is gone as far as the folder allowed
    }

    @Test
    fun `a full folder is reported, the unfinished file removed and older backups kept`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.beforeWrite = { throw IOException("write failed: ENOSPC (No space left on device)") }

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.STORAGE_FULL, retry = false)

        folder.entries.keys shouldBe setOf(old.id)
        s.store.status().lastFailure shouldBe AutoBackupFailure.STORAGE_FULL
    }

    @Test
    fun `a write cut short removes the file, keeps the old backups and the next run is fine`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.cutWriteAfter = 100

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.WRITE_FAILED, retry = true)
        folder.entries.keys shouldBe setOf(old.id)

        folder.cutWriteAfter = null
        time.now = time.now.plusSeconds(60)
        s.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        complete.size shouldBe 1 // keep = 1 and the new one is verified: now the old one goes
    }

    @Test
    fun `a file that reads back differently fails, and keep 1 spares the only good backup`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.corruptReads = { it.copyOf().also { b -> b[b.size / 2] = (b[b.size / 2].toInt() xor 1).toByte() } }

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.VERIFICATION_FAILED, retry = true)

        folder.entries.keys shouldBe setOf(old.id)
        folder.names() shouldBe listOf(backupName("20261201-000000"))
    }

    @Test
    fun `a file that is not the backup that was made is caught even if the bytes look plausible`() = runBlocking<Unit> {
        val s = setup()
        // Truncated by the provider after "success": same prefix, fewer bytes.
        folder.corruptReads = { it.copyOf(it.size - 3) }

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.VERIFICATION_FAILED, retry = true)

        folder.entries.size shouldBe 0
    }

    @Test
    fun `an encrypted file is verified by decrypting it`() = runBlocking<Unit> {
        vault.save(GoodPassword)
        val s = setup(config(encrypted = true))
        folder.corruptReads = { it.copyOf().also { b -> b[b.size - 1] = (b[b.size - 1].toInt() xor 1).toByte() } }

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.VERIFICATION_FAILED, retry = true)

        folder.entries.size shouldBe 0
    }

    @Test
    fun `a file left by a killed process is removed by the next run and was never a backup`() = runBlocking<Unit> {
        val partName = backupName("20261213-000000") + ".part"
        val killed = folder.put(partName, ByteArray(50))
        val good = folder.put(backupName("20261212-000000"))
        val s = setup()
        // What the killed run wrote to its journal before it made the file: the id says the file is ours.
        s.store.saveUnfinished(UnfinishedBackup(partName, fileId = killed.id))

        s.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.entries.containsKey(killed.id) shouldBe false
        folder.entries.containsKey(good.id) shouldBe true
        complete.size shouldBe 2
    }

    @Test
    fun `cancellation removes the unfinished file, keeps the rest and is not a failure`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.beforeWrite = { throw CancellationException("stopped by WorkManager") }

        shouldThrow<CancellationException> { s.runner.run() }

        folder.entries.keys shouldBe setOf(old.id)
        s.store.status().lastFailure shouldBe null
        // The run didn't stay locked: the next one goes through.
        folder.beforeWrite = {}
        s.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
    }

    // endregion

    // region retention

    @Test
    fun `retention keeps the newest, deletes only our own old backups, in time order`() = runBlocking<Unit> {
        val mine = listOf("20261101-000000", "20261105-000000", "20261110-000000", "20261120-000000", "20261201-000000")
        // Modification times in the opposite order: names decide, a touched file isn't "newer".
        mine.forEachIndexed { i, at -> folder.put(backupName(at), modified = 100L - i) }
        val theirs = listOf("holiday.zip", "FernWalletAuto_notes.txt", "FernWalletAuto_20261101-000000.zip.bak")
            .map { folder.put(it).id }
        val s = setup(config(keep = 3))

        s.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        complete.map { it.name } shouldContainExactlyInAnyOrder listOf(
            backupName("20261214-103000"), backupName("20261201-000000"), backupName("20261120-000000"),
        )
        theirs.all { folder.entries.containsKey(it) } shouldBe true
    }

    @Test
    fun `a backup that can't be deleted stays and the run still succeeds`() = runBlocking<Unit> {
        folder.put(backupName("20261101-000000"))
        folder.put(backupName("20261102-000000"))
        val s = setup(config(keep = 1))
        folder.failDelete = true

        val outcome = s.runner.run()

        outcome.shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        (outcome as AutoBackupOutcome.Succeeded).deleted shouldBe 0
        complete.size shouldBe 3
    }

    @Test
    fun `the plan never lists the newest file and always keeps at least one`() {
        val files = listOf("20261101-000000", "20261102-000000", "20261103-000000").mapIndexed { i, at ->
            BackupFolderFile("id$i", backupName(at), 0, 1)
        }
        val newest = BackupFolderFile("new", backupName("20261201-000000"), 0, 1)

        BackupFileNames.obsolete(files + newest, newest, keep = 0).map { it.id } shouldBe listOf("id0", "id1", "id2")
        BackupFileNames.obsolete(files + newest, newest, keep = 2).map { it.id } shouldBe listOf("id0", "id1")
        BackupFileNames.obsolete(files + newest, newest, keep = 100) shouldBe emptyList()
    }

    @Test
    fun `names round trip through time, and look-alikes are not backups`() {
        val at = Instant.parse("2026-12-14T10:30:00Z")
        val name = BackupFileNames.complete(at, encrypted = false)

        BackupFileNames.timeOf(name) shouldBe at
        BackupFileNames.isComplete(name) shouldBe true
        BackupFileNames.isComplete("$name.part") shouldBe false
        BackupFileNames.isPartial("$name.part") shouldBe true
        listOf(
            "FernWalletAuto_.zip",
            "FernWalletAuto_20261214-103000",
            "xFernWalletAuto_20261214-103000.zip",
            "FernWalletBackup_x.zip"
        )
            .forEach { BackupFileNames.isComplete(it) shouldBe false }
    }

    // endregion

    // region folder without rename

    @Test
    fun `a provider that can't rename gets the final file written and verified`() = runBlocking<Unit> {
        folder.supportsRename = false
        val s = setup()

        s.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.names() shouldBe listOf(backupName("20261214-103000"))
    }

    // endregion

    // region wallet changes during a run

    @Test
    fun `a restore holding the wallet makes the run wait, then fail as busy and be retried`() = runBlocking<Unit> {
        val s = setup()
        val release = CompletableDeferred<Unit>()
        val holding = CompletableDeferred<Unit>()
        val restore = launch(Dispatchers.IO) {
            s.wallet.useCase.withStableWallet(s.wallet.useCase.importToken(), 1_000) {
                holding.complete(Unit)
                release.await()
            }
        }
        holding.await()

        s.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.WALLET_BUSY, retry = true)
        folder.entries.size shouldBe 0

        release.complete(Unit)
        restore.join()
        s.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
    }

    @Test
    fun `Delete all data during the write leaves no pre-wipe file and keeps older backups`() = runBlocking<Unit> {
        val old = folder.put(backupName("20261201-000000"))
        val s = setup(config(keep = 1))
        folder.beforeWrite = { runBlocking { s.wallet.useCase.deleteAllData { } } }

        s.runner.run() shouldBe AutoBackupOutcome.Skipped

        // The wiped wallet's backup was never made final, and nothing was pruned.
        folder.entries.keys shouldBe setOf(old.id)
    }

    @Test
    fun `an unfinished wipe stops the run before anything is read`() = runBlocking<Unit> {
        val s = setup()
        File(tempFolder.root.listFiles()!!.first(), "wipe-pending").writeText("x")

        s.runner.run() shouldBe AutoBackupOutcome.Skipped

        folder.entries.size shouldBe 0
    }

    @Test
    fun `only one run at a time`() = runBlocking<Unit> {
        val s = setup()
        val inWrite = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        folder.beforeWrite = {
            inWrite.countDown()
            letGo.await(10, TimeUnit.SECONDS)
        }

        val first = async(Dispatchers.IO) { s.runner.run() }
        inWrite.await(10, TimeUnit.SECONDS) shouldBe true

        s.runner.run() shouldBe AutoBackupOutcome.AlreadyRunning
        letGo.countDown()
        first.await().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
    }

    // endregion

    @Test
    fun `nothing the backup holds reaches the failure record`() = runBlocking<Unit> {
        val s = setup()
        folder.beforeWrite = { throw IOException("Lunch ☕ Bank 12.5") }

        s.runner.run()

        // The status is an enum and times; it has no room for a message.
        s.store.status().lastFailure shouldNotBe null
        s.store.status().lastFileName shouldBe null
    }
}
