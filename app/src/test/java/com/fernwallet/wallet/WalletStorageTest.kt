package com.fernwallet.wallet

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.storage.StorageDirs
import com.fernwallet.base.storage.StorageIdentity
import com.fernwallet.base.storage.StorageMigration
import com.fernwallet.base.storage.StorageNames
import com.fernwallet.base.storage.WalletStorage
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/**
 * "Delete all data" must leave no copy of the wallet. After a downgrade, an older build installed over this one, a
 * failed move or a conflicting destination both storage identities can be on disk, and the app opens only one of
 * them. [WalletStorage] is the part that removes the other one; these tests build both on disk (every file kind a
 * store can leave: database with WAL, SHM and journal, DataStore with its temp file, preferences with their backup,
 * the migration markers) and check what is removed and what is kept.
 */
@RunWith(AndroidJUnit4::class)
class WalletStorageTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val legacy = StorageIdentity.LEGACY
    private val fern = StorageIdentity.FERN

    private val dirs by lazy {
        StorageDirs(
            databases = tmp.newFolder("databases"),
            dataStore = tmp.newFolder("files", "datastore"),
            sharedPrefs = tmp.newFolder("shared_prefs"),
        )
    }

    private fun storage(active: StorageNames) = WalletStorage(dirs) { active }

    private fun files(names: StorageNames, withMarkers: Boolean): List<File> = buildList {
        listOf("", "-wal", "-shm", "-journal").forEach { add(File(dirs.databases, names.database + it)) }
        add(File(dirs.dataStore, "${names.dataStore}.preferences_pb"))
        add(File(dirs.dataStore, "${names.dataStore}.preferences_pb.tmp"))
        add(File(dirs.sharedPrefs, "${names.sharedPrefs}.xml"))
        add(File(dirs.sharedPrefs, "${names.sharedPrefs}.xml.bak"))
        if (withMarkers) {
            add(File(dirs.databases, "${names.database}.moved"))
            add(File(dirs.dataStore, "${names.dataStore}.moved"))
            add(File(dirs.sharedPrefs, "${names.sharedPrefs}.moved"))
        }
    }

    private fun populate(names: StorageNames, withMarkers: Boolean = names == fern): List<File> =
        files(names, withMarkers).onEach { it.writeText("wallet of ${names.database}: ${it.name}") }

    private fun File.content() = takeIf { it.exists() }?.readText()

    @Test
    fun `with the Fern wallet in use the legacy wallet is removed completely, the Fern one is not touched`() {
        val legacyFiles = populate(legacy)
        val fernFiles = populate(fern)
        val before = fernFiles.map { it.content() }

        storage(active = fern).deleteInactive() shouldBe emptyList()

        legacyFiles.forEach { it.exists() shouldBe false }
        fernFiles.map { it.content() } shouldBe before
    }

    @Test
    fun `with the legacy wallet in use the Fern files, markers included, are removed`() {
        val legacyFiles = populate(legacy)
        val fernFiles = populate(fern) // unknown origin after a conflict, or marked: both are the other wallet
        val before = legacyFiles.map { it.content() }

        storage(active = legacy).deleteInactive() shouldBe emptyList()

        fernFiles.forEach { it.exists() shouldBe false }
        legacyFiles.map { it.content() } shouldBe before
    }

    @Test
    fun `stores are decided one by one when the identities are mixed`() {
        val mixed = StorageNames(legacy.database, dataStore = fern.dataStore, sharedPrefs = legacy.sharedPrefs)
        val inUse = listOf(
            File(dirs.databases, legacy.database),
            File(dirs.dataStore, "${fern.dataStore}.preferences_pb"),
            File(dirs.sharedPrefs, "${legacy.sharedPrefs}.xml"),
        ).onEach { it.writeText("in use") }
        val others = listOf(
            File(dirs.databases, fern.database),
            File(dirs.databases, "${fern.database}.moved"),
            File(dirs.dataStore, "${legacy.dataStore}.preferences_pb"),
            File(dirs.sharedPrefs, "${fern.sharedPrefs}.xml.bak"),
        ).onEach { it.writeText("other") }

        storage(active = mixed).deleteInactive() shouldBe emptyList()

        others.forEach { it.exists() shouldBe false }
        inUse.forEach { it.content() shouldBe "in use" }
    }

    @Test
    fun `a stamp of failed moves goes with the legacy database it belonged to`() {
        populate(legacy)
        val stamp = File(dirs.databases, "${fern.database}.move-failed").apply { writeText("3") }
        populate(fern)

        storage(active = fern).deleteInactive() shouldBe emptyList()

        stamp.exists() shouldBe false
    }

    @Test
    fun `nothing else in those directories is touched, and a single identity is left alone`() {
        val others = listOf(
            File(dirs.databases, "other.db"),
            File(dirs.dataStore, "glance_prefs.preferences_pb"),
            File(dirs.sharedPrefs, "WorkManagerImpl.xml"),
        ).onEach { it.writeText("keep") }
        val fernFiles = populate(fern)

        storage(active = fern).deleteInactive() shouldBe emptyList()

        others.forEach { it.content() shouldBe "keep" }
        fernFiles.forEach { it.exists() shouldBe true }
    }

    @Test
    fun `a file that can't be deleted is reported, never hidden, and a retry finishes the job`() {
        populate(fern)
        val legacyFiles = populate(legacy)
        val wal = File(dirs.databases, "${legacy.database}-wal")
        wal.delete()
        wal.mkdir() // not deletable while it has content
        File(wal, "content").writeText("x")

        val stuck = storage(active = fern).deleteInactive()

        stuck.map { it.name } shouldBe listOf("${legacy.database}-wal")
        legacyFiles.filter { it != wal }.forEach { it.exists() shouldBe false }

        File(wal, "content").delete()
        storage(active = fern).deleteInactive() shouldBe emptyList()
        wal.exists() shouldBe false
        storage(active = fern).inactiveFiles() shouldBe emptyList()
    }

    @Test
    fun `after a deletion an older build starts an empty wallet and the next upgrade keeps the Fern one`() {
        val legacyFiles = populate(legacy)
        val fernFiles = populate(fern)
        storage(active = fern).deleteInactive() shouldBe emptyList()
        legacyFiles.forEach { it.exists() shouldBe false } // nothing for the older build to find

        // Downgrade: the older build creates its own, empty wallet under the legacy names.
        File(dirs.databases, legacy.database).writeText("new empty wallet")
        File(dirs.sharedPrefs, "${legacy.sharedPrefs}.xml").writeText("<map/>")
        // Upgrade again: the marker says the Fern files are the wallet, so they stay in use and the new files stay.
        val names = StorageMigration(dirs).run()

        names shouldBe fern
        fernFiles.filter { it.exists() }.forEach { it.exists() shouldBe true }
        File(dirs.databases, legacy.database).content() shouldBe "new empty wallet"
        // The next "Delete all data" removes that one too.
        storage(active = names).deleteInactive() shouldBe emptyList()
        File(dirs.databases, legacy.database).exists() shouldBe false
        File(dirs.sharedPrefs, "${legacy.sharedPrefs}.xml").exists() shouldBe false
    }

    @Test
    fun `an older install that never moved is wiped by its own stores and has nothing else to delete`() {
        populate(legacy)

        storage(active = legacy).inactiveFiles() shouldBe emptyList()
        storage(active = legacy).deleteInactive() shouldBe emptyList()
    }
}
