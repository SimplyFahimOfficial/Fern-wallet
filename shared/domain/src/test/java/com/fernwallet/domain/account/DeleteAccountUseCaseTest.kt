package com.fernwallet.domain.account

import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.fake.FakeAccountDao
import com.fernwallet.data.db.dao.fake.FakeDbTransactionRunner
import com.fernwallet.data.db.dao.fake.FakePlannedPaymentDao
import com.fernwallet.data.db.dao.fake.FakeSettingsDao
import com.fernwallet.data.db.dao.fake.FakeTagAssociationDao
import com.fernwallet.data.db.dao.fake.FakeTransactionDao
import com.fernwallet.data.db.dao.write.WriteAccountDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteTagAssociationDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.media.AccountMediaFiles
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.PositiveValue
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.TransactionMetadata
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.model.primitive.PositiveDouble
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.domain.creditcard.DeleteCreditCardUseCase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.util.UUID

class DeleteAccountUseCaseTest {
    private val accountDao = FakeAccountDao()
    private val transactionDao = FakeTransactionDao()
    private val plannedDao = FakePlannedPaymentDao()
    private val settingsDao = FakeSettingsDao()
    private val tagDao = FakeTagAssociationDao()
    private val media = mockk<AccountMediaFiles>(relaxed = true)
    private val dataObserver = DataObserver()

    private val doomed = AccountEntity(name = "Old wallet", currency = "INR", color = 0, id = UUID(1, 1))
    private val bank = AccountEntity(name = "Bank", currency = "USD", color = 0, id = UUID(1, 2))
    private val day = Instant.parse("2026-02-10T09:00:00Z")

    private fun useCase(
        runner: DbTransactionRunner = FakeDbTransactionRunner(),
        transactionWriter: WriteTransactionDao = transactionDao,
        accountWriter: WriteAccountDao = accountDao,
        plannedWriter: WritePlannedPaymentRuleDao = plannedDao,
        tagWriter: WriteTagAssociationDao = tagDao,
    ) = DeleteAccountUseCase(
        accountDao = accountDao,
        settingsDao = settingsDao,
        transactionDao = transactionDao,
        transactionWriter = transactionWriter,
        tagAssociationWriter = tagWriter,
        plannedPaymentRuleDao = plannedDao,
        plannedPaymentRuleWriter = plannedWriter,
        accountRepository = AccountRepository(
            mapper = AccountMapper(CurrencyRepository(settingsDao, settingsDao, TestDispatchersProvider)),
            accountDao = accountDao,
            writeAccountDao = accountWriter,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = media,
        ),
        transactionRunner = runner,
        dataObserver = dataObserver,
    )

    private fun trn(
        n: Long,
        from: AccountEntity,
        type: TransactionType,
        amount: Double,
        to: AccountEntity? = null,
        toAmount: Double? = null,
        settled: Boolean = true,
    ) = TransactionEntity(
        id = UUID(2, n),
        accountId = from.id,
        type = type,
        amount = amount,
        toAccountId = to?.id,
        toAmount = toAmount,
        dateTime = day.takeIf { settled },
        dueDate = day.takeUnless { settled },
    )

    private suspend fun bankBalance(): Double = transactionDao.findAll().filter { it.dateTime != null }.sumOf {
        when {
            it.accountId == bank.id && it.type == TransactionType.INCOME -> it.amount
            it.accountId == bank.id -> -it.amount
            it.toAccountId == bank.id -> it.toAmount ?: it.amount
            else -> 0.0
        }
    }

    /** Doomed (INR) has its own rows, transfers both ways with Bank (USD) and a planned one. */
    private suspend fun seed() {
        accountDao.save(doomed)
        accountDao.save(bank)
        transactionDao.saveMany(
            listOf(
                trn(1, doomed, TransactionType.INCOME, 5_000.0),
                trn(2, doomed, TransactionType.EXPENSE, 700.0),
                trn(3, bank, TransactionType.INCOME, 1_000.0),
                trn(4, bank, TransactionType.TRANSFER, 100.0, to = doomed, toAmount = 8_300.0),
                trn(5, doomed, TransactionType.TRANSFER, 4_150.0, to = bank, toAmount = 50.0),
                trn(6, bank, TransactionType.TRANSFER, 20.0, to = doomed, settled = false),
            )
        )
        plannedDao.save(
            PlannedPaymentRuleEntity(
                startDate = day,
                intervalN = 1,
                intervalType = null,
                oneTime = false,
                type = TransactionType.EXPENSE,
                accountId = doomed.id,
                amount = 99.0,
            )
        )
    }

