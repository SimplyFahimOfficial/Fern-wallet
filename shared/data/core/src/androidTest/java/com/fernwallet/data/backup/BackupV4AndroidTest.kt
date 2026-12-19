package com.fernwallet.data.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.net.toUri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.media.AccountMedia
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.mapper.AccountMapper
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * FIN-09 / SEC-08 / REL-03 on a real Room database, the real image store (ImageDecoder) and a real DataStore:
 * what the JVM tests can only fake. Export, wipe, restore, and compare the wallet as a database dump.
 */
@RunWith(AndroidJUnit4::class)
class BackupV4AndroidTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: FernRoomDatabase
    private lateinit var useCase: BackupDataUseCase
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val snapshots = File(context.cacheDir, "v4-pre-restore")
    private val mediaStore = AccountMediaStore(context, TestDispatchersProvider)

    @Before
    fun setUp() {
        snapshots.deleteRecursively()
        AccountMedia.dir(context).deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) {
            File(context.cacheDir, "v4-${UUID.randomUUID()}.preferences_pb")
        }
        val accountMapper = AccountMapper(
            CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)
        )
        useCase = BackupDataUseCase(
            accountDao = db.accountDao,
            budgetDao = db.budgetDao,
            categoryDao = db.categoryDao,
            loanRecordDao = db.loanRecordDao,
            loanDao = db.loanDao,
            plannedPaymentRuleDao = db.plannedPaymentRuleDao,
            settingsDao = db.settingsDao,
            transactionDao = db.transactionDao,
            transactionWriter = db.writeTransactionDao,
            sharedPrefs = SharedPrefs(context),
            accountWriter = db.writeAccountDao,
            accountMapper = accountMapper,
            categoryWriter = db.writeCategoryDao,
            settingsWriter = db.writeSettingsDao,
            budgetWriter = db.writeBudgetDao,
            loanWriter = db.writeLoanDao,
            loanRecordWriter = db.writeLoanRecordDao,
            plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
            context = context,
            json = KotlinxSerializationModule.provideJson(),
            dispatchersProvider = TestDispatchersProvider,
            dataObserver = DataObserver(),
            tagsReader = db.tagDao,
            tagAssociationReader = db.tagAssociationDao,
            tagsWriter = db.writeTagDao,
            tagAssociationWriter = db.writeTagAssociationDao,
            creditCardDao = db.creditCardDao,
            creditCardWriter = db.writeCreditCardDao,
            transactionRunner = RoomDbTransactionRunner(db),
            preRestoreSnapshots = PreRestoreSnapshots { snapshots },
            exchangeRatesDao = db.exchangeRatesDao,
            exchangeRatesWriter = db.writeExchangeRatesDao,
            backupMedia = mediaStore,
            backupPreferences = DataStoreBackupPreferences(dataStore),
        )
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
        snapshots.deleteRecursively()
        AccountMedia.dir(context).deleteRecursively()
    }

    private fun image(size: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private suspend fun seed(transactions: Int = 3): AccountEntity {
        val dir = AccountMedia.dir(context).apply { mkdirs() }
        val logo = File(dir, "${UUID.randomUUID()}.png").also { it.writeBytes(image(64)) }
        val account = AccountEntity(name = "Bank", currency = "EUR", color = 1, customLogoPath = logo.absolutePath)
        db.writeAccountDao.save(account)
        // In chunks: the list of a hundred thousand rows is never held at once next to the database's own.
        (0 until transactions).chunked(SEED_CHUNK).forEach { chunk ->
            db.writeTransactionDao.saveMany(
                chunk.map {
                    TransactionEntity(
                        accountId = account.id,
                        type = TransactionType.EXPENSE,
                        amount = it + 0.5,
                        title = "T$it",
                        dateTime = Instant.EPOCH.plusSeconds(it.toLong()),
                    )
                }
            )
        }
        return account
    }

    private fun tempFile(): File = File.createTempFile("backup-v4-", ".bak", context.filesDir)

    @Test
    fun anImageSurvivesExportWipeAndRestoreAsARealDecodableFile() = runBlocking<Unit> {
        val account = seed()
        val file = tempFile()
        useCase.exportToFile(file.toUri())
        db.clearAllTables()

        useCase.importBackupFile(file.toUri(), onProgress = {}).failure shouldBe null

        val restored = db.accountDao.findAll().single()
        val path = restored.customLogoPath!!
        (path != account.customLogoPath) shouldBe true
        File(path).parentFile shouldBe AccountMedia.dir(context)
        BitmapFactory.decodeFile(path).width shouldBe 64
        db.transactionDao.findAll().size shouldBe 3
    }

    @Test
    fun anEncryptedBackupRestoresWithThePasswordAndNotWithoutIt() = runBlocking<Unit> {
        seed()
        val file = tempFile()
        val password = "correct horse battery staple".toCharArray()
        useCase.exportToFile(file.toUri(), BackupExportOptions(password = password))
        db.clearAllTables()

        useCase.importBackupFile(file.toUri(), onProgress = {}).failure shouldBe ImportFailure.PASSWORD_REQUIRED
        useCase.importBackupFile(file.toUri(), password = "wrong".toCharArray(), onProgress = {}).failure shouldBe
            ImportFailure.WRONG_PASSWORD_OR_CORRUPTED
        db.accountDao.findAll() shouldBe emptyList()

        useCase.importBackupFile(file.toUri(), password = password, onProgress = {}).failure shouldBe null
        db.transactionDao.findAll().size shouldBe 3
    }

    @Test
    fun aFlippedByteInAnEncryptedFileRestoresNothing() = runBlocking<Unit> {
        seed()
        val file = tempFile()
        val password = "correct horse battery staple".toCharArray()
        useCase.exportToFile(file.toUri(), BackupExportOptions(password = password))
        val bytes = file.readBytes().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        file.writeBytes(bytes)
        db.clearAllTables()

        useCase.importBackupFile(file.toUri(), password = password, onProgress = {}).failure shouldBe
            ImportFailure.WRONG_PASSWORD_OR_CORRUPTED
        db.accountDao.findAll() shouldBe emptyList()
    }

    @Test
    fun theRealDecoderReEncodesAnImageThatIsLargerThanAnAccountImage() = runBlocking<Unit> {
        // A 1000 px logo in a backup is stored as at most 256 px: the file is decoded and written again.
        val path = mediaStore.storeLogo(image(1000))

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        (bounds.outWidth <= 256 && bounds.outHeight <= 256) shouldBe true
    }

    @Test
    fun aHundredThousandTransactionsRoundTrip() = runBlocking<Unit> {
        // REL-03: streamed, UTF-8, no UTF-16 copy. Run this on a small-heap emulator to see the margin.
        seed(transactions = 100_000)
        val file = tempFile()
        useCase.exportToFile(file.toUri())
        db.clearAllTables()

        useCase.importBackupFile(file.toUri(), onProgress = {}).failure shouldBe null

        db.transactionDao.findAll().size shouldBe 100_000
    }

    private companion object {
        const val SEED_CHUNK = 5_000
    }
}
