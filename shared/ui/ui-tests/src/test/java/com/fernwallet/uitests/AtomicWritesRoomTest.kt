package com.fernwallet.uitests

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.Toaster
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.legacy.datamodel.LoanRecord
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateLoanRecordData
import com.fernwallet.navigation.Navigation
import com.fernwallet.wallet.domain.deprecated.logic.CategoryCreator
import com.fernwallet.wallet.domain.deprecated.logic.LoanRecordCreator
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateCategoryData
import io.mockk.every
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.mapper.CategoryMapper
import com.fernwallet.domain.usecase.csv.ExportCsvUseCase
import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import com.fernwallet.legacy.domain.deprecated.logic.csv.CSVImporter
import com.fernwallet.wallet.domain.deprecated.logic.csv.CSVMapper
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.PreRestoreSnapshots
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.read.InvalidTransactionCounts
import com.fernwallet.data.db.dao.read.UserDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.media.AccountMediaFiles
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.legacy.WipeState
import com.fernwallet.data.backup.ImportFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import java.nio.file.Files
import com.fernwallet.ui.R
import com.fernwallet.ui.undo.UndoController
import com.fernwallet.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardNotifications
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/** PR-02 on real Room (Robolectric): multi-step writes roll back together, and wipes finish. */
@RunWith(AndroidJUnit4::class)
class AtomicWritesRoomTest {
    private lateinit var context: Context
    private lateinit var db: FernRoomDatabase
    private val toaster = mockk<Toaster>(relaxed = true)
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val oneTimeRule = PlannedPaymentRuleEntity(
        startDate = Instant.EPOCH,
        intervalN = 1,
        intervalType = null,
        oneTime = true,
        type = TransactionType.EXPENSE,
        accountId = wallet.id,
        amount = 9.0,
    )
    private val planned = TransactionEntity(
        wallet.id,
        TransactionType.EXPENSE,
        9.0,
        dueDate = Instant.EPOCH,
        recurringRuleId = oneTimeRule.id,
    )
    private val clock = object : TimeProvider {
        override fun getZoneId(): ZoneId = ZoneOffset.UTC
        override fun utcNow(): Instant = Instant.parse("2026-12-01T10:00:00Z")
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(utcNow(), ZoneOffset.UTC)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }

    @Before
    fun createDb() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
    }

    @After
    fun closeDb() {
        db.close()
    }

    private val accountRepository by lazy {
        AccountRepository(
            mapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = mockk(relaxed = true),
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

    private fun plannedPayments(ruleWriter: WritePlannedPaymentRuleDao = db.writePlannedPaymentRuleDao) =
        PlannedPaymentsLogic(
            plannedPaymentRuleDao = db.plannedPaymentRuleDao,
            transactionDao = db.transactionDao,
            settingsDao = db.settingsDao,
            exchangeRatesLogic = mockk(),
            accountDao = db.accountDao,
            transactionMapper = transactionMapper,
            plannedPaymentRuleWriter = ruleWriter,
            transactionRepository = transactionRepository,
            transactionWriter = db.writeTransactionDao,
            timeProvider = clock,
            transactionRunner = RoomDbTransactionRunner(db),
            toaster = toaster,
            undoController = UndoController(),
            dataObserver = DataObserver(),
            notifications = CreditCardNotifications(context, SharedPrefs(context)),
        )

    private suspend fun givenPlannedPayment() {
        db.writeAccountDao.save(wallet)
        db.writePlannedPaymentRuleDao.save(oneTimeRule)
        db.writeTransactionDao.save(planned)
    }

    @Test
    fun payingFailsHalfWay_nothingIsPaidAndTheRuleStays(): Unit = runBlocking {
        givenPlannedPayment()
        val killed = object : WritePlannedPaymentRuleDao by db.writePlannedPaymentRuleDao {
            override suspend fun deleteById(id: UUID) = error("disk full")
        }
        var updated = false

        plannedPayments(killed).payOrGet(transactionRepository.findAll().single()) { updated = true }

        db.transactionDao.findById(planned.id) shouldBe planned
        db.plannedPaymentRuleDao.findById(oneTimeRule.id) shouldBe oneTimeRule
        updated shouldBe false
        coVerify { toaster.show(R.string.save_failed) }
    }

    @Test
    fun payingTwiceFromAStaleList_paysOnce(): Unit = runBlocking {
        givenPlannedPayment()
        val stale = transactionRepository.findAll().single()
        val logic = plannedPayments()

        logic.payOrGet(stale) {}
        val paid = db.transactionDao.findById(planned.id)!!
        logic.payOrGet(stale) {}
        logic.payOrGet(listOf(stale), skipTransaction = true) {}

        db.transactionDao.findById(planned.id) shouldBe paid
        paid.dateTime shouldBe clock.utcNow()
        paid.paidForDateTime shouldBe planned.dueDate
        db.plannedPaymentRuleDao.findById(oneTimeRule.id) shouldBe null
    }

    @Test
    fun payingAStaleCopy_keepsTheStoredEdit(): Unit = runBlocking {
        givenPlannedPayment()
        val stale = transactionRepository.findAll().single()
        db.writeTransactionDao.save(planned.copy(amount = 12.0, title = "Edited"))

        plannedPayments().payOrGet(stale) {}

        db.transactionDao.findById(planned.id)!!.let {
            it.amount shouldBe 12.0
            it.title shouldBe "Edited"
            it.dateTime shouldBe clock.utcNow()
        }
    }

    @Test
    fun invalidRows_areCountedByReasonAndNothingElse(): Unit = runBlocking {
        val unnamed = AccountEntity(name = " ", currency = "USD", color = 0)
        db.writeAccountDao.saveMany(listOf(wallet, unnamed))
        val gone = UUID.randomUUID()
        db.writeTransactionDao.saveMany(
            listOf(
                TransactionEntity(wallet.id, TransactionType.EXPENSE, 5.0, dateTime = Instant.EPOCH),
                TransactionEntity(wallet.id, TransactionType.EXPENSE, 0.0, dateTime = Instant.EPOCH),
                TransactionEntity(wallet.id, TransactionType.INCOME, -3.0, dateTime = Instant.EPOCH),
                TransactionEntity(wallet.id, TransactionType.INCOME, 3.0),
                TransactionEntity(gone, TransactionType.EXPENSE, 3.0, dateTime = Instant.EPOCH),
                TransactionEntity(wallet.id, TransactionType.TRANSFER, 3.0, wallet.id, dateTime = Instant.EPOCH),
                // Readable (a blank name is only a label), left to orphan recovery, or deleted: not counted.
                TransactionEntity(unnamed.id, TransactionType.INCOME, 3.0, dateTime = Instant.EPOCH),
                TransactionEntity(wallet.id, TransactionType.TRANSFER, 3.0, unnamed.id, dateTime = Instant.EPOCH),
                TransactionEntity(gone, TransactionType.TRANSFER, 3.0, wallet.id, dateTime = Instant.EPOCH),
                TransactionEntity(wallet.id, TransactionType.EXPENSE, 0.0, isDeleted = true),
            )
        )

        db.transactionDao.countInvalid() shouldBe InvalidTransactionCounts(
            nonPositiveAmount = 2,
            missingDate = 1,
            missingAccount = 1,
            selfTransfer = 1,
        )
    }

    // ---- Delete all data ----

    private val dataStoreScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = dataStoreScope) { File(context.filesDir, "test.preferences_pb") }
    }
    private val key = stringPreferencesKey("theme")

    @After
    fun closeDataStore() {
        dataStoreScope.cancel()
    }

    private fun backupDataUseCase() = BackupDataUseCase(
        accountDao = db.accountDao,
        budgetDao = db.budgetDao,
        categoryDao = db.categoryDao,
        loanRecordDao = db.loanRecordDao,
        loanDao = db.loanDao,
        plannedPaymentRuleDao = db.plannedPaymentRuleDao,
        settingsDao = db.settingsDao,
        transactionDao = db.transactionDao,
        transactionWriter = db.writeTransactionDao,
        sharedPrefs = SharedPrefs(context),
        accountWriter = db.writeAccountDao,
        accountMapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
        categoryWriter = db.writeCategoryDao,
        settingsWriter = db.writeSettingsDao,
        budgetWriter = db.writeBudgetDao,
        loanWriter = db.writeLoanDao,
        loanRecordWriter = db.writeLoanRecordDao,
        plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
        context = context,
        json = KotlinxSerializationModule.provideJson(),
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

    private fun logoutLogic(
        mediaFiles: AccountMediaFiles,
        userDao: UserDao = db.userDao,
        navigation: Navigation = mockk(relaxed = true),
    ) = LogoutLogic(
        context = context,
        sharedPrefs = SharedPrefs(context),
        navigation = navigation,
        dataStore = dataStore,
        backupDataUseCase = backupDataUseCase(),
        userDao = userDao,
        exchangeRatesWriter = db.writeExchangeRatesDao,
        mediaFiles = mediaFiles,
        undoController = UndoController(),
        autoBackup = mockk(relaxed = true),
    )

    private fun snapshot() = File(context.filesDir, "pre-restore/pre-restore-1.zip").apply {
        parentFile!!.mkdirs()
        writeText("x")
    }

    private val brokenMedia
        get() = mockk<AccountMediaFiles> { coEvery { deleteAll() } throws IllegalStateException("killed") }

    @Test
    fun wipeRollback_keepsRowsAndUndoCopiesAndLeavesNothingPending(): Unit = runBlocking {
        givenPlannedPayment()
        val undoCopy = snapshot()
        val failing = object : UserDao by db.userDao {
            override suspend fun deleteAll() = error("disk full")
        }
        val logic = logoutLogic(mockk(relaxed = true), userDao = failing)

        runCatching { logic.logout() }.isFailure shouldBe true

        db.transactionDao.findAll() shouldBe listOf(planned)
        db.accountDao.findAll() shouldBe listOf(wallet)
        undoCopy.exists() shouldBe true
        logic.state.value shouldBe null
        logic.finishInterruptedWipe() shouldBe false
        db.accountDao.findAll() shouldBe listOf(wallet)
    }

    @Test
    fun markerThatCantBeWritten_erasesNothing(): Unit = runBlocking {
        givenPlannedPayment()
        // A marker path that can't be created, as on a full or broken disk.
        Files.createSymbolicLink(
            BackupDataUseCase.wipeMarker(context).toPath(),
            File("/nonexistent-dir/marker").toPath(),
        )
        val logic = logoutLogic(mockk(relaxed = true))

        runCatching { logic.logout() }.isFailure shouldBe true

        db.accountDao.findAll() shouldBe listOf(wallet)
        logic.state.value shouldBe null
        BackupDataUseCase.wipeMarker(context).exists() shouldBe false
    }

    @Test
    fun committedWipeThatFailsLater_blocksImportsAndRemindersUntilFinished(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        val backup = backupDataUseCase().generateJsonBackup()
        SharedPrefs(context).putBoolean("some_pref", true)
        dataStore.edit { it[key] = "dark" }
        val cached = File(context.cacheDir, "receipt.jpg").apply { writeText("x") }
        val undoCopy = snapshot()

        val failed = logoutLogic(brokenMedia)
        runCatching { failed.logout() }.isFailure shouldBe true

        // The rows are gone; the rest is pending, and nothing may write or remind meanwhile.
        failed.state.value shouldBe WipeState.UNFINISHED
        db.transactionDao.findAll() shouldBe emptyList()
        db.plannedPaymentRuleDao.findAll() shouldBe emptyList()
        cached.exists() shouldBe true
        backupDataUseCase().importJson(backup).failure shouldBe ImportFailure.CANCELLED
        db.accountDao.findAll() shouldBe emptyList()
        LogoutLogic.unlessWiping(context) { "reminder" } shouldBe null

        val resumed = logoutLogic(mockk(relaxed = true))
        resumed.state.value shouldBe WipeState.RUNNING // shown from the first frame of the next start
        resumed.finishInterruptedWipe() shouldBe true

        resumed.state.value shouldBe null
        undoCopy.exists() shouldBe false
        cached.exists() shouldBe false
        SharedPrefs(context).has("some_pref") shouldBe false
        dataStore.data.first()[key] shouldBe null
        LogoutLogic.unlessWiping(context) { "reminder" } shouldBe "reminder"
        resumed.finishInterruptedWipe() shouldBe false
    }

    @Test
    fun consecutiveFailedWipes_stayPendingAndTheLastOneErasesEverything(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        runCatching { logoutLogic(brokenMedia).logout() }
        // Even a row written around the wipe screen (it can't be through the app) doesn't survive.
        db.writeAccountDao.save(wallet)
        val dbFails = object : UserDao by db.userDao {
            override suspend fun deleteAll() = error("disk full")
        }

        val second = logoutLogic(mockk(relaxed = true), userDao = dbFails)
        runCatching { second.finishInterruptedWipe() }.isFailure shouldBe true
        second.state.value shouldBe WipeState.UNFINISHED // was pending before, so it stays pending

        logoutLogic(mockk(relaxed = true)).finishInterruptedWipe() shouldBe true
        db.accountDao.findAll() shouldBe emptyList()
        BackupDataUseCase.wipeMarker(context).exists() shouldBe false
    }

    @Test
    fun concurrentWipesAndReminders_runOneAtATime(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        val mediaGate = CompletableDeferred<Unit>()
        val slowMedia = mockk<AccountMediaFiles> { coEvery { deleteAll() } coAnswers { mediaGate.await() } }

        val first = async(Dispatchers.IO) { logoutLogic(slowMedia).logout() }
        while (!BackupDataUseCase.wipeMarker(context).exists()) yield()
        val reminder = async(Dispatchers.IO) { LogoutLogic.unlessWiping(context) { "reminder" } }
        val second = async(Dispatchers.IO) { logoutLogic(mockk(relaxed = true)).logout() }
        delay(200)
        reminder.isCompleted shouldBe false
        second.isCompleted shouldBe false

        mediaGate.complete(Unit)
        first.await()
        second.await()
        // The reminder waited for the wipe(s) and then found no wipe pending.
        reminder.await() shouldBe "reminder"
        db.accountDao.findAll() shouldBe emptyList()
    }

    @Test
    fun workRequestedBeforeAWipe_isRefusedAfterIt(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        val requested = LogoutLogic.wipeCount.get() // a save or widget update that was already under way

        logoutLogic(mockk(relaxed = true)).logout()

        LogoutLogic.unlessWiping(context, requested) { "stale write" } shouldBe null
        LogoutLogic.unlessWiping(context, LogoutLogic.wipeCount.get()) { "new write" } shouldBe "new write"
    }

    @Test
    fun wipeGate_staysUpUntilTheBackStackIsReset(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        var gateWhenNavigating: WipeState? = null
        lateinit var logic: LogoutLogic
        val navigation = mockk<Navigation>(relaxed = true) {
            every { resetBackStack() } answers { gateWhenNavigating = logic.state.value }
        }
        logic = logoutLogic(mockk(relaxed = true), navigation = navigation)

        logic.logout()

        gateWhenNavigating shouldBe WipeState.RUNNING
        logic.state.value shouldBe null
    }

    @Test
    fun wipeWhoseCallerIsCancelled_stillLiftsTheGate(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slowMedia = mockk<AccountMediaFiles> {
            coEvery { deleteAll() } coAnswers {
                started.complete(Unit)
                release.await()
            }
        }
        val logic = logoutLogic(slowMedia)

        val caller = async(Dispatchers.IO) { logic.logout() }
        started.await()
        caller.cancel() // the screen that asked is gone
        release.complete(Unit)
        runCatching { caller.await() }

        logic.state.value shouldBe null
        BackupDataUseCase.wipeMarker(context).exists() shouldBe false
    }

    @Test
    fun createsAndEditsDuringAnUnfinishedWipe_writeNothing(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        val failed = logoutLogic(brokenMedia)
        runCatching { failed.logout() }
        var refreshed = false

        CategoryCreator(categoryRepository, failed).createCategory(
            CreateCategoryData("Food", androidx.compose.ui.graphics.Color.Red, null)
        ) { refreshed = true }
        val recordId = LoanRecordCreator(db.writeLoanRecordDao, failed).create(
            loanId = UUID.randomUUID(),
            data = CreateLoanRecordData(
                note = null,
                amount = 5.0,
                dateTime = Instant.EPOCH,
                loanRecordType = LoanRecordType.INCREASE,
            ),
        ) { refreshed = true }

        db.categoryDao.findAll() shouldBe emptyList()
        db.loanRecordDao.findAll() shouldBe emptyList()
        recordId shouldBe null
        refreshed shouldBe false
    }

    @Test
    fun loanRecordActionTakenBeforeAWipe_isRefusedAfterIt(): Unit = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        givenPlannedPayment()
        val record = LoanRecord(
            loanId = UUID.randomUUID(),
            amount = 5.0,
            dateTime = Instant.EPOCH,
            loanRecordType = LoanRecordType.INCREASE,
        )
        val acted = LogoutLogic.wipeCount.get() // the user tapped Save here; the work below runs later
        val logic = logoutLogic(mockk(relaxed = true))
        logic.logout()
        var refreshed = false
        val creator = LoanRecordCreator(db.writeLoanRecordDao, logic)

        creator.edit(record, acted) { refreshed = true }
        creator.create(
            loanId = record.loanId,
            data = CreateLoanRecordData(null, 5.0, Instant.EPOCH, loanRecordType = LoanRecordType.INCREASE),
            since = acted,
        ) { refreshed = true } shouldBe null

        db.loanRecordDao.findAll() shouldBe emptyList()
        refreshed shouldBe false
        // The same action taken after the wipe is a new wallet's own action and goes through.
        creator.edit(record) { refreshed = true }
        db.loanRecordDao.findAll().size shouldBe 1
    }

    @Test
    fun undoShownBeforeAWipe_isRefused(): Unit = runBlocking {
        val undo = UndoController()
        var restored = false
        undo.show(R.string.transaction_deleted) { restored = true }
        val message = undo.current!!

        undo.invalidateAll()
        undo.undo(message)

        restored shouldBe false
        undo.current shouldBe null
    }

    @Test
    fun accountWithABlankName_keepsItsTransactions(): Unit = runBlocking {
        val unnamed = AccountEntity(name = " ", currency = "USD", color = 0)
        db.writeAccountDao.save(unnamed)
        db.writeTransactionDao.saveMany(
            listOf(
                TransactionEntity(unnamed.id, TransactionType.INCOME, 10.0, dateTime = Instant.EPOCH),
                TransactionEntity(unnamed.id, TransactionType.EXPENSE, 3.0, dateTime = Instant.EPOCH),
            )
        )

        accountRepository.findAll().single().name shouldBe AccountMapper.UnnamedAccount
        transactionRepository.findAll().size shouldBe 2
    }

    // ---- CSV, through the real importer ----

    @Test
    @OptIn(ExperimentalStdlibApi::class)
    fun fernCsvExport_importsBackLosslessly(): Unit = runBlocking {
        val currencies = CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)
        db.writeSettingsDao.save(SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = ""))
        db.writeAccountDao.save(wallet)
        val original = TransactionEntity(
            wallet.id,
            TransactionType.EXPENSE,
            1234.5678,
            title = "C:\\Users\\me, \"quoted\"",
            description = "=1+1",
            dateTime = Instant.parse("2026-01-05T10:00:00Z"),
        )
        db.writeTransactionDao.save(original)
        val categories = categoryRepository
        val csv = ExportCsvUseCase(
            accountRepository = accountRepository,
            categoryRepository = categories,
            transactionRepository = transactionRepository,
            dispatchers = TestDispatchersProvider,
            fileSystem = mockk(),
            timeConverter = TestTimeConverter(),
            tagRepository = tagRepository,
        ).exportCsv { findAll() }
        db.writeTransactionDao.deleteAll()

        CSVImporter(
            settingsDao = db.settingsDao,
            accountDao = db.accountDao,
            categoryRepository = categories,
            transactionRepository = transactionRepository,
            transactionMapper = transactionMapper,
            accountRepository = accountRepository,
            currencyRepository = currencies,
            timeConverter = TestTimeConverter(),
        ).import(csv, CSVMapper().mapping(ImportType.FERN, csv.lineSequence().first())) {}

        db.transactionDao.findAll().single().let {
            it.title shouldBe original.title
            it.description shouldBe original.description
            it.amount shouldBe original.amount
            it.accountId shouldBe wallet.id
        }
    }

    /** A date that cannot be read used to become "one year ago" and was imported; now the row fails and is counted. */
    @Test
    @OptIn(ExperimentalStdlibApi::class)
    fun csvRowWithAnUnreadableDate_isRejectedNotImportedWithAMadeUpDate(): Unit = runBlocking {
        val currencies = CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)
        db.writeSettingsDao.save(SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = ""))
        db.writeAccountDao.save(wallet)
        db.writeTransactionDao.saveMany(
            listOf(
                TransactionEntity(
                    wallet.id,
                    TransactionType.EXPENSE,
                    10.0,
                    title = "GOODROW",
                    dateTime = Instant.parse("2026-01-05T10:00:00Z"),
                ),
                TransactionEntity(
                    wallet.id,
                    TransactionType.EXPENSE,
                    20.0,
                    title = "BADROW",
                    dateTime = Instant.parse("2026-01-06T10:00:00Z"),
                ),
            )
        )
        val exported = ExportCsvUseCase(
            accountRepository = accountRepository,
            categoryRepository = categoryRepository,
            transactionRepository = transactionRepository,
            dispatchers = TestDispatchersProvider,
            fileSystem = mockk(),
            timeConverter = TestTimeConverter(),
            tagRepository = tagRepository,
        ).exportCsv { findAll() }
        val isoDateTime = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}""")
        val csv = exported.lines().joinToString("\n") { line ->
            if ("BADROW" in line) line.replace(isoDateTime, "next tuesday-ish") else line
        }
        db.writeTransactionDao.deleteAll()

        val result = CSVImporter(
            settingsDao = db.settingsDao,
            accountDao = db.accountDao,
            categoryRepository = categoryRepository,
            transactionRepository = transactionRepository,
            transactionMapper = transactionMapper,
            accountRepository = accountRepository,
            currencyRepository = currencies,
            timeConverter = TestTimeConverter(),
        ).import(csv, CSVMapper().mapping(ImportType.FERN, csv.lineSequence().first())) {}

        db.transactionDao.findAll().map { it.title } shouldBe listOf("GOODROW")
        result.failedRows.size shouldBe 1
        result.failedRows.single().content.joinToString() shouldContain "BADROW"
    }
}