    private suspend fun noReferenceToDoomed() {
        transactionDao.findAll().filter { it.accountId == doomed.id || it.toAccountId == doomed.id }.shouldBeEmpty()
        accountDao.findById(doomed.id) shouldBe null
        plannedDao.findAll().filter { it.accountId == doomed.id }.shouldBeEmpty()
    }

    @Test
    fun `preview counts the account's own rows, its planned payments and transfers with other accounts`() = runTest {
        seed()

        val preview = useCase().preview(AccountId(doomed.id))

        preview.transactions shouldBe 2
        preview.plannedPaymentRules shouldBe 1
        preview.transfers.settled shouldBe 2
        preview.transfers.planned shouldBe 1
        // Deleting the transfers gives Bank back the 100 it sent and takes away the 50 it received.
        preview.transfers.balanceChangesIfDeleted.single().amount.toDouble() shouldBe 50.0
        preview.transfers.balanceChangesIfDeleted.single().currency shouldBe "USD"
    }

    @Test
    fun `keep leaves every other balance exactly as it was and orphans nothing`() = runTest {
        seed()
        val before = bankBalance()
        val useCase = useCase()

        val preview = useCase.preview(AccountId(doomed.id))
        useCase.delete(preview, OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, "Transfer") shouldBe true

        bankBalance() shouldBe before
        noReferenceToDoomed()
        transactionDao.findById(UUID(2, 4))!!.type shouldBe TransactionType.EXPENSE
        transactionDao.findById(UUID(2, 5))!!.let {
            it.type shouldBe TransactionType.INCOME
            it.accountId shouldBe bank.id
            it.amount shouldBe 50.0 // what Bank received, in its own currency
        }
    }

    @Test
    fun `delete changes the other balance by exactly what the preview said`() = runTest {
        seed()
        val before = bankBalance()
        val useCase = useCase()
        val preview = useCase.preview(AccountId(doomed.id))

        useCase.delete(preview, OrphanTransferChoice.DELETE, null) shouldBe true

        bankBalance() shouldBe before + preview.transfers.balanceChangesIfDeleted.single().amount.toDouble()
        noReferenceToDoomed()
        transactionDao.findById(UUID(2, 3)) shouldBe trn(3, bank, TransactionType.INCOME, 1_000.0)
    }

    @Test
    fun `an account without transfers needs no answer`() = runTest {
        accountDao.save(doomed)
        transactionDao.save(trn(1, doomed, TransactionType.EXPENSE, 1.0))
        val useCase = useCase()
        val preview = useCase.preview(AccountId(doomed.id))

        preview.transfers.isEmpty shouldBe true
        useCase.delete(preview, choice = null, fallbackTitle = null) shouldBe true
        noReferenceToDoomed()
    }

    @Test
    fun `without an answer or with a stale preview nothing is deleted`() = runTest {
        seed()
        val useCase = useCase()
        val preview = useCase.preview(AccountId(doomed.id))
        val rows = transactionDao.findAll()

        useCase.delete(preview, choice = null, fallbackTitle = null) shouldBe false
        transactionDao.save(trn(7, bank, TransactionType.TRANSFER, 1.0, to = doomed)) // changed meanwhile
        useCase.delete(preview, OrphanTransferChoice.DELETE, null) shouldBe false

        transactionDao.findAll().filter { it.id != UUID(2, 7) } shouldBe rows
        accountDao.findById(doomed.id) shouldBe doomed
    }

    @Test
    fun `image files go only after the deletion committed, and a failure refreshes cached accounts`() = runTest {
        seed()
        val killed = object : WriteAccountDao by accountDao {
            override suspend fun deleteById(id: UUID) = error("app killed")
        }
        val generation = dataObserver.allDataChangeGeneration
        val failing = useCase(accountWriter = killed)

        shouldThrow<IllegalStateException> {
            failing.delete(failing.preview(AccountId(doomed.id)), OrphanTransferChoice.DELETE, null)
        }

        coVerify(exactly = 0) { media.delete(any()) }
        dataObserver.allDataChangeGeneration shouldBe generation + 1
        val useCase = useCase()
        useCase.delete(useCase.preview(AccountId(doomed.id)), OrphanTransferChoice.DELETE, null) shouldBe true
        coVerify(exactly = 1) { media.delete(any()) }
    }

