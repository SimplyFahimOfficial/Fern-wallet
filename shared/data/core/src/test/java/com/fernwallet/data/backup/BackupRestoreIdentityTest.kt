package com.fernwallet.data.backup

import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.dao.fake.FakeAccountDao
import com.fernwallet.data.db.dao.fake.FakeBudgetDao
import com.fernwallet.data.db.dao.fake.FakeCategoryDao
import com.fernwallet.data.db.dao.fake.FakeExchangeRatesDao
import com.fernwallet.data.db.dao.fake.FakeCreditCardDao
import com.fernwallet.data.db.dao.fake.FakeDbTransactionRunner
import com.fernwallet.data.db.dao.fake.FakeLoanDao
import com.fernwallet.data.db.dao.fake.FakeLoanRecordDao
import com.fernwallet.data.db.dao.fake.FakePlannedPaymentDao
import com.fernwallet.data.db.dao.fake.FakeSettingsDao
import com.fernwallet.data.db.dao.fake.FakeTagAssociationDao
import com.fernwallet.data.db.dao.fake.FakeTagDao
import com.fernwallet.data.db.dao.fake.FakeTransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.CreditCardEntity
import com.fernwallet.data.db.entity.CreditCardStatementEntity
import com.fernwallet.data.db.entity.LoanEntity
import com.fernwallet.data.db.entity.LoanRecordEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TagEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.model.LoanType
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.data.transfer.OrphanTransfers
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.util.UUID

