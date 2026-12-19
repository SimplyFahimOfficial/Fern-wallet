package com.fernwallet.data.backup.auto

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.BackupTooLargeException
import com.fernwallet.data.backup.ImportFailure
import com.fernwallet.data.backup.Wallet
import com.fernwallet.data.backup.pngClaiming
import com.fernwallet.data.backup.pngOf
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
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.coroutines.cancellation.CancellationException

/**
 * NEW-01 under pressure: settings changing while a backup is made, files left half done, and what retention may delete.
 * The settings, the runner and the controller share one store, as in the app.
 */
class AutoBackupSafetyTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val timeout: Timeout = Timeout(120, TimeUnit.SECONDS)

    private val folder = FakeBackupFolder()
    private val time = FakeTime()
    private val vault = FakeVault()
    private fun laterRun() {
        time.now = time.now.plusSeconds(120)
    }

    private val newPassword = "a different password entirely".toCharArray()

    private inner class Env(config: AutoBackupConfig = baseConfig()) {
        val wallet = Wallet(tempFolder.newFolder()).also { runBlocking { it.seed() } }
        val store = FakeAutoBackupStore(config).also { vault.store = it }
        val folders = FakeFolders(folder)
        val gate = PlainWriteGate()
        val controller = AutoBackupController(store, vault, folders, mockk(relaxed = true), time, gate)
            .apply { plainWriteWaitMillis = 300 }
        val runner = AutoBackupRunner(wallet.useCase, store, vault, folders, time, gate)
            .apply { waitForWalletMillis = 200 }
    }

    private fun baseConfig(encrypted: Boolean = false, keep: Int = 3) =
        AutoBackupConfig(
            enabled = true,
            folderUri = "content://tree/b",
            folderName = "B",
            keep = keep,
            encrypted = encrypted
        )

    private suspend fun Wallet.seed() {
        val bank =
            AccountEntity(name = "Bank", currency = "EUR", color = 1, customLogoPath = media.add("logo.png", pngOf()))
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
    private val finals get() = folder.entries.values.filter { BackupFileNames.isComplete(it.name) }

    // region settings change while a backup is being made

    @Test
    fun `a change made while another is half done waits for it, so neither undoes the other`() {
        val env = Env()
        val inside = CountDownLatch(1)
        val letGo = CountDownLatch(1)
        val first = thread {
            env.store.update {
                inside.countDown()
                letGo.await(10, TimeUnit.SECONDS)
                it.copy(keep = 10) // computed from the settings it read before the password was set
            }
        }
        inside.await(10, TimeUnit.SECONDS) shouldBe true

        val second = thread { env.controller.enableEncryption(GoodPassword.copyOf()) }
        Thread.sleep(200) // the password change is waiting for the first change, not overtaking it
        env.store.config().encrypted shouldBe false
        letGo.countDown()
        first.join(10_000)
        second.join(10_000)

        env.store.config().keep shouldBe 10
        env.store.config().encrypted shouldBe true
    }

    @Test
    fun `retention and schedule changes racing a password change never turn encryption off`() {
        repeat(30) {
            val env = Env()
            val keepers = List(3) { n ->
                thread {
                    repeat(50) { i ->
                        env.controller.setKeep(3 + (i + n) % 10)
                        env.controller.setInterval(
                            if (i % 2 == 0) AutoBackupInterval.DAILY else AutoBackupInterval.WEEKLY
                        )
                    }
                }
            }
            val encrypt = thread { env.controller.enableEncryption(GoodPassword.copyOf()) }
            (keepers + encrypt).forEach { it.join(20_000) }

            env.store.config().encrypted shouldBe true
        }
    }

    @Test
    fun `changing the password during a backup publishes one only the new password opens`() = runBlocking<Unit> {
        vault.save(GoodPassword)
        val env = Env(baseConfig(encrypted = true))
        var done = false
        folder.beforeWrite = {
            if (!done) {
                done = true
                env.controller.enableEncryption(newPassword.copyOf()) shouldBe null
            }
        }

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        val bytes = finals.single().bytes
        val restored = Wallet(tempFolder.newFolder())
        restored.import(bytes, GoodPassword).failure shouldBe ImportFailure.WRONG_PASSWORD_OR_CORRUPTED
        restored.import(bytes, newPassword).failure shouldBe null
    }

    @Test
    fun `turning encryption off during an encrypted backup publishes only a plain one`() = runBlocking<Unit> {
        vault.save(GoodPassword)
        val env = Env(baseConfig(encrypted = true))
        var done = false
        folder.beforeWrite = {
            if (!done) {
                done = true
                env.controller.disableEncryption()
            }
        }

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.names().none { it.endsWith(".fernbak") } shouldBe true
        BackupCrypto.isEncrypted(finals.single().bytes) shouldBe false
    }

    @Test
    fun `turning scheduled backups off during a backup publishes nothing and leaves nothing`() = runBlocking<Unit> {
        val env = Env()
        val old = folder.put(name("20261201-000000"))
        folder.beforeWrite = { env.controller.setEnabled(false) }

        env.runner.run() shouldBe AutoBackupOutcome.Skipped

        folder.entries.keys shouldBe setOf(old.id)
    }

    @Test
    fun `settings that keep changing leave nothing unpublished in the folder`() = runBlocking<Unit> {
        val env = Env()
        val old = folder.put(name("20261201-000000"))
        var n = 3
        folder.beforeWrite = { env.controller.setKeep(n++) } // every attempt is superseded

        env.runner.run() shouldBe AutoBackupOutcome.Skipped

        folder.entries.keys shouldBe setOf(old.id)
    }

    // endregion

    // region files that are not finished

    @Test
    fun `an unfinished file of a provider without rename never takes the place of a good backup`() = runBlocking<Unit> {
        val env = Env(baseConfig(keep = 2))
        val older = folder.put(name("20261201-000000"))
        val good = folder.put(name("20261202-000000"))
        // A crash during the write: the marker is there, and the file is cut short.
        folder.put(name("20261203-000000"), ByteArray(40))
        folder.put(BackupFileNames.marker(name("20261203-000000")), ByteArray(0))

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        // The new backup and the newest good one. Nothing proves the cut file is ours, so it stays with its marker (a
        // name is not ownership), but it is not counted: the older good backup is the one retention deletes.
        finals.map { it.name }.sorted() shouldBe
            listOf(good.name, name("20261203-000000"), name("20261214-103000")).sorted()
        (older.id in folder.entries) shouldBe false
        folder.names().contains(BackupFileNames.marker(name("20261203-000000"))) shouldBe true
    }

    @Test
    fun `a part file nobody journaled and a marker without a listed file are left alone`() =
        runBlocking<Unit> {
            val env = Env()
            val marker = BackupFileNames.marker(name("20261203-000000"))
            folder.put(marker, ByteArray(0))
            folder.put(BackupFileNames.partial(name("20261204-000000")), ByteArray(9))

            env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

            // The marker's file may exist and only be missing from a cached listing, and a `.part` nobody journaled
            // may be another device's run: neither is ours to delete.
            val part = BackupFileNames.partial(name("20261204-000000"))
            folder.names() shouldBe listOf(marker, part, name("20261214-103000")).sorted()
        }

    @Test
    fun `without rename a write cut short leaves no file or marker, and the old backups stay`() = runBlocking<Unit> {
        folder.supportsRename = false
        val env = Env(baseConfig(keep = 1))
        val old = folder.put(name("20261201-000000"))
        folder.cutWriteAfter = 100

        env.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.WRITE_FAILED, retry = true)

        folder.entries.keys shouldBe setOf(old.id)
    }

    @Test
    fun `without rename the marker's deletion publishes the file, then older ones are pruned`() = runBlocking<Unit> {
        folder.supportsRename = false
        val env = Env(baseConfig(keep = 1))
        folder.put(name("20261201-000000"))

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        folder.names() shouldBe listOf(name("20261214-103000"))
    }

    @Test
    fun `without rename an undeletable marker leaves it unpublished, the next run removes it`() = runBlocking<Unit> {
        folder.supportsRename = false
        val env = Env(baseConfig(keep = 1))
        val old = folder.put(name("20261201-000000"))
        folder.failDeleteIf = { it.endsWith(".incomplete") }

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Failed>()

        // The file that was written is gone (only the marker couldn't be deleted); the old backup is untouched.
        finals.map { it.id } shouldBe listOf(old.id)
        BackupFileNames.leftovers(folder.list()).size shouldBe 1

        folder.failDeleteIf = { false }
        time.now = time.now.plusSeconds(120)
        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        finals.size shouldBe 1
        folder.names().none { it.endsWith(".incomplete") } shouldBe true
    }

    @Test
    fun `without rename a file that can't be deleted keeps its marker, and is never counted as a backup`() =
        runBlocking<Unit> {
            folder.supportsRename = false
            val env = Env(baseConfig(keep = 2))
            val old = folder.put(name("20261201-000000"))
            val stuck = name("20261214-103000")
            folder.cutWriteAfter = 100
            folder.failDeleteIf = { it == stuck }

            env.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.WRITE_FAILED, retry = true)

            // The file stays, and so does the marker that says it is not a backup.
            val expected = listOf(name("20261201-000000"), stuck, BackupFileNames.marker(stuck))
            folder.names() shouldBe expected.sorted()

            // A later run can't delete it either: the marker stays, and retention doesn't count the file.
            folder.cutWriteAfter = null
            time.now = time.now.plusSeconds(120)
            env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

            folder.names().contains(BackupFileNames.marker(stuck)) shouldBe true
            folder.entries.containsKey(old.id) shouldBe true // keep = 2: the new one and this one

            // Once the provider lets it go, the file and then its marker are removed.
            folder.failDeleteIf = { false }
            time.now = time.now.plusSeconds(120)
            env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
            folder.names().none { it == stuck || it.endsWith(".incomplete") } shouldBe true
        }

    @Test
    fun `without rename a renamed marker fails the run before the file is made`() = runBlocking<Unit> {
        folder.supportsRename = false
        val env = Env(baseConfig(keep = 1))
        val old = folder.put(name("20261201-000000"))
        // A marker that can't be deleted and has the name the new one would get: the provider adds " (1)".
        val stale = BackupFileNames.marker(name("20261214-103000"))
        folder.put(stale, ByteArray(0))
        folder.failDeleteIf = { it.endsWith(".incomplete") }

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Failed>()

        folder.names().none { it == name("20261214-103000") } shouldBe true
        folder.entries.containsKey(old.id) shouldBe true
    }

    @Test
    fun `without rename a file the provider made and couldn't undo keeps its marker until it can be removed`() =
        runBlocking<Unit> {
            folder.supportsRename = false
            val env = Env(baseConfig(keep = 2))
            val old = folder.put(name("20261201-000000"))
            val made = name("20261214-103000")
            folder.createThenFail = { if (it == made) BackupFolderCleanupException() else null }

            env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Failed>()

            // The file exists and so does its marker: it is not a backup, and retention can't count it.
            folder.names() shouldBe listOf(name("20261201-000000"), made, BackupFileNames.marker(made)).sorted()

            folder.createThenFail = { null }
            time.now = time.now.plusSeconds(120)
            env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
            folder.names().none { it == made || it.endsWith(".incomplete") } shouldBe true
            folder.entries.containsKey(old.id) shouldBe true
        }

    @Test
    fun `a provider that says it renames and doesn't fails the run and leaves nothing`() = runBlocking<Unit> {
        folder.renameReturnsNull = true
        val env = Env(baseConfig(keep = 1))
        val old = folder.put(name("20261201-000000"))

        env.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.WRITE_FAILED, retry = true)

        folder.entries.keys shouldBe setOf(old.id)
    }

    @Test
    fun `cancelling a run without rename removes the file and the marker`() = runBlocking<Unit> {
        folder.supportsRename = false
        val env = Env()
        folder.beforeWrite = { throw CancellationException("stopped") }

        runCatching { env.runner.run() }.exceptionOrNull().shouldBeInstanceOf<CancellationException>()

        folder.entries.size shouldBe 0
    }

    // endregion

    // region the wallet lock is not held for provider work

    @Test
    fun `Delete all data is not held up by a slow write on a provider without rename`() = runBlocking<Unit> {
        folder.supportsRename = false
        val env = Env(baseConfig(keep = 1))
        val old = folder.put(name("20261201-000000"))
        // would wait for the lock if it were held
        folder.beforeWrite = { runBlocking { env.wallet.useCase.deleteAllData { } } }

        env.runner.run() shouldBe AutoBackupOutcome.Skipped

        folder.entries.keys shouldBe setOf(old.id)
    }

    // endregion

    // region size

    @Test
    fun `images past what a restore reads are left out, the run succeeds and the status says so`() = runBlocking<Unit> {
        val env = Env()
        val huge = pngClaiming(8, 8) + ByteArray(4_000_000)
        repeat(17) { i ->
            env.wallet.accounts.save(
                AccountEntity(name = "A$i", color = 0, customLogoPath = env.wallet.media.add("big$i.png", huge))
            )
        }

        env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()

        env.store.status().lastOmittedImages shouldBe 1 // 17 big ones and a small logo: 16 big ones and the logo fit
        val restored = Wallet(tempFolder.newFolder())
        restored.import(finals.single().bytes).failure shouldBe null
    }

    @Test
    fun `a backup larger than a restore reads is not written and is reported as too large`() = runBlocking<Unit> {
        val env = Env()
        val old = folder.put(name("20261201-000000"))
        val tooBig = Wallet(
            tempFolder.newFolder(),
            wrapPreferences = {
                object : com.fernwallet.data.backup.BackupPreferences by it {
                    override suspend fun read(): Map<String, String> = throw BackupTooLargeException(
                        "larger than a restore reads"
                    )
                }
            },
        )
        val runner = AutoBackupRunner(tooBig.useCase, env.store, vault, env.folders, time, PlainWriteGate())

        runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.TOO_LARGE, retry = false)

        folder.entries.keys shouldBe setOf(old.id)
        env.store.status().lastFailure shouldBe AutoBackupFailure.TOO_LARGE
    }

    // endregion

    @Test
    fun `a failed password write changes nothing`() {
        val env = Env()
        val failing = object : BackupCredentialVault by vault {
            override fun wrap(password: CharArray): String = throw java.security.GeneralSecurityException("keystore")
        }
        val controller =
            AutoBackupController(env.store, failing, env.folders, mockk(relaxed = true), time, PlainWriteGate())

        controller.enableEncryption(GoodPassword.copyOf()) shouldBe AutoBackupError.PASSWORD_NOT_SAVED

        env.store.config().encrypted shouldBe false
    }

    // region the encryption setting and the password are saved together, or not at all

    @Test
    fun `a failed write turns nothing on, neither the setting nor the password`() {
        val env = Env()
        env.store.failWrites = true

        env.controller.enableEncryption(GoodPassword.copyOf()) shouldBe AutoBackupError.PASSWORD_NOT_SAVED

        env.store.config().encrypted shouldBe false
        env.store.wrappedCredential() shouldBe null
        vault.hasCredential() shouldBe false
    }

    @Test
    fun `a failed write while changing the password keeps the old password working`() {
        val env = Env()
        env.controller.enableEncryption(GoodPassword.copyOf()) shouldBe null
        val saved = env.store.wrappedCredential()
        env.store.failWrites = true

        env.controller.enableEncryption(newPassword.copyOf()) shouldBe AutoBackupError.PASSWORD_NOT_SAVED

        env.store.config().encrypted shouldBe true
        env.store.wrappedCredential() shouldBe saved
        vault.load()!!.concatToString() shouldBe GoodPassword.concatToString()
    }

    @Test
    fun `a failed write while turning encryption off keeps it on, with its password`() {
        val env = Env()
        env.controller.enableEncryption(GoodPassword.copyOf()) shouldBe null
        env.store.failWrites = true

        runCatching { env.controller.disableEncryption() }.isFailure shouldBe true

        env.store.config().encrypted shouldBe true
        vault.load()!!.concatToString() shouldBe GoodPassword.concatToString()
    }

    @Test
    fun `a saved password with encryption off is a lost setting, and no plain backup is written for it`() =
        runBlocking<Unit> {
            val env = Env()
            env.store.saveWrappedCredential(vault.wrap(GoodPassword))

            env.runner.run() shouldBe AutoBackupOutcome.Failed(AutoBackupFailure.CREDENTIALS_UNAVAILABLE, retry = false)

            folder.created shouldBe emptyList()
            env.controller.disableEncryption() // the user's explicit choice; then plain files are what they asked for
            laterRun()
            env.runner.run().shouldBeInstanceOf<AutoBackupOutcome.Succeeded>()
        }

    // endregion

    @Test
    fun `a password outside the limits is refused by the controller before anything is saved`() {
        val env = Env()

        fun enable(length: Int) = env.controller.enableEncryption(CharArray(length) { 'x' })

        enable(BackupCrypto.MAX_PASSWORD_LENGTH + 1) shouldBe AutoBackupError.PASSWORD_TOO_LONG
        enable(BackupCrypto.MIN_PASSWORD_LENGTH - 1) shouldBe AutoBackupError.PASSWORD_TOO_SHORT
        enable(BackupCrypto.MAX_PASSWORD_LENGTH) shouldBe null

        env.store.config().encrypted shouldBe true
    }

    @Test
    fun `a folder the system won't keep access to is not saved as connected`() {
        val env = Env(AutoBackupConfig())
        env.folders.grantAccess = false

        env.controller.chooseFolder("content://tree/new") shouldBe AutoBackupError.FOLDER_ACCESS

        env.store.config() shouldBe AutoBackupConfig()
    }

    @Test
    fun `turning backups off keeps the folder permission so they can be turned on again`() {
        val env = Env()

        env.controller.setEnabled(false)

        env.store.config().enabled shouldBe false
        env.folders.released shouldBe emptySet()
        env.controller.setEnabled(true)
        env.store.config().enabled shouldBe true
    }
}