    @Test
    fun `transfers from an account that no longer exists and tags of removed rows go with the account`() = runTest {
        seed()
        val ghost = UUID(1, 9)
        val fromGhost = trn(8, bank, TransactionType.TRANSFER, 3.0, to = doomed).copy(accountId = ghost)
        transactionDao.save(fromGhost)
        listOf(fromGhost.id, UUID(2, 2), UUID(2, 4)).forEach {
            tagDao.save(TagAssociationEntity(UUID(7, 7), it, Instant.EPOCH, isDeleted = false))
        }
        val useCase = useCase()
        val preview = useCase.preview(AccountId(doomed.id))
        preview.transfers.stranded shouldBe listOf(fromGhost)

        useCase.delete(preview, OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, null) shouldBe true

        noReferenceToDoomed()
        transactionDao.findById(fromGhost.id) shouldBe null
        // The kept transfer (2, 4) keeps its tag; the removed rows' tags are gone.
        tagDao.findAll().map { it.associatedId } shouldBe listOf(UUID(2, 4))
    }

    @Test
    fun `every write happens inside one database transaction`() = runTest {
        seed()
        val runner = FakeDbTransactionRunner()
        val writes = mutableListOf<Boolean>()
        fun record() {
            writes += runner.inTransaction
        }
        val transactions = object : WriteTransactionDao by transactionDao {
            override suspend fun saveMany(
                value: List<TransactionEntity>
            ) = record().also { transactionDao.saveMany(value) }
            override suspend fun deleteById(id: UUID) = record().also { transactionDao.deleteById(id) }
            override suspend fun deleteAllByAccountId(accountId: UUID) =
                record().also { transactionDao.deleteAllByAccountId(accountId) }
        }
        val planned = object : WritePlannedPaymentRuleDao by plannedDao {
            override suspend fun deletedByAccountId(accountId: UUID) =
                record().also { plannedDao.deletedByAccountId(accountId) }
        }
        val tags = object : WriteTagAssociationDao by tagDao {
            override suspend fun deleteAssociationsByAssociateId(associatedId: UUID) =
                record().also { tagDao.deleteAssociationsByAssociateId(associatedId) }
        }
        val accounts = object : WriteAccountDao by accountDao {
            override suspend fun deleteById(id: UUID) = record().also { accountDao.deleteById(id) }
        }
        val useCase = useCase(runner, transactions, accounts, planned, tags)

        useCase.delete(useCase.preview(AccountId(doomed.id)), OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, null)

        writes.size shouldBe 1 + 3 + 3 + 1 + 1 + 1 // save, row deletes, their tags, all-by-account, rules, account
        writes.all { it } shouldBe true
        runner.runs shouldBe 2 // the preview's read, then the deletion
    }

    @Test
    fun `keep matches the rule credit-card deletion uses for the same transfers`() = runTest {
        seed()
        val title = NotBlankTrimmedString.unsafe("Transfer")
        val meta = TransactionMetadata(recurringRuleId = null, paidForDateTime = null, loanRecordId = null)
        fun model(n: Long, from: AccountEntity, to: AccountEntity, amount: Double, toAmount: Double) = Transfer(
            id = TransactionId(UUID(2, n)), title = null, description = null, category = null, time = day,
            settled = true, metadata = meta, tags = emptyList(),
            fromAccount = AccountId(from.id),
            fromValue = PositiveValue(PositiveDouble.unsafe(amount), AssetCode.unsafe("X")),
            toAccount = AccountId(to.id),
            toValue = PositiveValue(PositiveDouble.unsafe(toAmount), AssetCode.unsafe("Y")),
        )
        val card = DeleteCreditCardUseCase.preservedSides(
            incoming = listOf(model(4, bank, doomed, 100.0, 8_300.0)),
            outgoing = listOf(model(5, doomed, bank, 4_150.0, 50.0)),
            fallbackTitle = title,
        )
        val useCase = useCase()

        useCase.delete(useCase.preview(AccountId(doomed.id)), OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, "Transfer")

        card.forEach { side ->
            val row = transactionDao.findById(side.id.value)!!
            val (account, amount) = when (side) {
                is Expense -> side.account to side.value.amount.value
                is Income -> side.account to side.value.amount.value
                is Transfer -> error("a preserved side is never a transfer")
            }
            row.accountId shouldBe account.value
            row.amount shouldBe amount
            row.title shouldBe side.title?.value
            row.type shouldBe if (side is Expense) TransactionType.EXPENSE else TransactionType.INCOME
        }
    }
}
