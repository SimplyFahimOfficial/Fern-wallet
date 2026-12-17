package com.ivy.uitests

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.TestDispatchersProvider
import com.ivy.base.model.TransactionType
import com.ivy.data.DataObserver
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.RoomDbTransactionRunner
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.CategoryEntity
import com.ivy.data.db.entity.PlannedPaymentRuleEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.model.CategoryId
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.fake.fakeRepositoryMemoFactory
import com.ivy.data.repository.mapper.CategoryMapper
import com.ivy.domain.category.DeleteCategoryUseCase
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** Deleting a category leaves no transaction or planned payment pointing at it (real Room, Robolectric). */
@RunWith(AndroidJUnit4::class)
class DeleteCategoryRoomTest {
    private lateinit var db: IvyRoomDatabase
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val food = CategoryEntity(name = "Food", color = 0)
    private val rent = CategoryEntity(name = "Rent", color = 0)

    @Before
    fun createDb() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), IvyRoomDatabase::class.java)
            .build()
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

    @Test
    fun `its transactions and planned payments become uncategorised, the others keep theirs`() = runBlocking<Unit> {
        db.writeAccountDao.save(wallet)
        db.writeCategoryDao.saveMany(listOf(food, rent))
        val lunch = expense(food, 12.0)
        val flat = expense(rent, 700.0)
        db.writeTransactionDao.saveMany(listOf(lunch, flat))
        val groceries = rule(food)
        val lease = rule(rent)
        db.writePlannedPaymentRuleDao.saveMany(listOf(groceries, lease))

        DeleteCategoryUseCase(
            categoryRepository = CategoryRepository(
                mapper = CategoryMapper(),
                writeCategoryDao = db.writeCategoryDao,
                categoryDao = db.categoryDao,
                dispatchersProvider = TestDispatchersProvider,
                memoFactory = fakeRepositoryMemoFactory(),
            ),
            transactionWriter = db.writeTransactionDao,
            plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
            transactionRunner = RoomDbTransactionRunner(db),
            dataObserver = DataObserver(),
        ).delete(CategoryId(food.id))

        db.categoryDao.findAll().map { it.name } shouldBe listOf("Rent")
        // Before, the expense kept the dead id: in the total, but in no pie-chart slice or report category.
        db.transactionDao.findById(lunch.id)?.categoryId shouldBe null
        db.transactionDao.findById(flat.id)?.categoryId shouldBe rent.id
        db.plannedPaymentRuleDao.findById(groceries.id)?.categoryId shouldBe null
        db.plannedPaymentRuleDao.findById(lease.id)?.categoryId shouldBe rent.id
    }
}
