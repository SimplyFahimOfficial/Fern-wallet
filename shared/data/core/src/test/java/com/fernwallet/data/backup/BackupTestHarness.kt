package com.fernwallet.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.fake.FakeAccountDao
import com.fernwallet.data.db.dao.fake.FakeBudgetDao
import com.fernwallet.data.db.dao.fake.FakeCategoryDao
import com.fernwallet.data.db.dao.fake.FakeCreditCardDao
import com.fernwallet.data.db.dao.fake.FakeDbTransactionRunner
import com.fernwallet.data.db.dao.fake.FakeExchangeRatesDao
import com.fernwallet.data.db.dao.fake.FakeLoanDao
import com.fernwallet.data.db.dao.fake.FakeLoanRecordDao
import com.fernwallet.data.db.dao.fake.FakePlannedPaymentDao
import com.fernwallet.data.db.dao.fake.FakeSettingsDao
import com.fernwallet.data.db.dao.fake.FakeTagAssociationDao
import com.fernwallet.data.db.dao.fake.FakeTagDao
import com.fernwallet.data.db.dao.fake.FakeTransactionDao
import com.fernwallet.data.db.dao.write.WriteAccountDao
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.mapper.AccountMapper
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

/** Account images in a folder; "re-encoding" copies the bytes, and [rejects] makes a decode fail. */
internal class FakeBackupMedia(val dir: File) : BackupMedia {
    val stored = mutableListOf<String>()
    val discarded = mutableListOf<String>()
    var rejects: (ByteArray) -> Boolean = { false }

    /** Called with a file just after it was found for an export: a place to make it vanish before it is read. */
    var afterLookup: (File) -> Unit = {}

    /** Called before an image is stored: a place to throw what a decoder throws (OOM, a cancellation). */
    var beforeStore: (ByteArray) -> Unit = {}

    init {
        dir.mkdirs()
    }

    fun add(name: String, bytes: ByteArray): String = File(dir, name).also { it.writeBytes(bytes) }.absolutePath

    override fun fileFor(path: String?): File? =
        path?.let(::File)?.takeIf { it.isFile && it.canonicalFile.parentFile == dir.canonicalFile }
            ?.also { afterLookup(it) }

    override suspend fun storeLogo(bytes: ByteArray): String = store(bytes, "png")

    override suspend fun storeBackground(bytes: ByteArray): String = store(bytes, "jpg")

    private fun store(bytes: ByteArray, extension: String): String {
        beforeStore(bytes)
        if (rejects(bytes)) throw BackupImportException(ImportFailure.CORRUPTED)
        return File(dir, "${UUID.randomUUID()}.$extension").also { it.writeBytes(bytes) }.absolutePath.also(stored::add)
    }

    override suspend fun discard(paths: Collection<String>) {
        paths.forEach { File(it).delete() }
        discarded += paths
    }

    fun files(): Set<String> = dir.listFiles().orEmpty().map { it.name }.toSet()
}

/** A [SharedPrefs] that remembers what is put in it. */
internal fun statefulSharedPrefs(vararg initial: Pair<String, Any>): SharedPrefs {
    val store = mutableMapOf<String, Any>(*initial)
    return mockk(relaxed = true) {
        every { putBoolean(any(), any()) } answers { store[firstArg()] = secondArg<Boolean>() }
        every { putInt(any(), any()) } answers { store[firstArg()] = secondArg<Int>() }
        every { getBoolean(any(), any()) } answers { store[firstArg()] as? Boolean ?: secondArg() }
        every { getInt(any(), any()) } answers { store[firstArg()] as? Int ?: secondArg() }
        every { has(any()) } answers { firstArg<String>() in store }
    }
}

internal fun preferencesStore(folder: File): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    produceFile = { File(folder, "prefs-${UUID.randomUUID()}.preferences_pb") },
)

