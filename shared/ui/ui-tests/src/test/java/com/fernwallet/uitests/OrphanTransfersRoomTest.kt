package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.write.WriteAccountDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.domain.account.DeleteAccountUseCase
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

/** Real Room on the JVM (Robolectric): rollback and the orphan pre-filter query, which fakes can't check. */
@RunWith(AndroidJUnit4::class)
class OrphanTransfersRoomTest {
    private lateinit var db: FernRoomDatabase
    private val doomed = AccountEntity(name = "Old", currency = "USD", color = 0)
    private val bank = AccountEntity(name = "Bank", currency = "USD", color = 0)
    private val softDeleted = AccountEntity(name = "Cloud", currency = "USD", color = 0, isDeleted = true)
    private val rule = PlannedPaymentRuleEntity(
        startDate = Instant.EPOCH,
        intervalN = 1,
        intervalType = null,
        oneTime = false,
        type = TransactionType.EXPENSE,
        accountId = doomed.id,
        amount = 9.0,
    )

    private fun trn(from: UUID, type: TransactionType, to: UUID? = null) =
        TransactionEntity(from, type, 5.0, to, dateTime = Instant.EPOCH)

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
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
        tagAssociationWriter = db.writeTagAssociationDao,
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
        dataObserver = DataObserver(),
    )

    private suspend fun rows() = listOf(
        db.transactionDao.findAll().toSet(),
        db.tagAssociationDao.findAll(),
        db.plannedPaymentRuleDao.findAll(),
    )

    @Test
    fun interruptedDeletion_rollsBackEveryTable(): Unit = runBlocking {
        db.writeAccountDao.saveMany(listOf(doomed, bank))
        val incoming = trn(bank.id, TransactionType.TRANSFER, doomed.id)
        db.writeTransactionDao.saveMany(listOf(trn(doomed.id, TransactionType.EXPENSE), incoming))
        db.writeTagAssociationDao.save(TagAssociationEntity(UUID.randomUUID(), incoming.id, Instant.EPOCH, false))
        db.writePlannedPaymentRuleDao.save(rule)
        val before = rows()
        val killed = object : WriteAccountDao by db.writeAccountDao {
            override suspend fun deleteById(id: UUID) = error("app killed")
        }
        val useCase = useCase(accountWriter = killed)

        runCatching { useCase.delete(useCase.preview(AccountId(doomed.id)), OrphanTransferChoice.DELETE, null) }

        rows() shouldBe before
        db.accountDao.findById(doomed.id) shouldBe doomed
    }

    @Test
    fun completedDeletion_leavesNoTransferPointingAtTheAccount(): Unit = runBlocking {
        db.writeAccountDao.saveMany(listOf(doomed, bank))
        db.writeTransactionDao.saveMany(
            listOf(trn(bank.id, TransactionType.TRANSFER, doomed.id), trn(doomed.id, TransactionType.TRANSFER, bank.id))
        )
        val useCase = useCase()

        val preview = useCase.preview(AccountId(doomed.id))
        useCase.delete(preview, OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, null) shouldBe true

        db.transactionDao.findAll().none { it.accountId == doomed.id || it.toAccountId == doomed.id } shouldBe true
        db.transactionDao.findAll().size shouldBe 2
        db.accountDao.findById(doomed.id) shouldBe null
    }

    @Test
    fun missingAccountQuery_returnsOnlyTransfersWithAGoneEndpoint(): Unit = runBlocking {
        db.writeAccountDao.saveMany(listOf(bank, softDeleted))
        val gone = UUID.randomUUID()
        val fine = trn(bank.id, TransactionType.TRANSFER, bank.id)
        val toGone = trn(bank.id, TransactionType.TRANSFER, gone)
        val fromGone = trn(gone, TransactionType.TRANSFER, bank.id)
        val noDestination = trn(bank.id, TransactionType.TRANSFER)
        val toSoftDeleted = trn(bank.id, TransactionType.TRANSFER, softDeleted.id)
        val expense = trn(gone, TransactionType.EXPENSE)
        db.writeTransactionDao.saveMany(listOf(fine, toGone, fromGone, noDestination, toSoftDeleted, expense))

        db.transactionDao.findAllTransfersWithMissingAccount().map { it.id }.toSet() shouldBe
            setOf(toGone.id, fromGone.id, noDestination.id, toSoftDeleted.id)
    }
}
