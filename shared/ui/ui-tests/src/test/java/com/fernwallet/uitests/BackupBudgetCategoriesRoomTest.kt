package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.DataObserver
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.ImportFailure
import com.fernwallet.data.backup.FernWalletCompleteData
import com.fernwallet.data.backup.PreRestoreSnapshots
import com.fernwallet.data.db.BudgetCategoryLoss
import com.fernwallet.data.db.CategoryReferenceGuard
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.di.RoomDbModule
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.mapper.AccountMapper
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

/**
 * A restore or Undo meets budgets that list categories which are in no category of the wallet (older versions left the
 * ids behind when a category was deleted). Such a budget is neither widened to every category, nor dropped, nor allowed
 * to fail the restore: it is kept as it is, and named to the user (real Room, Robolectric, the app's own writers).
 */
@RunWith(AndroidJUnit4::class)
class BackupBudgetCategoriesRoomTest {
    private lateinit var context: Context
    private lateinit var db: FernRoomDatabase
    private val json = KotlinxSerializationModule.provideJson()
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val food = CategoryEntity(name = "Food", color = 0)
    private val rent = CategoryEntity(name = "Rent", color = 0)
    private val gone = UUID.randomUUID() // a category no wallet or backup has any more

    @Before
    fun createDb() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
    }

    @After
    fun closeDb() {
        db.close()
        PreRestoreSnapshots(context).deleteAll()
    }

    private val guard by lazy { CategoryReferenceGuard(db.categoryDao, RoomDbTransactionRunner(db)) }

    private fun restorer(
        ruleWriter: WritePlannedPaymentRuleDao = RoomDbModule.provideWritePlannedPaymentRuleDao(db, guard),
    ) = BackupDataUseCase(
        accountDao = db.accountDao,
        budgetDao = db.budgetDao,
        categoryDao = db.categoryDao,
        loanRecordDao = db.loanRecordDao,
        loanDao = db.loanDao,
        plannedPaymentRuleDao = db.plannedPaymentRuleDao,
        settingsDao = db.settingsDao,
        transactionDao = db.transactionDao,
        transactionWriter = RoomDbModule.provideWriteTransactionDao(db, guard),
        sharedPrefs = SharedPrefs(context),
        accountWriter = db.writeAccountDao,
        accountMapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
        categoryWriter = db.writeCategoryDao,
        settingsWriter = db.writeSettingsDao,
        budgetWriter = RoomDbModule.provideWriteBudgetDao(db, guard),
        loanWriter = db.writeLoanDao,
        loanRecordWriter = db.writeLoanRecordDao,
        plannedPaymentRuleWriter = ruleWriter,
        context = context,
        json = json,
        dispatchersProvider = TestDispatchersProvider,
        dataObserver = DataObserver(),
        tagsReader = db.tagDao,
        tagAssociationReader = db.tagAssociationDao,
        tagsWriter = db.writeTagDao,
        tagAssociationWriter = db.writeTagAssociationDao,
        creditCardDao = db.creditCardDao,
        creditCardWriter = db.writeCreditCardDao,
        transactionRunner = RoomDbTransactionRunner(db),
        preRestoreSnapshots = PreRestoreSnapshots(context),
        exchangeRatesDao = db.exchangeRatesDao,
        exchangeRatesWriter = db.writeExchangeRatesDao,
    )

    private fun budget(name: String, ids: List<UUID>, order: Double = 0.0) = BudgetEntity(
        name = name,
        amount = 100.0,
        categoryIdsSerialized = ids.joinToString(",").ifEmpty { null },
        accountIdsSerialized = null,
        orderId = order,
    )

    private fun backupOf(vararg budgets: BudgetEntity, categories: List<CategoryEntity> = listOf(food)) =
        json.encodeToString(
            FernWalletCompleteData(
                accounts = listOf(wallet),
                categories = categories,
                budgets = budgets.toList(),
            )
        )

    private suspend fun stored(budget: BudgetEntity) = db.budgetDao.findById(budget.id)

    // region Restore
    @Test
    fun `a budget missing only some of its categories is restored with the others, and named`() = runBlocking<Unit> {
        val mixed = budget("Mixed", listOf(gone, food.id))
        val intact = budget("Food", listOf(food.id), 1.0)
        val everything = budget("Everything", emptyList(), 2.0)

        val result = restorer().importJson(backupOf(mixed, intact, everything))

        result.failure shouldBe null
        stored(mixed)?.categoryIdsSerialized shouldBe food.id.toString()
        stored(intact) shouldBe intact
        stored(everything)?.categoryIdsSerialized shouldBe null
        result.budgetsMissingCategories shouldBe listOf(BudgetCategoryLoss("Mixed", noCategoryLeft = false))
    }

    @Test
    fun `a budget missing every category is restored as it is, never widened, and the restore succeeds`() =
        runBlocking<Unit> {
            val orphan = budget("Legacy", listOf(gone))
            val other = budget("Food", listOf(food.id), 1.0)

            val result = restorer().importJson(backupOf(orphan, other))

            result.failure shouldBe null
            result.accountsImported shouldBe 1
            // Not emptied (that would cover every category), not dropped, not refused.
            stored(orphan)?.categoryIdsSerialized shouldBe gone.toString()
            stored(orphan)?.name shouldBe "Legacy"
            stored(other) shouldBe other
            result.budgetsMissingCategories shouldBe listOf(BudgetCategoryLoss("Legacy", noCategoryLeft = true))
        }

    @Test
    fun `a restored budget whose category is in the wallet, though not in the backup, is not reported`() =
        runBlocking<Unit> {
            db.writeAccountDao.save(wallet)
            db.writeCategoryDao.save(rent) // the restore merges into this wallet
            val onRent = budget("Rent", listOf(rent.id))

            val result = restorer().importJson(backupOf(onRent, categories = emptyList()))

            result.failure shouldBe null
            stored(onRent) shouldBe onRent
            result.budgetsMissingCategories shouldBe emptyList()
        }

    @Test
    fun `a legacy backup written before periods, with an orphaned budget, restores completely`() = runBlocking<Unit> {
        val id = UUID.randomUUID()
        // The shape older versions wrote: no period, no createdAt, a category id of a deleted category.
        val legacy = """{"accounts":[{"name":"Wallet","currency":"USD","color":0,"isSynced":false,"isDeleted":false,
            "orderNum":0.0,"id":"${wallet.id}"}],
            "budgets":[{"name":"Old food","amount":300.0,"categoryIdsSerialized":"$gone","accountIdsSerialized":null,
            "isSynced":false,"isDeleted":false,"orderId":1.0,"id":"$id"}]}"""

        val result = restorer().importJson(legacy)

        result.failure shouldBe null
        db.budgetDao.findById(id)?.categoryIdsSerialized shouldBe gone.toString()
        db.budgetDao.findById(id)?.period shouldBe "MONTH"
        result.budgetsMissingCategories shouldBe listOf(BudgetCategoryLoss("Old food", noCategoryLeft = true))
    }

    @Test
    fun `a deleted budget of the backup is never shown, so it is not named`() = runBlocking<Unit> {
        val hidden = budget("Hidden", listOf(gone)).copy(isDeleted = true)

        val result = restorer().importJson(backupOf(hidden))

        result.failure shouldBe null
        result.budgetsMissingCategories shouldBe emptyList()
    }
    // endregion

    // region Undo
    private suspend fun givenWalletWithLegacyBudgets(): Pair<BudgetEntity, BudgetEntity> {
        db.writeAccountDao.save(wallet)
        db.writeCategoryDao.saveMany(listOf(food, rent))
        // As an older version left them (written without the app's checked writer).
        val orphan = budget("Legacy", listOf(gone))
        val mixed = budget("Mixed", listOf(gone, rent.id), 1.0)
        db.writeBudgetDao.saveMany(listOf(orphan, mixed))
        return orphan to mixed
    }

    @Test
    fun `Undo puts an orphaned budget back as it was and names it, and the old Undo call still works`() =
        runBlocking<Unit> {
            val (orphan, _) = givenWalletWithLegacyBudgets()
            val use = restorer()
            use.importJson(backupOf(budget("Restored", listOf(food.id)))).canUndo shouldBe true

            val report = use.undoLastImportReporting()

            report?.budgetsMissingCategories?.filter { it.noCategoryLeft } shouldBe
                listOf(BudgetCategoryLoss("Legacy", noCategoryLeft = true))
            stored(orphan) shouldBe orphan // exactly as before: ids kept, not widened, not dropped
            db.budgetDao.findAll().map { it.name }.sorted() shouldBe listOf("Legacy", "Mixed")
        }

    @Test
    fun `Undo of an import into a wallet without orphaned budgets reports nothing`() = runBlocking<Unit> {
        db.writeAccountDao.save(wallet)
        db.writeCategoryDao.save(food)
        db.writeBudgetDao.save(budget("Food", listOf(food.id)))
        val use = restorer()
        use.importJson(backupOf(budget("Other", listOf(food.id)))).canUndo shouldBe true

        use.undoLastImport() shouldBe true // the Boolean call, as other callers use it

        db.budgetDao.findAll().map { it.name } shouldBe listOf("Food")
    }

    @Test
    fun `Undo with nothing to go back to restores nothing and reports nothing`() = runBlocking<Unit> {
        restorer().undoLastImportReporting() shouldBe null
        restorer().undoLastImport() shouldBe false
    }
    // endregion

    // region Rollback
    private val failingRules: WritePlannedPaymentRuleDao
        get() = object : WritePlannedPaymentRuleDao by RoomDbModule.provideWritePlannedPaymentRuleDao(db, guard) {
            override suspend fun saveMany(value: List<PlannedPaymentRuleEntity>) = throw IOException("injected")
        }

    @Test
    fun `a restore that fails after its budgets were written changes nothing and reports nothing`() =
        runBlocking<Unit> {
            db.writeAccountDao.save(wallet)
            db.writeCategoryDao.save(food)
            val before = budget("Before", listOf(food.id))
            db.writeBudgetDao.save(before)
            val orphan = budget("Legacy", listOf(gone))

            val result = restorer(ruleWriter = failingRules).importJson(backupOf(orphan))

            result.failure shouldBe ImportFailure.SAVE_FAILED
            result.budgetsMissingCategories shouldBe emptyList()
            db.budgetDao.findAll() shouldBe listOf(before) // the orphaned budget was written, then rolled back
            db.categoryDao.findAll().map { it.id } shouldBe listOf(food.id)
        }

    @Test
    fun `an Undo that fails changes nothing and can be tried again`() = runBlocking<Unit> {
        val (orphan, mixed) = givenWalletWithLegacyBudgets()
        val restore = restorer()
        restore.importJson(backupOf(budget("Restored", listOf(food.id)))).canUndo shouldBe true
        val afterRestore = db.budgetDao.findAll().sortedBy { it.name }

        restorer(ruleWriter = failingRules).undoLastImportReporting() shouldBe null

        db.budgetDao.findAll().sortedBy { it.name } shouldBe afterRestore // not half undone
        val retry = restore.undoLastImportReporting() // the copy was kept, so Undo can run again
        retry?.budgetsMissingCategories?.map { it.budgetName }?.contains("Legacy") shouldBe true
        stored(orphan) shouldBe orphan
        // A budget that still has a category keeps covering it; only the id of the category that is gone is dropped.
        stored(mixed)?.categoryIdsSerialized shouldBe rent.id.toString()
    }
    // endregion
}
