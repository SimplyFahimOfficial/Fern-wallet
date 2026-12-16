package com.ivy.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.TestDispatchersProvider
import com.ivy.base.legacy.Theme
import com.ivy.base.model.TransactionType
import com.ivy.base.time.impl.TestTimeConverter
import com.ivy.data.backup.ImportResult
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.SettingsEntity
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.CurrencyRepository
import com.ivy.data.repository.TagRepository
import com.ivy.data.repository.TransactionRepository
import com.ivy.data.repository.fake.fakeRepositoryMemoFactory
import com.ivy.data.repository.mapper.AccountMapper
import com.ivy.data.repository.mapper.CategoryMapper
import com.ivy.data.repository.mapper.TagMapper
import com.ivy.data.repository.mapper.TransactionMapper
import com.ivy.legacy.domain.deprecated.logic.csv.CSVImporter
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import com.ivy.wallet.domain.deprecated.logic.csv.CSVMapper
import com.ivy.wallet.domain.deprecated.logic.csv.model.RowMapping
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import timber.log.Timber
import java.time.Instant

/**
 * The legacy CSV importer on a real database (PR-13 review): what a file may do to the wallet. A row is checked in full
 * before anything is created for it, a transfer's two rows stand or fall together, a date is never moved or invented,
 * and only what was really saved is counted.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalStdlibApi::class)
class CsvImportIntegrityTest {
    private lateinit var db: IvyRoomDatabase
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, IvyRoomDatabase::class.java).build()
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

    private val currencies by lazy { CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider) }
    private val accountRepository by lazy {
        AccountRepository(
            mapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = mockk(relaxed = true),
        )
    }
    private val tagRepository by lazy {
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
    private val transactionMapper by lazy { TransactionMapper(accountRepository) }
    private val transactionRepository by lazy {
        TransactionRepository(
            mapper = transactionMapper,
            transactionDao = db.transactionDao,
            writeTransactionDao = db.writeTransactionDao,
            dispatchersProvider = TestDispatchersProvider,
            tagRepository = tagRepository,
        )
    }
    private val categoryRepository by lazy {
        CategoryRepository(
            mapper = CategoryMapper(),
            writeCategoryDao = db.writeCategoryDao,
            categoryDao = db.categoryDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
        )
    }

    private fun import(csv: String, mapping: RowMapping): ImportResult = runBlocking {
        CSVImporter(
            settingsDao = db.settingsDao,
            accountDao = db.accountDao,
            categoryRepository = categoryRepository,
            transactionRepository = transactionRepository,
            transactionMapper = transactionMapper,
            accountRepository = accountRepository,
            currencyRepository = currencies,
            timeConverter = TestTimeConverter(),
        ).import(csv, mapping) {}
    }

    private fun transactions() = runBlocking { db.transactionDao.findAll() }
    private fun accountNames() = runBlocking { db.accountDao.findAll().map { it.name }.sorted() }
    private fun categoryNames() = runBlocking { db.categoryDao.findAll().map { it.name }.sorted() }
    private fun ImportResult.failedLines() = failedRows.map { it.index }

    // ---- Financisto: a transfer is two consecutive rows ----

    private val financisto = CSVMapper().mapping(ImportType.FINANCISTO, "date,time,account")

    /** Columns: date, time, account, amount, currency, -, -, category, -, title, type, -, description. */
    private fun fin(
        date: String,
        account: String,
        amount: String,
        title: String,
        type: String = "",
        currency: String = "USD",
        time: String = "10:00:00",
        category: String = "",
    ) = listOf(date, time, account, amount, currency, "", "", category, "", title, type, "", "").joinToString(",")

    private fun financistoFile(vararg rows: String) = "date,time,account,amount\n" + rows.joinToString("\n")

    @Test
    fun aTransferWhoseSecondRowHasAnImpossibleDate_isRejectedWholeAndTheNextRowIsNotConsumed() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-02-30", "Savings", "100", "Move in"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        // The coffee is its own expense of 15; it did not become the destination of a transfer of 100.
        transactions().map { Triple(it.type, it.title, it.amount) } shouldBe
            listOf(Triple(TransactionType.EXPENSE, "Coffee", 15.0))
        result.failedLines() shouldBe listOf(2, 3)
        result.transactionsImported shouldBe 1
        result.rowsFound shouldBe 3
        // Neither half left an account behind.
        accountNames() shouldBe listOf("Card", "Wallet")
        result.accountsImported shouldBe 1
    }

    @Test
    fun aTransferWhoseFirstRowIsRejected_takesItsSecondRowWithIt() {
        val result = import(
            financistoFile(
                fin("2026-02-30", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "Savings", "100", "Move in"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        // Importing the second half alone would have booked 100 of income that never happened.
        transactions().map { it.title } shouldBe listOf("Coffee")
        result.failedLines() shouldBe listOf(2, 3)
        accountNames() shouldBe listOf("Card", "Wallet")
    }

    @Test
    fun aTransferAtTheEndOfTheFileWithoutASecondRow_isRejectedNotImportedWithoutDestination() {
        val result = import(
            financistoFile(
                fin("2026-01-06", "Card", "-15", "Coffee"),
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
            ),
            financisto,
        )

        transactions().map { it.title } shouldBe listOf("Coffee")
        result.failedLines() shouldBe listOf(3)
        accountNames() shouldBe listOf("Card", "Wallet")
    }

    @Test
    fun aTransferWhoseTwoRowsNameTheSameAccount_isRejected() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "cash", "100", "Move in"),
            ),
            financisto,
        )

        transactions() shouldBe emptyList()
        result.failedLines() shouldBe listOf(2, 3)
        accountNames() shouldBe listOf("Wallet")
    }

    @Test
    fun aWellFormedTransfer_keepsItsAccountsAmountsAndTheRowsAroundIt() {
        val result = import(
            financistoFile(
                fin("2026-01-04", "Card", "-7", "Tea", category = "Food"),
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "Savings", "90", "Move in", currency = "EUR"),
                fin("2026-01-06", "Card", "-15", "Coffee", category = "Food"),
            ),
            financisto,
        )

        result.failedLines() shouldBe emptyList()
        result.transactionsImported shouldBe 3
        result.rowsFound shouldBe 3 // four rows, one pair
        val byTitle = transactions().associateBy { it.title }
        val transfer = byTitle.getValue("Move")
        transfer.type shouldBe TransactionType.TRANSFER
        transfer.amount shouldBe 100.0
        transfer.toAmount shouldBe 90.0
        val accounts = runBlocking { db.accountDao.findAll() }.associateBy { it.name }
        transfer.accountId shouldBe accounts.getValue("Cash").id
        transfer.toAccountId shouldBe accounts.getValue("Savings").id
        accounts.getValue("Savings").currency shouldBe "EUR" // the second row's account, as before
        byTitle.getValue("Tea").type shouldBe TransactionType.EXPENSE
        byTitle.getValue("Coffee").amount shouldBe 15.0
        categoryNames() shouldBe listOf("Food")
        result.categoriesImported shouldBe 1
    }

    // ---- No wallet changes from a row that fails ----

    /** Columns: type, amount, account, date, due date, to account, to amount, category, title, description, time. */
    private val mapping = RowMapping(
        type = 0, amount = 1, account = 2, date = 3, dueDate = 4,
        transferAmount = 1, toAccount = 5, toAmount = 6, category = 7, title = 8, description = 9,
        timeOnly = 10,
    )

    private fun row(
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
    ) = listOf(type, amount, account, date, due, toAccount, toAmount, category, title, description, time)
        .joinToString(",")

    private fun file(vararg rows: String) = "type,amount\n" + rows.joinToString("\n")

    @Test
    fun aRowThatFails_createsNoAccountAndNoCategory() {
        val result = import(
            file(
                row(type = "Transfer", amount = "50", toAccount = "Brand New", date = "2026-02-30 10:00:00"),
                row(account = "Other New", category = "New Category", date = "31/04/2026 10:00"),
                row(account = "Blank date", category = "Another", date = ""),
                row(title = "ok"),
            ),
            mapping,
        )

        result.failedLines() shouldBe listOf(2, 3, 4)
        transactions().map { it.title } shouldBe listOf("ok")
        accountNames() shouldBe listOf("Wallet")
        categoryNames() shouldBe emptyList()
        result.accountsImported shouldBe 0
        result.categoriesImported shouldBe 0
    }

    @Test
    fun aTransferWithoutADestinationOrToItself_isRejectedAndNeverCounted() {
        val result = import(
            file(
                row(title = "expense"),
                row(type = "Transfer", amount = "5", toAccount = "", title = "no destination"),
                row(type = "Transfer", amount = "5", toAccount = "wallet", title = "to itself"),
                row(type = "Transfer", amount = "5", toAccount = "Savings", title = "fine"),
            ),
            mapping,
        )

        result.transactionsImported shouldBe 2
        result.rowsFound shouldBe 4
        result.failedLines() shouldBe listOf(3, 4)
        transactions().map { it.title }.sortedBy { it ?: "" } shouldBe listOf("expense", "fine")
        // "Savings" exists only because a transfer to it was saved.
        accountNames() shouldBe listOf("Savings", "Wallet")
    }

    @Test
    fun anAmountThatIsNotARealNumber_isRejected() {
        val result = import(
            file(row(amount = "NaN"), row(amount = "Infinity"), row(amount = "1e999"), row(amount = "0"), row()),
            mapping,
        )

        result.transactionsImported shouldBe 1
        result.failedLines() shouldBe listOf(2, 3, 4, 5)
    }

    @Test
    fun theResultCountsOnlyWhatWasSaved() {
        val result = import(
            file(row(title = "a"), row(date = "nope"), row(title = "b"), row(account = "")),
            mapping,
        )

        transactions().size shouldBe 2
        result.transactionsImported shouldBe 2
        result.rowsFound shouldBe 4
        (result.rowsFound - result.transactionsImported) shouldBe result.failedRows.size
    }

    // ---- Dates ----

    @Test
    fun aDueDateWithoutADate_isImportedAlsoWhenTheFileHasASeparateTimeColumn() {
        val result = import(
            file(
                row(date = "", time = "12:30:00", due = "2026-03-01 08:00:00", title = "bill"),
                row(date = "", time = "12:30:00", title = "time only"),
                row(date = "2026-01-05", time = "10:00:00", title = "dated"),
            ),
            mapping,
        )

        result.failedLines() shouldBe listOf(3)
        val byTitle = transactions().associateBy { it.title }
        byTitle.getValue("bill").dateTime shouldBe null
        byTitle.getValue("bill").dueDate shouldBe Instant.parse("2026-03-01T08:00:00Z")
        byTitle.getValue("dated").dateTime shouldBe Instant.parse("2026-01-05T10:00:00Z")
    }

    @Test
    fun aDueDateThatCannotBeRead_rejectsTheRowInsteadOfDroppingTheDueDate() {
        val result = import(file(row(due = "2026-02-30 10:00:00")), mapping)

        result.failedLines() shouldBe listOf(2)
        transactions() shouldBe emptyList()
    }

    @Test
    fun aDateThatDoesNotExist_isRejectedNeverMovedToAnotherDay() {
        val impossible = listOf(
            "2026-02-30 10:00:00", // 30 February
            "31/04/2026 10:00", // 31 April
            "29/02/2026 10:00", // not a leap year
            "2026-01-05 24:00:00", // 24:00 is not a time of day
            "2026-00-10 10:00:00", // month 0
            "2026-01-05 10:61:00", // minute 61
        )
        val valid = mapOf(
            "29/02/2024 10:00" to "2024-02-29T10:00:00Z", // leap day
            "2026-01-31 23:59:59" to "2026-01-31T23:59:59Z",
            "30/04/2026 10:00" to "2026-04-30T10:00:00Z",
        )
        val result = import(
            file(*(impossible + valid.keys).map { row(date = it, title = it) }.toTypedArray()),
            mapping,
        )

        result.failedLines() shouldBe impossible.indices.map { it + 2 }
        transactions().associate { it.title to it.dateTime.toString() } shouldBe valid
    }

    @Test
    fun aPresetsOwnDateFormat_isStrictToo() {
        val result = import(
            file(row(date = "31/04/2026", title = "bad"), row(date = "30/04/2026", title = "good")),
            mapping.copy(dateOnlyFormat = "dd/MM/yyyy"),
        )

        result.failedLines() shouldBe listOf(2)
        transactions().map { it.title } shouldBe listOf("good")
    }

    // ---- Logs ----

    @Test
    fun nothingTheFileContainsIsLogged() {
        val secrets = listOf("SECRET-TITLE", "SECRET-NOTE", "SECRET-ACCOUNT", "31/04/2099", "77777.77")
        val logged = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                logged += message
                t?.let { logged += it.toString() + it.stackTraceToString() }
            }
        }
        Timber.plant(tree)
        try {
            import(
                file(
                    row(date = "31/04/2099", title = "SECRET-TITLE", description = "SECRET-NOTE", amount = "77777.77"),
                    row(account = "SECRET-ACCOUNT", date = "garbage SECRET-NOTE"),
                    row(amount = "NaN SECRET-TITLE"),
                    row(),
                ),
                mapping.copy(dateOnlyFormat = "dd/MM/yyyy", dateTimeFormat = "dd/MM/yyyy HH:mm"),
            )
        } finally {
            Timber.uproot(tree)
        }

        secrets.forEach { secret -> logged.filter { secret in it } shouldBe emptyList() }
    }
}