@Suppress("LargeClass") // one scenario per test, sharing the fixtures above
class BackupRestoreIdentityTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = KotlinxSerializationModule.provideJson()
    private val accountDao = FakeAccountDao()
    private val categoryDao = FakeCategoryDao()
    private val transactionDao = FakeTransactionDao()
    private val budgetDao = FakeBudgetDao()
    private val plannedDao = FakePlannedPaymentDao()
    private val loanDao = FakeLoanDao()
    private val loanRecordDao = FakeLoanRecordDao()
    private val cardDao = FakeCreditCardDao()
    private val settingsDao = FakeSettingsDao()
    private val runner = FakeDbTransactionRunner()
    private val observer = DataObserver()
    private val snapshots by lazy { PreRestoreSnapshots { tempFolder.root.resolve("pre-restore") } }
    private val tagDao = FakeTagDao()
    private val tagAssociationDao = FakeTagAssociationDao()
    private val rates = FakeExchangeRatesDao()

    private val useCase by lazy {
        BackupDataUseCase(
            accountDao = accountDao,
            accountMapper = AccountMapper(
                CurrencyRepository(settingsDao, settingsDao, TestDispatchersProvider)
            ),
            accountWriter = accountDao,
            budgetDao = budgetDao,
            categoryDao = categoryDao,
            loanRecordDao = loanRecordDao,
            loanDao = loanDao,
            plannedPaymentRuleDao = plannedDao,
            transactionDao = transactionDao,
            transactionWriter = transactionDao,
            settingsDao = settingsDao,
            categoryWriter = categoryDao,
            settingsWriter = settingsDao,
            budgetWriter = budgetDao,
            loanWriter = loanDao,
            loanRecordWriter = loanRecordDao,
            plannedPaymentRuleWriter = plannedDao,
            context = mockk(relaxed = true) { every { filesDir } returns tempFolder.root },
            sharedPrefs = mockk<SharedPrefs>(relaxed = true),
            json = json,
            dispatchersProvider = TestDispatchersProvider,
            dataObserver = observer,
            tagsReader = tagDao,
            tagsWriter = tagDao,
            tagAssociationReader = tagAssociationDao,
            tagAssociationWriter = tagAssociationDao,
            creditCardDao = cardDao,
            creditCardWriter = cardDao,
            transactionRunner = runner,
            preRestoreSnapshots = snapshots,
            exchangeRatesDao = rates,
            exchangeRatesWriter = rates,
        )
    }

    private fun account(name: String, currency: String = "USD", type: String = "ASSET"): AccountEntity =
        AccountEntity(name = name, currency = currency, color = 0, type = type, id = UUID.randomUUID())

    private fun category(name: String) = CategoryEntity(name = name, color = 0)

    private fun transaction(
        account: AccountEntity,
        amount: Double,
        type: TransactionType = TransactionType.EXPENSE,
        to: AccountEntity? = null,
        toAmount: Double? = null,
        category: CategoryEntity? = null,
        description: String? = null,
    ) = TransactionEntity(
        accountId = account.id,
        type = type,
        amount = amount,
        toAccountId = to?.id,
        toAmount = toAmount,
        categoryId = category?.id,
        description = description,
        dateTime = Instant.parse("2026-01-05T10:00:00Z"),
    )

    private fun backup(data: FernWalletCompleteData): String = json.encodeToString(data)

    private suspend fun balance(accountId: UUID): Double = transactionDao.findAll().sumOf {
        when {
            it.accountId == accountId && it.type == TransactionType.INCOME -> it.amount
            it.accountId == accountId -> -it.amount
            it.toAccountId == accountId && it.type == TransactionType.TRANSFER -> it.toAmount ?: it.amount
            else -> 0.0
        }
    }

    @Test
    fun `two incoming accounts with the same name keep their own ids, transactions and balances`() = runTest {
        val unrelated = account("Cash").also { accountDao.save(it) }
        val savings1 = account("Savings")
        val savings2 = account("Savings")
        val t1 = transaction(savings1, 10.0, TransactionType.INCOME)
        val t2 = transaction(savings2, 25.0, TransactionType.INCOME)

        val result = useCase.importJson(
            backup(FernWalletCompleteData(accounts = listOf(savings1, savings2), transactions = listOf(t1, t2)))
        )

        result.failure shouldBe null
        accountDao.findAll().map { it.id } shouldContainExactlyInAnyOrder
            listOf(unrelated.id, savings1.id, savings2.id)
        transactionDao.findById(t1.id)!!.accountId shouldBe savings1.id
        transactionDao.findById(t2.id)!!.accountId shouldBe savings2.id
        balance(savings1.id) shouldBe 10.0
        balance(savings2.id) shouldBe 25.0
    }

    @Test
    fun `a unique compatible name match merges into the wallet record everywhere it is referenced`() = runTest {
        val existing = account("Savings").also { accountDao.save(it) }
        val incoming = account("Savings")
        val other = account("Bank")
        val food = category("Food")
        val existingFood = category("Food").also { categoryDao.save(it) }
        val loan = LoanEntity(name = "Loan", amount = 5.0, type = LoanType.LEND, accountId = incoming.id)
        val record = LoanRecordEntity(
            loanId = loan.id,
            amount = 1.0,
            dateTime = Instant.EPOCH,
            accountId = incoming.id,
        )
        val planned = PlannedPaymentRuleEntity(
            startDate = Instant.EPOCH,
            intervalN = 1,
            intervalType = IntervalType.MONTH,
            oneTime = false,
            type = TransactionType.EXPENSE,
            accountId = incoming.id,
            categoryId = food.id,
        )
        val transfer = transaction(
            incoming,
            5.0,
            TransactionType.TRANSFER,
            to = other,
            toAmount = 5.0,
            category = food,
        )
        val reverse = transaction(other, 2.0, TransactionType.TRANSFER, to = incoming, toAmount = 2.0)
        val budget = BudgetEntity(
            name = "B",
            amount = 1.0,
            categoryIdsSerialized = "${food.id}",
            accountIdsSerialized = "${incoming.id},${other.id}",
            orderId = 0.0,
        )

        useCase.importJson(
            backup(
                FernWalletCompleteData(
                    accounts = listOf(incoming, other),
                    categories = listOf(food),
                    transactions = listOf(transfer, reverse),
                    budgets = listOf(budget),
                    loans = listOf(loan),
                    loanRecords = listOf(record),
                    plannedPaymentRules = listOf(planned),
                )
            )
        ).failure shouldBe null

        accountDao.findAll().map { it.id } shouldContainExactlyInAnyOrder listOf(existing.id, other.id)
        categoryDao.findAll().map { it.id } shouldBe listOf(existingFood.id)
        transactionDao.findById(transfer.id)!!.let {
            it.accountId shouldBe existing.id
            it.toAccountId shouldBe other.id
            it.categoryId shouldBe existingFood.id
        }
        transactionDao.findById(reverse.id)!!.toAccountId shouldBe existing.id
        budgetDao.findById(budget.id)!!.let {
            it.accountIdsSerialized shouldBe "${existing.id},${other.id}"
            it.categoryIdsSerialized shouldBe "${existingFood.id}"
        }
        loanDao.findById(loan.id)!!.accountId shouldBe existing.id
        loanRecordDao.findAll().single().accountId shouldBe existing.id
        plannedDao.findAll().single().let {
            it.accountId shouldBe existing.id
            it.categoryId shouldBe existingFood.id
        }
    }

    @Test
    fun `card details and statements follow a merged credit card account`() = runTest {
        val existing = account("Card", type = AccountTypeCreditCard).also { accountDao.save(it) }
        val incoming = account("Card", type = AccountTypeCreditCard)
        val card = CreditCardEntity(accountId = incoming.id, openingDateEpochDay = 20_000)
        val statement = CreditCardStatementEntity(
            accountId = incoming.id,
            nominalClosingEpochDay = 20_030,
            issuerStatementBalance = 5_000.0,
        )

        useCase.importJson(
            backup(
                FernWalletCompleteData(
                    accounts = listOf(incoming), creditCards = listOf(card), creditCardStatements = listOf(statement),
                )
            )
        ).failure shouldBe null

        accountDao.findAll().map { it.id } shouldBe listOf(existing.id)
        cardDao.findAll().map { it.accountId } shouldBe listOf(existing.id)
        cardDao.findAllStatements().map { it.accountId } shouldBe listOf(existing.id)
    }

    @Test
    fun `same-name accounts with a different currency or type stay separate`() = runTest {
        val usd = account("Savings", "USD").also { accountDao.save(it) }
        val card = account("Card", "USD", AccountTypeCreditCard).also { accountDao.save(it) }
        val eur = account("Savings", "EUR")
        val asset = account("Card", "USD")

        useCase.importJson(backup(FernWalletCompleteData(accounts = listOf(eur, asset)))).failure shouldBe null

        accountDao.findAll().map { it.id } shouldContainExactlyInAnyOrder listOf(usd.id, card.id, eur.id, asset.id)
    }

    @Test
    fun `ambiguous categories are kept under their own ids and unique ones merge`() = runTest {
        val twinA = category("Food").also { categoryDao.save(it) }
        val twinB = category("Food").also { categoryDao.save(it) }
        val oneExisting = category("Rent").also { categoryDao.save(it) }
        val incomingFood = category("Food")
        val incomingRent1 = category("Rent")
        val incomingRent2 = category("Rent")
        val incomingGym = category("Gym")
        val existingGym = category("Gym").also { categoryDao.save(it) }

        useCase.importJson(
            backup(
                FernWalletCompleteData(
                    categories = listOf(incomingFood, incomingRent1, incomingRent2, incomingGym)
                )
            )
        ).failure shouldBe null

        categoryDao.findAll().map { it.id } shouldContainExactlyInAnyOrder listOf(
            twinA.id, twinB.id, incomingFood.id, // two wallet "Food" records: ambiguous
            oneExisting.id, incomingRent1.id, incomingRent2.id, // two incoming "Rent": ambiguous
            existingGym.id, // unique pair: merged
        )
    }

    @Test
    fun `a UUID inside a note stays literal while real references follow the remapping`() = runTest {
        val existing = account("Savings").also { accountDao.save(it) }
        val incoming = account("Savings")
        val other = account("Bank")
        val note = "moved from ${incoming.id}, see budget ${incoming.id}"
        val transfer = transaction(
            incoming,
            5.0,
            TransactionType.TRANSFER,
            to = other,
            toAmount = 5.0,
            description = note,
        )
        val budget = BudgetEntity(
            name = "Budget for ${incoming.id}",
            amount = 1.0,
            categoryIdsSerialized = null,
            accountIdsSerialized = "${incoming.id}",
            orderId = 0.0,
        )

        useCase.importJson(
            backup(
                FernWalletCompleteData(
                    accounts = listOf(incoming, other), transactions = listOf(transfer), budgets = listOf(budget),
                )
            )
        ).failure shouldBe null

        transactionDao.findById(transfer.id)!!.let {
            it.description shouldBe note
            it.accountId shouldBe existing.id
        }
        budgetDao.findById(budget.id)!!.let {
            it.name shouldBe "Budget for ${incoming.id}"
            it.accountIdsSerialized shouldBe "${existing.id}"
        }
    }

    @Test
    fun `restoring the same backup twice is stable and the last restore can be undone exactly`() = runTest {
        accountDao.save(account("Cash"))
        val savings1 = account("Savings")
        val savings2 = account("Savings")
        val food = category("Food")
        val data = FernWalletCompleteData(
            accounts = listOf(savings1, savings2),
            categories = listOf(food),
            transactions = listOf(
                transaction(savings1, 10.0, TransactionType.INCOME, category = food),
                transaction(savings2, 3.0, TransactionType.EXPENSE, category = food),
            ),
        )
        useCase.importJson(backup(data)).failure shouldBe null
        val afterFirst = useCase.generateJsonBackup()
        val balances = listOf(savings1.id, savings2.id).map { balance(it) }

        val second = useCase.importJson(backup(data))

        second.failure shouldBe null
        useCase.generateJsonBackup() shouldBe afterFirst
        accountDao.findAll().size shouldBe 3
        categoryDao.findAll().size shouldBe 1
        transactionDao.findAll().size shouldBe 2
        listOf(savings1.id, savings2.id).map { balance(it) } shouldBe balances

        // Undo goes back to the wallet as it was right before the second restore.
        useCase.undoLastImport() shouldBe true
        useCase.generateJsonBackup() shouldBe afterFirst
    }

    @Test
    fun `a transaction whose own account is missing fails the restore without changing the wallet`() = runTest {
        val existing = account("Cash").also { accountDao.save(it) }
        val before = useCase.generateJsonBackup()
        val good = account("Good")
        val missing = account("Never in the backup")
        val runsBefore = runner.runs

        val result = useCase.importJson(
            backup(
                FernWalletCompleteData(
                    accounts = listOf(good),
                    transactions = listOf(
                        transaction(good, 1.0),
                        transaction(missing, 2.0, TransactionType.TRANSFER, to = good, toAmount = 2.0),
                    ),
                )
            )
        )

        result.failure shouldBe ImportFailure.CORRUPTED
        result.canUndo shouldBe false
        useCase.generateJsonBackup() shouldBe before
        accountDao.findAll().map { it.id } shouldBe listOf(existing.id)
        runner.runs shouldBe runsBefore + 1 // only the read for the backup taken after the failure
        snapshots.latest() shouldBe null
    }

    private val good = account("Good")
    private val missing = account("Deleted long ago")
    private val orphanBackup by lazy {
        backup(
            FernWalletCompleteData(
                accounts = listOf(good),
                transactions = listOf(
                    transaction(good, 10.0, TransactionType.INCOME),
                    transaction(good, 2.0, TransactionType.TRANSFER, to = missing, toAmount = 150.0),
                ),
            )
        )
    }

    @Test
    fun `transfers to a missing account ask first, and cancelling imports nothing`() = runTest {
        val existing = account("Cash").also { accountDao.save(it) }
        val before = useCase.generateJsonBackup()
        var asked: OrphanTransfers? = null

        val result = useCase.importJson(orphanBackup, chooseOrphanTransfers = {
            asked = it
            null
        })

        result.failure shouldBe ImportFailure.CANCELLED
        asked!!.settled shouldBe 1
        asked!!.balanceChangesIfDeleted.single().accountName shouldBe "Good"
        useCase.generateJsonBackup() shouldBe before
        accountDao.findAll().map { it.id } shouldBe listOf(existing.id)
        snapshots.latest() shouldBe null
    }

    @Test
    fun `keeping transfers to a missing account imports them as expenses and keeps the balance`() = runTest {
        val result = useCase.importJson(
            orphanBackup,
            orphanFallbackTitle = "Transfer with a deleted account",
            chooseOrphanTransfers = { OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS },
        )

        result.failure shouldBe null
        result.orphanTransfersKept shouldBe 1
        result.orphanTransfersRemoved shouldBe 0
        balance(good.id) shouldBe 8.0
        transactionDao.findAll().none { it.toAccountId == missing.id } shouldBe true
        transactionDao.findAll().single { it.type == TransactionType.EXPENSE }.title shouldBe
            "Transfer with a deleted account"
    }

    @Test
    fun `deleting transfers to a missing account imports the rest and changes the balance as shown`() = runTest {
        var shown: OrphanTransfers? = null
        val result = useCase.importJson(
            orphanBackup,
            chooseOrphanTransfers = {
                shown = it
                OrphanTransferChoice.DELETE
            },
        )

        result.failure shouldBe null
        result.transactionsImported shouldBe 1
        result.orphanTransfersRemoved shouldBe 1
        balance(good.id) shouldBe 10.0
        shown!!.balanceChangesIfDeleted.single().amount.toDouble() shouldBe 2.0
    }

    @Test
    fun `keep reports kept and removed planned transfers separately`() = runTest {
        val planned = transaction(
            good,
            4.0,
            TransactionType.TRANSFER,
            to = missing
        ).copy(dateTime = null, dueDate = day)
        val data = json.decodeFromString<FernWalletCompleteData>(orphanBackup)
        val backup = backup(data.copy(transactions = data.transactions + planned))

        val result = useCase.importJson(backup, chooseOrphanTransfers = { OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS })

        result.orphanTransfersKept shouldBe 1
        result.orphanTransfersRemoved shouldBe 1
        transactionDao.findById(planned.id) shouldBe null
    }

    @Test
    fun `a transfer without any destination is still refused as corrupted`() = runTest {
        val result = useCase.importJson(
            backup(
                FernWalletCompleteData(
                    accounts = listOf(good),
                    transactions = listOf(transaction(good, 1.0, TransactionType.TRANSFER))
                )
            ),
            chooseOrphanTransfers = { error("must not ask") },
        )

        result.failure shouldBe ImportFailure.CORRUPTED
        accountDao.findAll() shouldBe emptyList()
    }

    @Test
    fun `restoring the wallet's own backup removes the wallet copies of removed transfers, never changed ones`() =
        runTest {
            accountDao.save(good)
            val settled = transaction(good, 2.0, TransactionType.TRANSFER, to = missing, toAmount = 150.0)
            val planned = transaction(
                good,
                4.0,
                TransactionType.TRANSFER,
                to = missing
            ).copy(dateTime = null, dueDate = day)
            val edited = transaction(good, 6.0, TransactionType.TRANSFER, to = missing)
            transactionDao.saveMany(listOf(settled, planned, edited))
            tagAssociationDao.save(tag(settled.id))
            val backup = useCase.generateJsonBackup()
            transactionDao.save(edited.copy(title = "Changed after the backup"))

            val result = useCase.importJson(backup, chooseOrphanTransfers = { OrphanTransferChoice.DELETE })

            result.failure shouldBe null
            transactionDao.findById(settled.id) shouldBe null
            transactionDao.findById(planned.id) shouldBe null
            transactionDao.findById(edited.id)!!.title shouldBe "Changed after the backup"
            tagAssociationDao.findAll() shouldBe emptyList()
        }

    @Test
    fun `a wallet change while the user answers imports nothing and keeps the older undo copies`() = runTest {
        accountDao.save(account("Cash"))
        repeat(PreRestoreSnapshots.KEEP) { snapshots.save("{}", timestampMillis = it.toLong() + 1) }
        val before = useCase.generateJsonBackup()

        val result = useCase.importJson(orphanBackup, chooseOrphanTransfers = {
            accountDao.save(missing) // e.g. another import restored that account meanwhile
            OrphanTransferChoice.DELETE
        })

        result.failure shouldBe ImportFailure.CHANGED
        accountDao.deleteById(missing.id)
        useCase.generateJsonBackup() shouldBe before
        tempFolder.root.resolve("pre-restore").listFiles()!!.size shouldBe PreRestoreSnapshots.KEEP
    }

    @Test
    fun `imports run one at a time, including while one waits for an answer`() = runTest {
        val firstAnswer = CompletableDeferred<OrphanTransferChoice?>()
        var secondAsked = false

        val first = async { useCase.importJson(orphanBackup, chooseOrphanTransfers = { firstAnswer.await() }) }
        val second = async {
            useCase.importJson(orphanBackup, chooseOrphanTransfers = {
                secondAsked = true
                OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS
            })
        }
        advanceUntilIdle()
        secondAsked shouldBe false
        second.isCompleted shouldBe false

        firstAnswer.complete(OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS)
        first.await().failure shouldBe null
        second.await().failure shouldBe null
        secondAsked shouldBe true
    }

    @Test
    fun `deleting all data waits for a running import, then erases its rows in one transaction and the undo copies`() =
        runTest {
            val answer = CompletableDeferred<OrphanTransferChoice?>()
            var extraWritesInTransaction = false
            val import = async { useCase.importJson(orphanBackup, chooseOrphanTransfers = { answer.await() }) }
            val wipe = async { useCase.deleteAllData { extraWritesInTransaction = runner.inTransaction } }
            advanceUntilIdle()
            wipe.isCompleted shouldBe false

            answer.complete(OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS)
            import.await().failure shouldBe null
            wipe.await() shouldBe true

            extraWritesInTransaction shouldBe true
            accountDao.findAll() shouldBe emptyList()
            transactionDao.findAll() shouldBe emptyList()
            useCase.canUndoLastImport() shouldBe false
        }

    @Test
    fun `a wipe that fails before its commit keeps the undo copies`() = runTest {
        accountDao.save(account("Cash")) // an import into an empty wallet keeps no copy
        useCase.importJson(orphanBackup, chooseOrphanTransfers = { OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS })
        useCase.canUndoLastImport() shouldBe true

        runCatching { useCase.deleteAllData { error("disk full") } }.isFailure shouldBe true

        useCase.canUndoLastImport() shouldBe true
        useCase.deleteAllData {} shouldBe true // the import lock was released by the failed wipe
    }

    @Test
    fun `a wipe counts as a replacement of the wallet only if it happened`() = runTest {
        runCatching { useCase.deleteAllData { error("disk full") } }.isFailure shouldBe true
        observer.walletReplacements shouldBe 0 // rolled back: a bulk Undo still has its wallet

        useCase.deleteAllData {} shouldBe true
        observer.walletReplacements shouldBe 1
    }

    @Test
    fun `an import that started before a wipe finished is refused, so it can't refill the wallet`() = runTest {
        val token = useCase.importToken()

        useCase.deleteAllData {}

        useCase.importJson(orphanBackup, token = token).failure shouldBe ImportFailure.CANCELLED
        accountDao.findAll() shouldBe emptyList()
        useCase.csvImport(token) { "imported" } shouldBe null
        useCase.csvImport(useCase.importToken()) { "imported" } shouldBe "imported"
    }

    @Test
    fun `orphan transfers in the wallet are fixed only on request, and Undo puts back exactly those rows`() =
        runTest {
            accountDao.save(good)
            val softDeleted = account("Old cloud account").copy(isDeleted = true).also { accountDao.save(it) }
            val income = transaction(good, 10.0, TransactionType.INCOME).also { transactionDao.save(it) }
            val orphan = transaction(good, 2.0, TransactionType.TRANSFER, to = missing, toAmount = 150.0)
            val stranded = transaction(missing, 3.0, TransactionType.TRANSFER, to = softDeleted)
            transactionDao.saveMany(listOf(orphan, stranded))
            tagDao.save(workTag)
            tagAssociationDao.save(tag(stranded.id))
            val orphans = useCase.findOrphanTransfers()
            orphans.transfers shouldBe listOf(orphan)
            orphans.stranded shouldBe listOf(stranded)

            val repair = useCase.resolveOrphanTransfers(orphans, OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, "Old")!!

            useCase.findOrphanTransfers().isEmpty shouldBe true
            balance(good.id) shouldBe 8.0
            tagAssociationDao.findAll() shouldBe emptyList()
            // A later, unrelated change survives Undo.
            val later = transaction(good, 1.0, TransactionType.EXPENSE).also { transactionDao.save(it) }

            useCase.undoOrphanRepair(repair) shouldBe true

            transactionDao.findAll().toSet() shouldBe setOf(income, orphan, stranded, later)
            tagAssociationDao.findAll() shouldBe listOf(tag(stranded.id))
            accountDao.findById(softDeleted.id) shouldBe softDeleted
        }

    @Test
    fun `Undo doesn't link restored rows to a tag deleted since, and refuses if a removed id reappeared`() = runTest {
        accountDao.save(good)
        val stranded = transaction(missing, 3.0, TransactionType.TRANSFER, to = missing)
        transactionDao.save(stranded)
        tagDao.save(workTag)
        tagAssociationDao.save(tag(stranded.id))
        val repair = useCase.resolveOrphanTransfers(
            useCase.findOrphanTransfers(),
            OrphanTransferChoice.DELETE,
            null,
        )!!
        tagDao.deleteAll()

        useCase.undoOrphanRepair(repair) shouldBe true

        transactionDao.findById(stranded.id) shouldBe stranded
        tagAssociationDao.findAll() shouldBe emptyList()

        val again = useCase.resolveOrphanTransfers(useCase.findOrphanTransfers(), OrphanTransferChoice.DELETE, null)!!
        transactionDao.save(stranded) // the user restored it from a backup meanwhile
        useCase.undoOrphanRepair(again) shouldBe false
    }

    @Test
    fun `Undo refuses, changing nothing, when a repaired row was edited since`() = runTest {
        accountDao.save(good)
        val orphan = transaction(good, 2.0, TransactionType.TRANSFER, to = missing).also { transactionDao.save(it) }
        val repair = useCase.resolveOrphanTransfers(
            useCase.findOrphanTransfers(),
            OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS,
            null,
        )!!
        val edited = transactionDao.findById(orphan.id)!!.copy(title = "Edited")
        transactionDao.save(edited)

        useCase.undoOrphanRepair(repair) shouldBe false

        transactionDao.findAll() shouldBe listOf(edited)
    }

    @Test
    fun `a stale preview of orphan transfers changes nothing and touches no undo copy`() = runTest {
        accountDao.save(good)
        transactionDao.save(transaction(good, 2.0, TransactionType.TRANSFER, to = missing))
        snapshots.save("{}", timestampMillis = 1)
        val preview = useCase.findOrphanTransfers()
        transactionDao.save(transaction(good, 5.0, TransactionType.TRANSFER, to = missing))
        val before = useCase.generateJsonBackup()

        useCase.resolveOrphanTransfers(preview, OrphanTransferChoice.DELETE, null) shouldBe null

        useCase.generateJsonBackup() shouldBe before
        tempFolder.root.resolve("pre-restore").listFiles()!!.size shouldBe 1
    }

    private val day = Instant.parse("2026-02-01T10:00:00Z")

    private val workTag = TagEntity(
        id = UUID(7, 7),
        name = "Work",
        description = null,
        color = 0,
        icon = null,
        orderNum = 0.0,
        dateTime = Instant.EPOCH,
        isDeleted = false,
        lastSyncedTime = Instant.EPOCH,
    )

    private fun tag(transaction: UUID) = TagAssociationEntity(
        tagId = UUID(7, 7),
        associatedId = transaction,
        lastSyncedTime = Instant.EPOCH,
        isDeleted = false,
    )

    @Test
    fun `an account that cannot be imported fails the restore when a transaction depends on it`() = runTest {
        accountDao.save(account("Cash"))
        val before = useCase.generateJsonBackup()
        val broken = account("Deleted").copy(isDeleted = true)

        val result = useCase.importJson(
            backup(FernWalletCompleteData(accounts = listOf(broken), transactions = listOf(transaction(broken, 1.0))))
        )

        result.failure shouldBe ImportFailure.CORRUPTED
        useCase.generateJsonBackup() shouldBe before
    }

    @Test
    fun `an account with a blank name imports with its transactions, under a label`() = runTest {
        val unnamed = account(" ")

        useCase.importJson(
            backup(FernWalletCompleteData(accounts = listOf(unnamed), transactions = listOf(transaction(unnamed, 4.0))))
        ).failure shouldBe null

        accountDao.findAll().single().name shouldBe " " // kept as it was; only screens show a label
        balance(accountDao.findAll().single().id) shouldBe -4.0
    }

    @Test
    fun `a missing currency means the wallet base currency when matching`() = runTest {
        settingsDao.save(SettingsEntity(Theme.DARK, "INR", 0.0, ""))
        val existing = AccountEntity(name = "Savings", currency = null, color = 0).also { accountDao.save(it) }
        val incoming = AccountEntity(name = "Savings", currency = "INR", color = 0)

        useCase.importJson(backup(FernWalletCompleteData(accounts = listOf(incoming)))).failure shouldBe null

        // A missing currency means the wallet's base currency, so these are the same account.
        accountDao.findAll().map { it.id } shouldBe listOf(existing.id)
    }

    @Test
    fun `an account without a currency keeps the backup's base currency, not the wallet's`() = runTest {
        settingsDao.save(SettingsEntity(Theme.DARK, "USD", 0.0, ""))
        val inherits = AccountEntity(name = "Cash", currency = null, color = 0)

        useCase.importJson(
            backup(
                FernWalletCompleteData(
                    accounts = listOf(inherits),
                    transactions = listOf(transaction(inherits, 25.0)),
                    settings = listOf(SettingsEntity(Theme.DARK, "EUR", 0.0, "")),
                )
            )
        ).failure shouldBe null

        // Before the fix it was pinned to USD, the wallet's currency before the restore, holding EUR amounts.
        accountDao.findAll().single().currency shouldBe "EUR"
        settingsDao.findFirst().currency shouldBe "EUR"
    }
}
