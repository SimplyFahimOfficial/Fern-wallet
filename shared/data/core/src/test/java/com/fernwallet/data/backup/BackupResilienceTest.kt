package com.fernwallet.data.backup

import com.fernwallet.data.db.dao.write.WriteAccountDao
import com.fernwallet.data.db.entity.AccountEntity
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/**
 * What a backup leaves behind when it can't be finished: honest counts, no stray image files or half copies, an Undo
 * copy that survives a failed Undo, and no success reported for a file that can't be restored.
 */
class BackupResilienceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val logo = pngOf(16, 16)
    private val background = jpegOf(64, 32)

    private fun wallet(
        wrap: (BackupPreferences) -> BackupPreferences = { it },
        snapshotDir: File? = null,
        accountWriter: (com.fernwallet.data.db.dao.fake.FakeAccountDao) -> WriteAccountDao = { it },
    ): Wallet {
        val root = tempFolder.newFolder()
        return Wallet(
            root,
            wrapPreferences = wrap,
            snapshotDir = snapshotDir ?: File(root, "pre-restore"),
            accountWriter = accountWriter
        )
    }

    /** A wallet with a bank that has a logo and a background. */
    private suspend fun Wallet.seed() {
        accounts.save(
            AccountEntity(
                name = "Bank",
                color = 1,
                customLogoPath = media.add("logo.png", logo),
                backgroundImagePath = media.add("bg.jpg", background),
            )
        )
    }

    /** A target that already has a wallet, so a restore saves a copy for Undo. */
    private suspend fun Wallet.withOwnData(): Wallet = apply {
        accounts.save(AccountEntity(name = "Mine", color = 0))
        dataStore.putString("appearance_v1", "v1;preset=Mono")
    }

    // region honest counts

    @Test
    fun `an image that vanishes before it is written is not counted, and is said to be left out`() = runTest {
        val source = wallet().apply { seed() }
        source.media.afterLookup = { it.delete() } // found, then gone before it is read

        val out = java.io.ByteArrayOutputStream()
        val summary = source.useCase.createBackup(out)

        summary.mediaFiles shouldBe 0
        summary.mediaOmitted shouldBe 2
        contentsOf(out.toByteArray()).media.size shouldBe 0
        // What was left out is not a reason to refuse the file: it restores, without those images.
        val target = wallet()
        target.import(out.toByteArray()).failure shouldBe null
        target.accounts.findAll().single().customLogoPath shouldBe null
    }

    @Test
    fun `images past what a restore reads are left out of the export and the rest restores`() = runTest {
        val source = wallet()
        val huge = pngClaiming(8, 8) + ByteArray(4_000_000)
        repeat(17) { i ->
            source.accounts.save(
                AccountEntity(name = "A$i", color = 0, customLogoPath = source.media.add("l$i.png", huge))
            )
        }

        val out = java.io.ByteArrayOutputStream()
        val summary = source.useCase.createBackup(out)

        summary.mediaFiles shouldBe 16
        summary.mediaOmitted shouldBe 1
        val target = wallet()
        target.import(out.toByteArray()).failure shouldBe null
        target.accounts.findAll().count { it.customLogoPath != null } shouldBe 16
    }

    // endregion

    // region nothing left behind

    private suspend fun exportOfSeeded(): ByteArray = wallet().apply { seed() }.export()

    @Test
    fun `running out of memory while a later image is stored removes the earlier ones and the copy`() = runTest {
        val bytes = exportOfSeeded()
        val target = wallet().withOwnData()
        var stores = 0
        target.media.beforeStore = { if (++stores == 2) throw OutOfMemoryError() }

        target.import(bytes).failure shouldBe ImportFailure.TOO_LARGE

        target.media.files() shouldBe emptySet()
        target.snapshots.latest() shouldBe null
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
    }

    @Test
    fun `a cancelled restore removes the images stored so far and the copy`() = runTest {
        val bytes = exportOfSeeded()
        val target = wallet().withOwnData()
        var stores = 0
        target.media.beforeStore = { if (++stores == 2) throw CancellationException("cancelled") }

        shouldThrow<CancellationException> { target.import(bytes) }

        target.media.files() shouldBe emptySet()
        target.snapshots.latest() shouldBe null
    }

    @Test
    fun `running out of memory while the copy for Undo is built removes the images`() = runTest {
        val bytes = exportOfSeeded()
        val target = wallet(wrap = { real ->
            object : BackupPreferences by real {
                override suspend fun read(): Map<String, String> = throw OutOfMemoryError()
            }
        }).withOwnData()

        target.import(bytes).failure shouldBe ImportFailure.TOO_LARGE

        target.media.files() shouldBe emptySet()
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
    }

    @Test
    fun `a copy for Undo that would be too large to restore refuses the restore and leaves no image`() = runTest {
        val bytes = exportOfSeeded()
        val target = wallet(wrap = { real ->
            object : BackupPreferences by real {
                override suspend fun read(): Map<String, String> = throw BackupTooLargeException("too large")
            }
        }).withOwnData()

        target.import(bytes).failure shouldBe ImportFailure.TOO_LARGE

        target.media.files() shouldBe emptySet()
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
    }

    @Test
    fun `a copy that can't be saved refuses the restore and leaves no image`() = runTest {
        val bytes = exportOfSeeded()
        val notAFolder = tempFolder.newFile("pre-restore")
        val target = wallet(snapshotDir = notAFolder).withOwnData()

        target.import(bytes).failure shouldBe ImportFailure.SAVE_FAILED

        target.media.files() shouldBe emptySet()
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
    }

    @Test
    fun `a failure of any kind while a copy is written leaves no half written file`() {
        val dir = tempFolder.newFolder("copies")
        val snapshots = PreRestoreSnapshots { dir }

        val failures = listOf<() -> Throwable>(
            ::OutOfMemoryError,
            ::IllegalStateException,
            { BackupTooLargeException("big") },
        )
        failures.forEach { make ->
            shouldThrow<Throwable> {
                snapshots.save(1L) { out ->
                    out.write(1)
                    throw make()
                }
            }
        }

        dir.listFiles().orEmpty().toList() shouldBe emptyList()
        snapshots.latest() shouldBe null
    }

    // endregion

    // region Undo that fails keeps what it needs to be tried again

    private class FailingPreferences(val real: BackupPreferences) : BackupPreferences by real {
        var failApply = false

        override suspend fun apply(values: Map<String, String>, exact: Boolean) {
            if (failApply) throw java.io.IOException("DataStore failed")
            real.apply(values, exact)
        }
    }

    @Test
    fun `an Undo whose preferences can't be restored changes nothing and keeps the copy for another try`() = runTest {
        val bytes = wallet().apply {
            seed()
            dataStore.putString("appearance_v1", "v1;preset=Fern")
        }.export()
        lateinit var failing: FailingPreferences
        val target = wallet(wrap = { FailingPreferences(it).also { f -> failing = f } }).withOwnData()
        target.import(bytes).canUndo shouldBe true
        target.dataStore.snapshot()["appearance_v1"] shouldBe "v1;preset=Fern"
        val rowsAfterImport = target.accounts.findAll().map { it.name }.sorted()

        failing.failApply = true
        target.useCase.undoLastImport() shouldBe false

        // Nothing was half done: the rows are the imported ones, the DataStore is too, and the copy is still there.
        target.accounts.findAll().map { it.name }.sorted() shouldBe rowsAfterImport
        target.dataStore.snapshot()["appearance_v1"] shouldBe "v1;preset=Fern"
        target.useCase.canUndoLastImport() shouldBe true

        failing.failApply = false
        target.useCase.undoLastImport() shouldBe true
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
        target.dataStore.snapshot()["appearance_v1"] shouldBe "v1;preset=Mono"
        target.useCase.canUndoLastImport() shouldBe false
    }

    @Test
    fun `an Undo whose rows can't be restored puts the preferences back and keeps the copy`() = runTest {
        val bytes = wallet().apply {
            seed()
            dataStore.putString("appearance_v1", "v1;preset=Fern")
        }.export()
        var failSaves = false
        val target = wallet(accountWriter = { fake ->
            object : WriteAccountDao by fake {
                override suspend fun saveMany(values: List<AccountEntity>) {
                    if (failSaves) error("disk full")
                    fake.saveMany(values)
                }
            }
        }).withOwnData()
        target.import(bytes).canUndo shouldBe true

        failSaves = true
        target.useCase.undoLastImport() shouldBe false

        // The DataStore went back to what it was before the Undo started, so it still matches the imported rows.
        target.dataStore.snapshot()["appearance_v1"] shouldBe "v1;preset=Fern"
        target.useCase.canUndoLastImport() shouldBe true

        failSaves = false
        target.useCase.undoLastImport() shouldBe true
        target.dataStore.snapshot()["appearance_v1"] shouldBe "v1;preset=Mono"
    }

    // endregion
}
