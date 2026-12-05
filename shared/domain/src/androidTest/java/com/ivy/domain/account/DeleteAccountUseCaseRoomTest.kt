package com.ivy.domain.account

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.TestDispatchersProvider
import com.ivy.base.model.TransactionType
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.RoomDbTransactionRunner
import com.ivy.data.db.dao.write.WriteAccountDao
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.model.AccountId
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CurrencyRepository
import com.ivy.data.repository.fake.fakeRepositoryMemoFactory
import com.ivy.data.repository.mapper.AccountMapper
import com.ivy.data.transfer.OrphanTransferChoice
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

/** Real Room: an account deletion that fails part-way must leave every row as it was. */
@RunWith(AndroidJUnit4::class)
class DeleteAccountUseCaseRoomTest {
    private lateinit var db: IvyRoomDatabase
    private val doomed = AccountEntity(name = "Old", currency = "USD", color = 0)
    private val bank = AccountEntity(name = "Bank", currency = "USD", color = 0)

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, IvyRoomDatabase::class.java).build()
        runBlocking {
            db.writeAccountDao.saveMany(listOf(doomed, bank))
            db.writeTransactionDao.saveMany(
                listOf(
                    TransactionEntity(doomed.id, TransactionType.EXPENSE, 3.0, dateTime = Instant.EPOCH),
                    TransactionEntity(bank.id, TransactionType.TRANSFER, 5.0, doomed.id, dateTime = Instant.EPOCH),
                    TransactionEntity(doomed.id, TransactionType.TRANSFER, 7.0, bank.id, dateTime = Instant.EPOCH),
                )
            )
        }
    }

    @After
    fun closeDb() {
        db.close()
    }

    private fun useCase(accountWriter: WriteAccountDao = db.writeAccountDao) = DeleteAccountUseCase(
        accountDao = db.accountDao,
        settingsDao = db.settingsDao,
        transactionDao = db.transactionDao,
        transactionWriter = db.writeTransactionDao,
        plannedPaymentRuleDao = db.plannedPaymentRuleDao,
        plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
        accountRepository = AccountRepository(
            mapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
            accountDao = db.accountDao,
            writeAccountDao = accountWriter,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = mockk(relaxed = true),
        ),
        transactionRunner = RoomDbTransactionRunner(db),
    )

    @Test
    fun interruptedDeletion_changesNothing(): Unit = runBlocking {
        val before = db.transactionDao.findAll()
        val killed = object : WriteAccountDao by db.writeAccountDao {
            override suspend fun deleteById(id: UUID) = error("app killed")
        }
        val useCase = useCase(accountWriter = killed)

        runCatching {
            useCase.delete(useCase.preview(AccountId(doomed.id)), OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, null)
        }

        db.transactionDao.findAll().toSet() shouldBe before.toSet()
        db.accountDao.findById(doomed.id) shouldBe doomed
    }

    @Test
    fun completedDeletion_leavesNoTransferPointingAtTheAccount(): Unit = runBlocking {
        val useCase = useCase()

        val preview = useCase.preview(AccountId(doomed.id))
        useCase.delete(preview, OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, null) shouldBe true

        db.transactionDao.findAll().none { it.accountId == doomed.id || it.toAccountId == doomed.id } shouldBe true
        db.transactionDao.findAll().size shouldBe 2
        db.accountDao.findById(doomed.id) shouldBe null
    }
}
