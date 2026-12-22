package com.fernwallet.uitests

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.storage.StorageDirs
import com.fernwallet.base.storage.StorageIdentity
import com.fernwallet.base.storage.StorageMigration
import com.fernwallet.base.storage.StorageNames
import com.fernwallet.base.storage.WalletStorage
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.navigation.Navigation
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.legacy.WipeState
import com.fernwallet.ui.notice.NoticeController
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * "Delete all data" erases the wallet that is open through its database and stores. After a downgrade, an older
 * build installed over this one, a failed move or a conflicting destination the other storage identity's wallet can
 * be on disk too, and the app never opens it. The wipe must remove it as well, and must stay unfinished (retried on
 * the next start) while any of it remains.
 */
@RunWith(AndroidJUnit4::class)
class DeleteAllStorageRoomTest {
    private lateinit var context: Context
    private lateinit var db: FernRoomDatabase
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = dataStoreScope) { File(context.filesDir, "test.preferences_pb") }
    }

    private val legacy = StorageIdentity.LEGACY
    private val fern = StorageIdentity.FERN
    private val dirs get() = StorageDirs.of(context)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        StorageIdentity.resetForTests()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
        StorageIdentity.resetForTests()
    }

    private fun logoutLogic(walletStorage: WalletStorage = WalletStorage(context)) = LogoutLogic(
        context = context,
        sharedPrefs = SharedPrefs(context),
        navigation = mockk<Navigation>(relaxed = true),
        dataStore = dataStore,
        backupDataUseCase = backupDataUseCaseFor(context, db),
        userDao = db.userDao,
        exchangeRatesWriter = db.writeExchangeRatesDao,
        mediaFiles = mockk(relaxed = true),
        undoController = NoticeController(),
        autoBackup = mockk(relaxed = true),
        walletStorage = walletStorage,
    )

    /** Every file a wallet's storage can leave under [names]: database with WAL, SHM and journal, DataStore, prefs. */
    private fun populate(names: StorageNames, markers: Boolean): List<File> = with(dirs) {
        buildList {
            listOf("", "-wal", "-shm", "-journal").forEach { add(File(databases, names.database + it)) }
            add(File(dataStore, "${names.dataStore}.preferences_pb"))
            add(File(dataStore, "${names.dataStore}.preferences_pb.tmp"))
            add(File(sharedPrefs, "${names.sharedPrefs}.xml"))
            add(File(sharedPrefs, "${names.sharedPrefs}.xml.bak"))
            if (markers) {
                add(File(databases, "${names.database}.moved"))
                add(File(dataStore, "${names.dataStore}.moved"))
                add(File(sharedPrefs, "${names.sharedPrefs}.moved"))
            }
        }.onEach {
            it.parentFile!!.mkdirs()
            it.writeText("wallet ${it.name}")
        }
    }

    private fun List<File>.allGone() = all { !it.exists() } shouldBe true

    /** The files the open wallet keeps: it is emptied through its store (SharedPreferences drops its own .bak). */
    private fun List<File>.kept() = filter { !it.name.endsWith(".bak") }.all { it.exists() } shouldBe true

    private fun wipeMarker() = BackupDataUseCase.wipeMarker(context)

    @Test
    fun withTheFernWalletInUse_theLegacyWalletIsErasedToo(): Unit = runBlocking {
        db.writeAccountDao.save(wallet)
        val legacyFiles = populate(legacy, markers = false)
        val fernFiles = populate(fern, markers = true)
        StorageIdentity.names(context) shouldBe fern // the marked Fern files are the wallet that is open

        logoutLogic().logout()

        db.accountDao.findAll() shouldBe emptyList()
        legacyFiles.allGone()
        fernFiles.kept()
        wipeMarker().exists() shouldBe false
    }

    @Test
    fun withTheLegacyWalletInUse_theFernFilesAreErasedToo(): Unit = runBlocking {
        db.writeAccountDao.save(wallet)
        val legacyFiles = populate(legacy, markers = false)
        val fernFiles = populate(fern, markers = false) // a conflict: of unknown origin, so not the one in use
        StorageIdentity.names(context) shouldBe legacy

        logoutLogic().logout()

        db.accountDao.findAll() shouldBe emptyList()
        fernFiles.allGone()
        legacyFiles.kept()
        wipeMarker().exists() shouldBe false
    }

    @Test
    fun otherWalletThatCantBeDeleted_leavesTheWipeUnfinishedAndNeverReportsSuccess(): Unit = runBlocking {
        db.writeAccountDao.save(wallet)
        val legacyFiles = populate(legacy, markers = false)
        populate(fern, markers = true)
        val stuck = File(dirs.databases, "${legacy.database}-wal").apply {
            delete()
            mkdir() // can't be deleted while it has content
            File(this, "content").writeText("x")
        }
        val failed = logoutLogic()

        runCatching { failed.logout() }.isFailure shouldBe true

        failed.state.value shouldBe WipeState.UNFINISHED
        wipeMarker().exists() shouldBe true // still pending: it is retried
        db.accountDao.findAll() shouldBe emptyList() // the open wallet's rows are gone
        LogoutLogic.unlessWiping(context) { "reminder" } shouldBe null
        legacyFiles.filter { it != stuck }.allGone()

        // The next start finishes it, once the obstacle is gone.
        File(stuck, "content").delete()
        val restarted = logoutLogic()
        restarted.state.value shouldBe WipeState.RUNNING
        restarted.finishInterruptedWipe() shouldBe true

        stuck.exists() shouldBe false
        wipeMarker().exists() shouldBe false
        LogoutLogic.unlessWiping(context) { "reminder" } shouldBe "reminder"
    }

    @Test
    fun wipeKilledBeforeTheOtherWalletWasReached_isFinishedAfterARestart(): Unit = runBlocking {
        db.writeAccountDao.save(wallet)
        val legacyFiles = populate(legacy, markers = false)
        populate(fern, markers = true)
        // The process dies after the rows were erased and before the other wallet is looked at.
        val dies = WalletStorage(dirs) { throw IllegalStateException("killed") }
        runCatching { logoutLogic(dies).logout() }.isFailure shouldBe true
        legacyFiles.all { it.exists() } shouldBe true
        db.accountDao.findAll() shouldBe emptyList()

        logoutLogic().finishInterruptedWipe() shouldBe true

        legacyFiles.allGone()
        wipeMarker().exists() shouldBe false
    }

    @Test
    fun afterDeleteAll_anOlderBuildFindsNoWallet_andTheNextUpgradeKeepsTheFernOne(): Unit = runBlocking {
        db.writeAccountDao.save(wallet)
        val legacyFiles = populate(legacy, markers = false)
        populate(fern, markers = true)
        logoutLogic().logout()
        legacyFiles.allGone() // nothing for a downgraded build to open

        // That build starts a new, empty wallet under the legacy names; the upgrade after it keeps the Fern one.
        val fresh = File(dirs.databases, legacy.database).apply { writeText("new empty wallet") }
        StorageMigration(dirs).run() shouldBe fern
        fresh.readText() shouldBe "new empty wallet" // not moved over the Fern wallet, and not deleted either

        // "Delete all data" after that removes this one as well.
        StorageIdentity.resetForTests()
        logoutLogic().logout()
        fresh.exists() shouldBe false
    }
}