/** What the real DataStore holds, for the keys a test sets. */
internal suspend fun DataStore<Preferences>.snapshot(): Map<String, Any> =
    data.first().asMap().mapKeys { it.key.name }

internal suspend fun DataStore<Preferences>.putString(name: String, value: String) {
    edit { it[stringPreferencesKey(name)] = value }
}

internal suspend fun DataStore<Preferences>.putBoolean(name: String, value: Boolean) {
    edit { it[booleanPreferencesKey(name)] = value }
}

/** One wallet: fake DAOs, a folder of images, a real DataStore and a stateful [SharedPrefs]. */
internal class Wallet(
    root: File,
    val sharedPrefs: SharedPrefs = statefulSharedPrefs(),
    val dataStore: DataStore<Preferences> = preferencesStore(root),
    val runner: DbTransactionRunner = FakeDbTransactionRunner(),
    val accountWriter: (FakeAccountDao) -> WriteAccountDao = { it },
    /** Replaces the DataStore preferences, to make them fail. */
    val wrapPreferences: (BackupPreferences) -> BackupPreferences = { it },
    /** Where the copies for Undo go: a path that can't be a folder makes saving a copy fail. */
    val snapshotDir: File = File(root, "pre-restore"),
) {
    val folder: File = root
    val accounts = FakeAccountDao()
    val categories = FakeCategoryDao()
    val transactions = FakeTransactionDao()
    val planned = FakePlannedPaymentDao()
    val budgets = FakeBudgetDao()
    val settings = FakeSettingsDao()
    val loans = FakeLoanDao()
    val loanRecords = FakeLoanRecordDao()
    val tags = FakeTagDao()
    val tagAssociations = FakeTagAssociationDao()
    val cards = FakeCreditCardDao()
    val rates = FakeExchangeRatesDao()
    val media = FakeBackupMedia(File(root, "account_media"))
    val snapshots = PreRestoreSnapshots { snapshotDir }
    val preferences = DataStoreBackupPreferences(dataStore)

    val useCase: BackupDataUseCase by lazy {
        val accountMapper = AccountMapper(
            CurrencyRepository(
                settingsDao = settings,
                writeSettingsDao = settings,
                dispatchersProvider = TestDispatchersProvider
            )
        )
        BackupDataUseCase(
            accountDao = accounts,
            accountMapper = accountMapper,
            accountWriter = accountWriter(accounts),
            budgetDao = budgets,
            categoryDao = categories,
            loanRecordDao = loanRecords,
            loanDao = loans,
            plannedPaymentRuleDao = planned,
            transactionDao = transactions,
            transactionWriter = transactions,
            settingsDao = settings,
            categoryWriter = categories,
            settingsWriter = settings,
            budgetWriter = budgets,
            loanWriter = loans,
            loanRecordWriter = loanRecords,
            plannedPaymentRuleWriter = planned,
            context = mockk<Context>(relaxed = true) { every { filesDir } returns root },
            sharedPrefs = sharedPrefs,
            json = KotlinxSerializationModule.provideJson(),
            dispatchersProvider = TestDispatchersProvider,
            dataObserver = DataObserver(),
            tagsReader = tags,
            tagsWriter = tags,
            tagAssociationReader = tagAssociations,
            tagAssociationWriter = tagAssociations,
            creditCardDao = cards,
            creditCardWriter = cards,
            transactionRunner = runner,
            preRestoreSnapshots = snapshots,
            exchangeRatesDao = rates,
            exchangeRatesWriter = rates,
            backupMedia = media,
            backupPreferences = wrapPreferences(preferences),
        )
    }

    /** A backup of this wallet as the bytes of a file. */
    suspend fun export(options: BackupExportOptions = BackupExportOptions()): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        useCase.createBackup(out, options)
        return out.toByteArray()
    }

    suspend fun import(bytes: ByteArray, password: CharArray? = null): ImportResult =
        useCase.importBackup(ByteArrayInputStream(bytes), password = password)
}
