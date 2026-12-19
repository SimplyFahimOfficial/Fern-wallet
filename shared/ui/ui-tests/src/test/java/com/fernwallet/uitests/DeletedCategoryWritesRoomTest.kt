package com.fernwallet.uitests

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.CategoryReferenceGuard
import com.fernwallet.data.db.DeletedCategoryException
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.di.RoomDbModule
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.planned.TopUpPlannedPaymentsUseCase
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.RepositoryMemoFactory
import com.fernwallet.data.repository.mapper.CategoryMapper
import com.fernwallet.domain.category.DeleteCategoryUseCase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * A screen or worker that loaded a category before it was deleted must not bring its id back by saving afterwards
 * (real Room, Robolectric). The writers are the ones the app injects: [RoomDbModule] builds them.
 */
@RunWith(AndroidJUnit4::class)
class DeletedCategoryWritesRoomTest {
    private lateinit var db: FernRoomDatabase
    private val observer = DataObserver()
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val food = CategoryEntity(name = "Food", color = 0)
    private val rent = CategoryEntity(name = "Rent", color = 0)

    @Before
    fun createDb() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FernRoomDatabase::class.java)
            .build()
        runBlocking {
            db.writeAccountDao.save(wallet)
            db.writeCategoryDao.saveMany(listOf(food, rent))
        }
    }

    @After
    fun closeDb() {
        db.close()
    }

    private val guard by lazy { CategoryReferenceGuard(db.categoryDao, RoomDbTransactionRunner(db)) }
    private val transactions by lazy { RoomDbModule.provideWriteTransactionDao(db, guard) }
    private val rules by lazy { RoomDbModule.provideWritePlannedPaymentRuleDao(db, guard) }
    private val budgets by lazy { RoomDbModule.provideWriteBudgetDao(db, guard) }

    private val categories by lazy {
        CategoryRepository(
            mapper = CategoryMapper(),
            writeCategoryDao = db.writeCategoryDao,
            categoryDao = db.categoryDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = RepositoryMemoFactory(observer, TestDispatchersProvider),
        )
    }

    private fun deleteCategory(
        tx: WriteTransactionDao = transactions,
        rule: WritePlannedPaymentRuleDao = rules,
        budget: WriteBudgetDao = budgets,
    ) = DeleteCategoryUseCase(
        categoryRepository = categories,
        transactionWriter = tx,
        plannedPaymentRuleWriter = rule,
        budgetDao = db.budgetDao,
        budgetWriter = budget,
        categoryReferences = guard,
        transactionRunner = RoomDbTransactionRunner(db),
        dataObserver = observer,
    )

    private fun expense(category: CategoryEntity?, amount: Double = 5.0) = TransactionEntity(
        accountId = wallet.id,
        type = TransactionType.EXPENSE,
        amount = amount,
        categoryId = category?.id,
        dateTime = Instant.EPOCH,
    )

    private fun rule(category: CategoryEntity?, oneTime: Boolean = true, start: Instant = Instant.EPOCH) =
        PlannedPaymentRuleEntity(
            startDate = start,
            intervalN = 1,
            intervalType = null,
            oneTime = oneTime,
            type = TransactionType.EXPENSE,
            accountId = wallet.id,
            amount = 9.0,
            categoryId = category?.id,
        )

    private fun budget(name: String, vararg of: CategoryEntity) = BudgetEntity(
        name = name,
        amount = 100.0,
        categoryIdsSerialized = of.joinToString(",") { it.id.toString() }.ifEmpty { null },
        accountIdsSerialized = null,
        orderId = 0.0,
    )

    private suspend fun delete(category: CategoryEntity) = deleteCategory().delete(CategoryId(category.id))

    /** Every category id any row refers to that is not a category: what must never exist. */
    private suspend fun dangling(): Set<UUID> {
        val live = db.categoryDao.findAll().map { it.id }.toSet()
        val used = db.transactionDao.findAll().mapNotNull { it.categoryId } +
            db.plannedPaymentRuleDao.findAll().mapNotNull { it.categoryId } +
            db.budgetDao.findAll().flatMap { b -> b.categoryIdsSerialized.ids() }
        return used.toSet() - live
    }

    private fun String?.ids() = com.fernwallet.data.db.BudgetCategoryIds.tokens(this)
        .mapNotNull(com.fernwallet.data.db.BudgetCategoryIds::uuidOf)

    // region Deletion, then a stale save
    @Test
    fun `a transaction saved after its category was deleted is saved uncategorised`() = runBlocking<Unit> {
        delete(food)
        val stale = expense(food)
        val fresh = expense(rent)

        transactions.save(stale)
        transactions.saveMany(listOf(expense(food), fresh))

        db.transactionDao.findById(stale.id)?.categoryId shouldBe null
        db.transactionDao.findById(fresh.id)?.categoryId shouldBe rent.id // others keep theirs
        db.transactionDao.findAll().count { it.categoryId == null } shouldBe 2
        dangling() shouldBe emptySet()
    }

    @Test
    fun `a planned payment rule saved after its category was deleted is saved uncategorised`() = runBlocking<Unit> {
        delete(food)
        val stale = rule(food)

        rules.save(stale)

        db.plannedPaymentRuleDao.findById(stale.id)?.categoryId shouldBe null
        dangling() shouldBe emptySet()
    }

    @Test
    fun `regenerating a stale rule creates uncategorised planned payments and stays stable`() = runBlocking<Unit> {
        val clock = object : TimeProvider {
            override fun getZoneId(): ZoneId = ZoneOffset.UTC
            override fun utcNow(): Instant = Instant.parse("2027-01-01T08:00:00Z")
            override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(utcNow(), ZoneOffset.UTC)
            override fun localDateNow(): LocalDate = localNow().toLocalDate()
            override fun localTimeNow(): LocalTime = localNow().toLocalTime()
        }
        val topUp = TopUpPlannedPaymentsUseCase(
            ruleDao = db.plannedPaymentRuleDao,
            transactionDao = db.transactionDao,
            transactionWriter = transactions,
            transactionRunner = RoomDbTransactionRunner(db),
            timeProvider = clock,
        )
        // The editor holds the rule with the category it showed; the category is deleted before it saves.
        val stale = rule(food, oneTime = false, start = Instant.parse("2027-01-05T00:00:00Z"))
            .copy(intervalType = com.fernwallet.data.model.IntervalType.MONTH)
        delete(food)

        RoomDbTransactionRunner(db).run {
            rules.save(stale)
            topUp.rebuild(stale) // as EditPlannedViewModel does, with the entity it holds
        }
        val generated = db.transactionDao.findAllOccurrencesByRuleId(stale.id)
        topUp.topUpAll()
        topUp.rebuild(stale)

        (generated.size > 0) shouldBe true
        generated.all { it.categoryId == null } shouldBe true
        val afterwards = db.transactionDao.findAllOccurrencesByRuleId(stale.id)
        afterwards.map { it.id }.toSet() shouldBe generated.map { it.id }.toSet()
        dangling() shouldBe emptySet()
    }

    @Test
    fun `a budget saved after one of its categories was deleted drops that category and keeps the others`() =
        runBlocking<Unit> {
            delete(food)
            val stale = budget("Home", food, rent)

            budgets.save(stale)

            db.budgetDao.findById(stale.id)?.categoryIdsSerialized shouldBe rent.id.toString()
            dangling() shouldBe emptySet()
        }

    @Test
    fun `a budget left without categories is refused, never saved as a budget for every category`() =
        runBlocking<Unit> {
            val saved = budget("Food only", food)
            budgets.save(saved)
            delete(food) // deletes the budget with its only category
            db.budgetDao.findById(saved.id) shouldBe null

            // A screen still showing it saves it again (edit or reorder).
            val error = shouldThrow<DeletedCategoryException> { budgets.save(saved.copy(amount = 120.0)) }

            error.categoryIds shouldBe setOf(food.id)
            db.budgetDao.findById(saved.id) shouldBe null // not brought back, and not widened
            db.budgetDao.findAll() shouldBe emptyList()
        }

    @Test
    fun `an edit that leaves an existing budget without categories keeps the stored one`() = runBlocking<Unit> {
        val saved = budget("Food and rent", food, rent)
        budgets.save(saved)
        db.writeCategoryDao.deleteById(food.id)
        db.writeCategoryDao.deleteById(rent.id) // both gone behind the budget's back (legacy data)

        shouldThrow<DeletedCategoryException> { budgets.save(saved.copy(name = "Renamed")) }

        db.budgetDao.findById(saved.id) shouldBe saved
    }

    @Test
    fun `a budget for every category is saved as it is`() = runBlocking<Unit> {
        val everything = budget("Everything")
        val blank = budget("Blank").copy(categoryIdsSerialized = " ")

        budgets.save(everything)
        budgets.save(blank)

        db.budgetDao.findById(everything.id)?.categoryIdsSerialized shouldBe null
        db.budgetDao.findById(blank.id)?.categoryIdsSerialized shouldBe " "
    }

    @Test
    fun `a bulk budget save drops dead categories, and leaves a budget with none as it is instead of failing`() =
        runBlocking<Unit> {
            delete(food)
            val mixed = budget("Mixed", food, rent)
            val onlyDead = budget("Legacy", food) // as an older version left it
            val untouched = budget("Rent", rent)

            budgets.saveMany(listOf(mixed, onlyDead, untouched))

            db.budgetDao.findById(mixed.id)?.categoryIdsSerialized shouldBe rent.id.toString()
            // Not widened to every category, and a restore is not failed by it.
            db.budgetDao.findById(onlyDead.id)?.categoryIdsSerialized shouldBe food.id.toString()
            db.budgetDao.findById(untouched.id)?.categoryIdsSerialized shouldBe rent.id.toString()
        }

    @Test
    fun `deleting a category whose budget also lists a long-deleted one removes the budget, and succeeds`() =
        runBlocking<Unit> {
            val gone = UUID.randomUUID()
            val legacy = budget("Legacy", food).copy(categoryIdsSerialized = "$gone,${food.id}")
            val other = budget("Both", food, rent).copy(categoryIdsSerialized = "$gone,${food.id},${rent.id}")
            db.writeBudgetDao.saveMany(listOf(legacy, other)) // written before the guard existed

            delete(food)

            // Refused by the guard before: the use case wrote back what is gone, and the deletion failed forever.
            db.budgetDao.findById(legacy.id) shouldBe null
            db.budgetDao.findById(other.id)?.categoryIdsSerialized shouldBe rent.id.toString() // the dead id goes too
            db.categoryDao.findById(food.id) shouldBe null
        }
    // endregion

    // region The writers the app injects
    @Test
    fun `the app's writers are the checked ones`() = runBlocking<Unit> {
        delete(food)

        // Provided exactly as Hilt does, not constructed by the test.
        RoomDbModule.provideWriteTransactionDao(db, guard).save(expense(food))
        RoomDbModule.provideWritePlannedPaymentRuleDao(db, guard).save(rule(food))
        shouldThrow<DeletedCategoryException> { RoomDbModule.provideWriteBudgetDao(db, guard).save(budget("B", food)) }

        dangling() shouldBe emptySet()
    }

    @Test
    fun `categories saved earlier in the same transaction count, as in a restore or a CSV import`() =
        runBlocking<Unit> {
            val imported = CategoryEntity(name = "Imported", color = 0)
            val inRow = expense(imported)
            val strayRow = expense(CategoryEntity(name = "Never saved", color = 0))

            RoomDbTransactionRunner(db).run {
                db.writeCategoryDao.save(imported)
                transactions.saveMany(listOf(inRow, strayRow))
            }

            db.transactionDao.findById(inRow.id)?.categoryId shouldBe imported.id
            db.transactionDao.findById(strayRow.id)?.categoryId shouldBe null
        }
    // endregion

    // region Concurrency
    @Test
    fun `a deletion that starts while a save is writing waits for it and then uncategorises what it wrote`() =
        runBlocking<Unit> {
            val inside = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val stalling = object : WriteTransactionDao by db.writeTransactionDao {
                override suspend fun saveMany(value: List<TransactionEntity>) {
                    db.writeTransactionDao.saveMany(value)
                    inside.complete(Unit) // the category was seen to exist, and the row is written, not committed
                    release.await()
                }
            }
            val row = expense(food)
            val saving = async(Dispatchers.IO) {
                com.fernwallet.data.db.CategoryCheckedTransactionDao(stalling, guard).save(row)
            }
            withTimeout(TIMEOUT_MS) { inside.await() }

            val deletion = async(Dispatchers.IO) { delete(food) }

            // The deletion can't run between the save's check and its commit.
            withTimeoutOrNull(BLOCKED_MS) { deletion.await() } shouldBe null
            release.complete(Unit)
            withTimeout(TIMEOUT_MS) { awaitAll(saving, deletion) }

            db.transactionDao.findById(row.id)?.categoryId shouldBe null
            db.categoryDao.findById(food.id) shouldBe null
            dangling() shouldBe emptySet()
        }

    @Test
    fun `a save that starts while a deletion is running waits for it and finds the category gone`() =
        runBlocking<Unit> {
            val inside = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val stalling = object : WritePlannedPaymentRuleDao by db.writePlannedPaymentRuleDao {
                override suspend fun clearCategory(categoryId: UUID) {
                    db.writePlannedPaymentRuleDao.clearCategory(categoryId)
                    inside.complete(Unit) // the deletion is half done, not committed
                    release.await()
                }
            }
            val deletion = async(Dispatchers.IO) { deleteCategory(rule = stalling).delete(CategoryId(food.id)) }
            withTimeout(TIMEOUT_MS) { inside.await() }
            val row = expense(food)

            val saving = async(Dispatchers.IO) { transactions.save(row) }

            withTimeoutOrNull(BLOCKED_MS) { saving.await() } shouldBe null
            release.complete(Unit)
            withTimeout(TIMEOUT_MS) { awaitAll(saving, deletion) }

            db.transactionDao.findById(row.id)?.categoryId shouldBe null // saved, uncategorised
            dangling() shouldBe emptySet()
        }

    @Test
    fun `deleting while saving in every kind of way leaves nothing pointing at the category`() = runBlocking<Unit> {
        repeat(ROUNDS) { round ->
            val doomed = CategoryEntity(name = "Doomed $round", color = 0)
            db.writeCategoryDao.save(doomed)
            val specific = budget("Only $round", doomed)
            val shared = budget("Shared $round", doomed, rent)
            val savers = List(SAVERS) {
                async(Dispatchers.IO) {
                    runCatching { transactions.save(expense(doomed)) }.exceptionOrNull() shouldBe null
                    runCatching { transactions.saveMany(List(3) { expense(doomed) }) }.exceptionOrNull() shouldBe null
                    runCatching { rules.save(rule(doomed)) }.exceptionOrNull() shouldBe null
                    // A budget save is refused only when the category is already gone and it has no other.
                    runCatching { budgets.save(shared.copy(amount = 50.0)) }.exceptionOrNull() shouldBe null
                    runCatching { budgets.save(specific.copy(amount = 50.0)) }
                        .exceptionOrNull().let { it == null || it is DeletedCategoryException } shouldBe true
                }
            }
            val deletion = async(Dispatchers.IO) { delete(doomed) }

            withTimeout(TIMEOUT_MS) { (savers + deletion).awaitAll() }

            dangling() shouldBe emptySet()
            // Saved before the deletion it was deleted with its only category; saved after, it was refused. Either
            // way it is gone, and in no order is it left as a budget for every category.
            db.budgetDao.findById(specific.id) shouldBe null
            db.budgetDao.findById(shared.id)?.categoryIdsSerialized shouldBe rent.id.toString()
        }
    }
    // endregion

    // region Rollback
    @Test
    fun `a failed write changes nothing`() = runBlocking<Unit> {
        val before = db.transactionDao.findAll()
        val failing = object : WriteTransactionDao by db.writeTransactionDao {
            override suspend fun saveMany(value: List<TransactionEntity>) {
                db.writeTransactionDao.save(value.first()) // half of it is written, then the disk fails
                throw IOException("injected")
            }
        }

        shouldThrow<IOException> {
            com.fernwallet.data.db.CategoryCheckedTransactionDao(failing, guard)
                .saveMany(listOf(expense(rent), expense(rent)))
        }

        db.transactionDao.findAll() shouldBe before
    }

    @Test
    fun `a failed deletion keeps the category, and saves keep referring to it`() = runBlocking<Unit> {
        val onFood = expense(food)
        transactions.save(onFood)
        val failing = object : WriteBudgetDao by db.writeBudgetDao {
            override suspend fun deleteById(id: UUID) = throw IOException("injected")
        }
        budgets.save(budget("Food only", food))

        shouldThrow<IOException> { deleteCategory(budget = failing).delete(CategoryId(food.id)) }
        val later = expense(food)
        transactions.save(later)

        db.categoryDao.findById(food.id)?.name shouldBe "Food"
        db.transactionDao.findById(onFood.id)?.categoryId shouldBe food.id // the rollback restored it
        db.transactionDao.findById(later.id)?.categoryId shouldBe food.id // still a category, so still allowed
        db.budgetDao.findAll().map { it.categoryIdsSerialized } shouldBe listOf(food.id.toString())
    }
    // endregion

    private companion object {
        const val TIMEOUT_MS = 20_000L
        const val BLOCKED_MS = 500L
        const val ROUNDS = 12
        const val SAVERS = 4
    }
}
