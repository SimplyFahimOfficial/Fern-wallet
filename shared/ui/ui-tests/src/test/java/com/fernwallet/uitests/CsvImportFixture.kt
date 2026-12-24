package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.data.DataObserver
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.CategoryMapper
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.legacy.domain.deprecated.logic.csv.CSVImporter
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.RowMapping
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith

/**
 * The database and importer fixture of the CSV import tests (PR-13 review): a real Room database with one account, the
 * repositories on it, the importer, and a snapshot of everything an import can write.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalStdlibApi::class)
abstract class CsvImportFixture {
    protected lateinit var db: FernRoomDatabase
    protected val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        runBlocking {
            db.writeSettingsDao.save(
                SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = ""),
            )
            db.writeAccountDao.save(wallet)
        }
    }

    @After
    fun closeDb() {
        db.close()
    }

    protected val currencies by lazy {
        CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)
    }

    protected val accountRepository by lazy {
        AccountRepository(
            mapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = mockk(relaxed = true),
        )
    }

    protected val tagRepository by lazy {
        TagRepository(
            mapper = TagMapper(),
            tagDao = db.tagDao,
            tagAssociationDao = db.tagAssociationDao,
            writeTagDao = db.writeTagDao,
            writeTagAssociationDao = db.writeTagAssociationDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
        )
    }

    protected val transactionMapper by lazy { TransactionMapper(accountRepository) }

    protected val transactionRepository by lazy {
        TransactionRepository(
            mapper = transactionMapper,
            transactionDao = db.transactionDao,
            writeTransactionDao = db.writeTransactionDao,
            dispatchersProvider = TestDispatchersProvider,
            tagRepository = tagRepository,
        )
    }

    protected val categoryRepository by lazy {
        CategoryRepository(
            mapper = CategoryMapper(),
            writeCategoryDao = db.writeCategoryDao,
            categoryDao = db.categoryDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
        )
    }

    protected fun import(csv: String, mapping: RowMapping): ImportResult = runBlocking {
        CSVImporter(
            settingsDao = db.settingsDao,
            accountDao = db.accountDao,
            categoryRepository = categoryRepository,
            transactionRepository = transactionRepository,
            transactionMapper = transactionMapper,
            accountRepository = accountRepository,
            currencyRepository = currencies,
            timeConverter = TestTimeConverter(),
            transactionRunner = RoomDbTransactionRunner(db),
            dataObserver = DataObserver(),
        ).import(csv, mapping) {}
    }

    protected fun transactions(): List<TransactionEntity> = runBlocking { db.transactionDao.findAll() }

    protected fun accountNames(): List<String> = runBlocking { db.accountDao.findAll().map { it.name }.sorted() }

    protected fun categoryNames(): List<String> = runBlocking { db.categoryDao.findAll().map { it.name }.sorted() }

    protected fun ImportResult.failedLines(): List<Int> = failedRows.map { it.index }

    /** Everything an import can write, as plain values: accounts, categories and transactions. */

    protected fun storedState(): List<String> = runBlocking {
        // findAll(deleted) returns the live rows or the deleted ones, not both: read both, or this sees half of it.
        listOf(false, true).flatMap { deleted ->
            db.accountDao.findAll(deleted).map { "account ${it.id} ${it.name} ${it.currency} deleted=$deleted" } +
                db.categoryDao.findAll(deleted).map { "category ${it.id} ${it.name} deleted=$deleted" }
        } + db.transactionDao.findAll().map { "transaction ${it.id} ${it.type} ${it.amount} ${it.toAmount}" }
    }.sorted()

    /** Columns: type, amount, account, date, due date, to account, to amount, category, title, description, time. */

    protected val mapping = RowMapping(
        type = 0, amount = 1, account = 2, date = 3, dueDate = 4,
        transferAmount = 1, toAccount = 5, toAmount = 6, category = 7, title = 8, description = 9,
        timeOnly = 10,
    )

    protected fun row(
        type: String = "Expense",
        amount: String = "10",
        account: String = "Wallet",
        date: String = "2026-01-05 10:00:00",
        due: String = "",
        toAccount: String = "",
        toAmount: String = "",
        category: String = "",
        title: String = "t",
        description: String = "",
        time: String = "",
    ): String = listOf(type, amount, account, date, due, toAccount, toAmount, category, title, description, time)
        .joinToString(",")

    protected fun file(vararg rows: String): String = "type,amount\n" + rows.joinToString("\n")
}
