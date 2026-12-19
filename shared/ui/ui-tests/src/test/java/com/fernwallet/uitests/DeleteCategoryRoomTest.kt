package com.fernwallet.uitests

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.CategoryCheckedBudgetDao
import com.fernwallet.data.db.CategoryCheckedPlannedPaymentRuleDao
import com.fernwallet.data.db.CategoryCheckedTransactionDao
import com.fernwallet.data.db.CategoryReferenceGuard
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.RepositoryMemoFactory
import com.fernwallet.data.repository.mapper.CategoryMapper
import com.fernwallet.domain.category.DeleteCategoryUseCase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.time.Instant

/** Deleting a category leaves nothing pointing at it, or changes nothing at all (real Room, Robolectric). */
@RunWith(AndroidJUnit4::class)
class DeleteCategoryRoomTest {
    private lateinit var db: FernRoomDatabase
    private val observer = DataObserver()
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val food = CategoryEntity(name = "Food", color = 0)
    private val rent = CategoryEntity(name = "Rent", color = 0)
    private val lunch = expense(food, 12.0)
    private val flat = expense(rent, 700.0)
    private val groceries = rule(food)
    private val lease = rule(rent)
    private val foodOnly = budget("Food only", food)
    private val home = budget("Home", food, rent)
    private val everything = budget("Everything")

    @Before
    fun createDb() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FernRoomDatabase::class.java)
            .build()
        runBlocking {
            db.writeAccountDao.save(wallet)
            db.writeCategoryDao.saveMany(listOf(food, rent))
            db.writeTransactionDao.saveMany(listOf(lunch, flat))
            db.writePlannedPaymentRuleDao.saveMany(listOf(groceries, lease))
            db.writeBudgetDao.saveMany(listOf(foodOnly, home, everything))
        }
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun expense(category: CategoryEntity, amount: Double) = TransactionEntity(
        accountId = wallet.id,
        type = TransactionType.EXPENSE,
        amount = amount,
        categoryId = category.id,
        dateTime = Instant.EPOCH,
    )

    private fun rule(category: CategoryEntity) = PlannedPaymentRuleEntity(
        startDate = Instant.EPOCH,
        intervalN = 1,
        intervalType = null,
        oneTime = true,
        type = TransactionType.EXPENSE,
        accountId = wallet.id,
        amount = 9.0,
        categoryId = category.id,
    )

    private fun budget(name: String, vararg categories: CategoryEntity) = BudgetEntity(
        name = name,
        amount = 100.0,
        categoryIdsSerialized = categories.joinToString(",") { it.id.toString() }.ifEmpty { null },
        accountIdsSerialized = null,
        orderId = 0.0,
    )

    private val categories by lazy {
        CategoryRepository(
            mapper = CategoryMapper(),
            writeCategoryDao = db.writeCategoryDao,
            categoryDao = db.categoryDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = RepositoryMemoFactory(observer, TestDispatchersProvider),
        )
    }

    private fun useCase(
        budgetWriter: WriteBudgetDao = db.writeBudgetDao,
        ruleWriter: WritePlannedPaymentRuleDao = db.writePlannedPaymentRuleDao,
    ): DeleteCategoryUseCase {
        // The writers as the app injects them (RoomDbModule): checked against the categories table.
        val guard = CategoryReferenceGuard(db.categoryDao, RoomDbTransactionRunner(db))
        return DeleteCategoryUseCase(
            categoryRepository = categories,
            transactionWriter = CategoryCheckedTransactionDao(db.writeTransactionDao, guard),
            plannedPaymentRuleWriter = CategoryCheckedPlannedPaymentRuleDao(ruleWriter, guard),
            budgetDao = db.budgetDao,
            budgetWriter = CategoryCheckedBudgetDao(budgetWriter, guard),
            categoryReferences = guard,
            transactionRunner = RoomDbTransactionRunner(db),
            dataObserver = observer,
        )
    }

    private suspend fun snapshot() = listOf(
        db.categoryDao.findAll().map { it.id }.toSet(),
        db.transactionDao.findAll().associate { it.id to it.categoryId },
        db.plannedPaymentRuleDao.findAll().associate { it.id to it.categoryId },
        db.budgetDao.findAll().associate { it.id to it.categoryIdsSerialized },
    )

    @Test
    fun `transactions and planned payments become uncategorised, the others keep theirs`() = runBlocking<Unit> {
        useCase().delete(CategoryId(food.id))

        db.categoryDao.findAll().map { it.name } shouldBe listOf("Rent")
        // Before, the expense kept the dead id: in the total, but in no pie-chart slice or report category.
        db.transactionDao.findById(lunch.id)?.categoryId shouldBe null
        db.transactionDao.findById(flat.id)?.categoryId shouldBe rent.id
        db.plannedPaymentRuleDao.findById(groceries.id)?.categoryId shouldBe null
        db.plannedPaymentRuleDao.findById(lease.id)?.categoryId shouldBe rent.id
    }

    @Test
    fun `budgets stop listing it, and one for only this category never becomes a budget for everything`() =
        runBlocking<Unit> {
            useCase().delete(CategoryId(food.id))

            db.budgetDao.findById(home.id)?.categoryIdsSerialized shouldBe rent.id.toString()
            // Emptied, its list would mean "every category": the budget is deleted instead.
            db.budgetDao.findById(foodOnly.id) shouldBe null
            db.budgetDao.findById(everything.id)?.categoryIdsSerialized shouldBe null
        }

    @Test
    fun `a failure changes nothing, and the category is back in the repository`() = runBlocking<Unit> {
        categories.findAll().map { it.name.value }.sorted() shouldBe listOf("Food", "Rent") // memoized
        val before = snapshot()
        val generation = observer.allDataChangeGeneration
        val failing = object : WriteBudgetDao by db.writeBudgetDao {
            override suspend fun deleteById(id: java.util.UUID) = throw IOException("disk full")
        }

        shouldThrow<IOException> { useCase(budgetWriter = failing).delete(CategoryId(food.id)) }

        snapshot() shouldBe before
        observer.allDataChangeGeneration shouldBe generation + 1
        categories.findAll().map { it.name.value }.sorted() shouldBe listOf("Food", "Rent")
    }

    @Test
    fun `cancelled mid-way, nothing changes and the cancellation is not swallowed`() = runBlocking<Unit> {
        categories.findAll()
        val before = snapshot()
        val generation = observer.allDataChangeGeneration
        val inside = CompletableDeferred<Unit>()
        // After the transactions were uncategorised, inside the database transaction.
        val stalling = object : WritePlannedPaymentRuleDao by db.writePlannedPaymentRuleDao {
            override suspend fun clearCategory(categoryId: java.util.UUID) {
                inside.complete(Unit)
                awaitCancellation()
            }
        }
        val deletion = async(Dispatchers.IO) { useCase(ruleWriter = stalling).delete(CategoryId(food.id)) }
        withTimeout(TIMEOUT_MS) { inside.await() }

        deletion.cancel()
        withTimeout(TIMEOUT_MS) { deletion.join() }

        deletion.isCancelled shouldBe true
        snapshot() shouldBe before
        observer.allDataChangeGeneration shouldBe generation + 1
        categories.findAll().map { it.name.value }.sorted() shouldBe listOf("Food", "Rent")
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
