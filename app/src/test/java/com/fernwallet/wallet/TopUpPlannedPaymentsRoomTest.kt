package com.fernwallet.wallet

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.PreRestoreSnapshots
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.planned.TopUpPlannedPaymentsUseCase
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.repository.TagRepository
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** FIN-04 on real Room: top-up is atomic and idempotent, and never undoes what the user did. */
@RunWith(AndroidJUnit4::class)
class TopUpPlannedPaymentsRoomTest {
    private class Clock(var now: Instant, var zone: ZoneId = ZoneId.of("UTC")) : TimeProvider {
        override fun getZoneId(): ZoneId = zone
        override fun utcNow(): Instant = now
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, zone)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }

    private lateinit var context: Context
    private lateinit var db: FernRoomDatabase
    private val clock = Clock(Instant.parse("2027-01-01T08:00:00Z"))
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        runBlocking { db.writeAccountDao.save(wallet) }
    }

    @After
    fun tearDown() = db.close()

    private fun topUp(writer: WriteTransactionDao = db.writeTransactionDao) = TopUpPlannedPaymentsUseCase(
        ruleDao = db.plannedPaymentRuleDao,
        transactionDao = db.transactionDao,
        transactionWriter = writer,
        transactionRunner = RoomDbTransactionRunner(db),
        timeProvider = clock,
    )

    private fun rule(
        start: String,
        n: Int? = 1,
        type: IntervalType? = IntervalType.MONTH,
        oneTime: Boolean = false,
        amount: Double = 10.0,
    ) = PlannedPaymentRuleEntity(
        startDate = Instant.parse(start),
        intervalN = n,
        intervalType = type,
        oneTime = oneTime,
        type = TransactionType.EXPENSE,
        accountId = wallet.id,
        amount = amount,
        title = "Rent",
    )

    private suspend fun save(rule: PlannedPaymentRuleEntity) = db.writePlannedPaymentRuleDao.save(rule)

    private suspend fun rows(rule: PlannedPaymentRuleEntity) =
        db.transactionDao.findAllOccurrencesByRuleId(rule.id).sortedBy { it.dueDate ?: it.paidForDateTime }

    private fun TransactionEntity.day() = (dueDate ?: paidForDateTime)!!.toString().take(10)

    private fun advance(days: Long) {
        clock.now = clock.now.plus(Duration.ofDays(days))
    }

    @Test
    fun aDailyRuleKeepsItsFutureAfterTheOldLimitOf72Days(): Unit = runBlocking {
        val daily = rule("2027-01-01T09:00:00Z", type = IntervalType.DAY).also { save(it) }
        topUp().topUpAll()
        rows(daily).size shouldBe 366 // a year ahead

        advance(73)
        topUp().topUpAll()

        val upcoming = rows(daily).filter { it.dueDate!! > clock.now }
        (upcoming.size >= 365) shouldBe true
        rows(daily).map { it.day() }.distinct().size shouldBe rows(daily).size
    }

    @Test
    fun aMonthlyRuleOnThe31stIsDueOnTheMonthEnds(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }

        topUp().topUpAll()

        rows(monthly).take(5).map { it.day() } shouldBe
            listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31")
        rows(monthly).size shouldBe 12 // through 1 January 2028
        rows(monthly).all { it.accountId == wallet.id && it.amount == 10.0 && it.title == "Rent" } shouldBe true
    }

    @Test
    fun runningTwiceOrConcurrentlyAddsNothing(): Unit = runBlocking {
        val weekly = rule("2027-01-04T09:00:00Z", type = IntervalType.WEEK).also { save(it) }
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        val useCase = topUp()

        val first = useCase.topUpAll()
        val before = rows(weekly) + rows(monthly)
        val again = (1..8).map { async(Dispatchers.IO) { useCase.topUpAll() } }.awaitAll()

        (first > 0) shouldBe true
        again shouldBe List(8) { 0 }
        rows(weekly) + rows(monthly) shouldBe before
    }

    @Test
    fun skippedAndPaidOccurrencesAreNeverRegenerated(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        topUp().topUpAll()
        val all = rows(monthly)
        val paid = all[0].copy(dueDate = null, paidForDateTime = all[0].dueDate, dateTime = clock.now)
        val skippedMiddle = all[1].copy(isDeleted = true)
        val skippedLast = all.last().copy(isDeleted = true)
        db.writeTransactionDao.saveMany(listOf(paid, skippedMiddle, skippedLast))
        val before = rows(monthly)

        advance(40)
        topUp().topUpAll()

        val after = rows(monthly)
        val ids = listOf(paid.id, skippedMiddle.id, skippedLast.id)
        after.filter { it.id in ids } shouldBe before.filter { it.id in ids }
        after.count { it.day() == all[1].day() } shouldBe 1 // the skipped ones aren't made again
        after.count { it.day() == all.last().day() } shouldBe 1
        after.take(before.size) shouldBe before
        after.drop(before.size).map { it.day() } shouldBe listOf("2028-01-31") // only the new horizon is added
    }

    @Test
    fun editingARuleRewritesItsDueRowsButKeepsPaidAndSkippedOnesAndUnchangedIds(): Unit = runBlocking {
        val rent = rule("2027-01-31T09:00:00Z").also { save(it) }
        val useCase = topUp()
        useCase.topUpAll()
        val all = rows(rent)
        val paid = all[0].copy(dueDate = null, paidForDateTime = all[0].dueDate, dateTime = clock.now)
        val skipped = all[1].copy(isDeleted = true)
        db.writeTransactionDao.saveMany(listOf(paid, skipped))

        useCase.rebuild(rent) // nothing changed: nothing is rewritten
        rows(rent) shouldBe all.map { if (it.id == paid.id) paid else if (it.id == skipped.id) skipped else it }

        val raised = rent.copy(amount = 12.5)
        save(raised)
        useCase.rebuild(raised)

        val after = rows(rent)
        after.first { it.id == paid.id } shouldBe paid
        after.first { it.id == skipped.id } shouldBe skipped
        val due = after.filter { it.dateTime == null && !it.isDeleted }
        due.all { it.amount == 12.5 } shouldBe true
        due.map { it.day() } shouldBe all.drop(2).map { it.day() } // the same dates, none lost or doubled
        due.map { it.id } shouldBe all.drop(2).map { it.id } // the rows themselves are kept: ids, and so reminders
    }

    @Test
    fun aRebuildNeverDropsOverdueRowsWhateverTheirNumber(): Unit = runBlocking {
        val daily = rule("2025-06-01T09:00:00Z", type = IntervalType.DAY).also { save(it) }
        // 550 overdue payments exist (the cap is 400): 1 Jun 2025 to 3 Dec 2026, today is 1 Jan 2027.
        val overdue = (0L until 550).map {
            TransactionEntity(
                wallet.id,
                TransactionType.EXPENSE,
                10.0,
                title = "Rent",
                recurringRuleId = daily.id,
                dueDate = Instant.parse("2025-06-01T09:00:00Z").plus(Duration.ofDays(it)),
            )
        }
        db.writeTransactionDao.saveMany(overdue)
        val useCase = topUp()

        useCase.rebuild(daily)
        rows(daily).filter { it.dueDate!! < clock.now } shouldBe overdue // same ids, same data

        val raised = daily.copy(amount = 12.5)
        save(raised)
        useCase.rebuild(raised)

        rows(daily).filter { it.dueDate!! < clock.now } shouldBe overdue // an edit doesn't rewrite what was due
        val future = rows(daily).filter { it.dueDate!! >= clock.now }
        future.size shouldBe 366
        future.all { it.amount == 12.5 } shouldBe true
    }

    @Test
    fun aTopUpOfAWalletWithManyOverdueRowsAddsOnlyTheBoundedCatchUp(): Unit = runBlocking {
        val daily = rule("2025-06-01T09:00:00Z", type = IntervalType.DAY).also { save(it) }
        val overdue = (0L until 550).map {
            TransactionEntity(
                wallet.id,
                TransactionType.EXPENSE,
                10.0,
                title = "Rent",
                recurringRuleId = daily.id,
                dueDate = Instant.parse("2025-06-01T09:00:00Z").plus(Duration.ofDays(it)),
            )
        }
        db.writeTransactionDao.saveMany(overdue)

        topUp().topUpAll()

        val added = rows(daily).filter { it !in overdue }
        // The last 12 before today; the 17 days before them stay a gap.
        added.count { it.dueDate!! < clock.now } shouldBe 12
        added.count { it.dueDate!! >= clock.now } shouldBe 366
        rows(daily).filter { it in overdue } shouldBe overdue
    }

    @Test
    fun changingTheScheduleRefillsTheFuture(): Unit = runBlocking {
        val monthly = rule("2027-01-04T09:00:00Z").also { save(it) }
        val useCase = topUp()
        useCase.topUpAll()
        val weekly = monthly.copy(intervalType = IntervalType.WEEK)
        save(weekly)

        useCase.rebuild(weekly)

        val due = rows(monthly).filter { it.dateTime == null }
        due.size shouldBe 52
        due.map { it.day() }.take(3) shouldBe listOf("2027-01-04", "2027-01-11", "2027-01-18")
    }

    @Test
    fun rowsAnOlderVersionGeneratedAreMatchedByDateNotByCount(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        // The old generator drifted (28 Mar, 28 Apr), kept its own rows, and a skipped Feb row was deleted.
        val legacy = listOf("2027-01-31T09:00:00Z", "2027-03-28T09:00:00Z", "2027-04-28T09:00:00Z").map {
            TransactionEntity(
                wallet.id,
                TransactionType.EXPENSE,
                10.0,
                dueDate = Instant.parse(it),
                recurringRuleId = monthly.id
            )
        }
        db.writeTransactionDao.saveMany(legacy)

        topUp().topUpAll()

        val after = rows(monthly)
        after.take(3) shouldBe legacy // kept as they were
        after.map { it.day() }.contains("2027-02-28") shouldBe false // the gap stays a gap
        after[3].day() shouldBe "2027-05-31" // continues from the exact anchor dates
        after.map { it.dueDate }.distinct().size shouldBe after.size
    }

    @Test
    fun aRuleWithoutRowsGetsAtMostAYearOfOverdueOnes(): Unit = runBlocking {
        val old = rule("2010-01-31T09:00:00Z", type = IntervalType.MONTH).also { save(it) } // 17 years ago
        val daily = rule("2020-01-01T09:00:00Z", type = IntervalType.DAY).also { save(it) }

        topUp().topUpAll()

        rows(old).count { it.dueDate!! < clock.now } shouldBe 12
        rows(daily).count { it.dueDate!! < clock.now } shouldBe 12
        (rows(daily).size <= TopUpPlannedPaymentsUseCase.MAX_PER_RULE) shouldBe true
    }

    @Test
    fun invalidIntervalsAndFutureOrOneTimeRules(): Unit = runBlocking {
        val zero = rule("2027-01-01T09:00:00Z", n = 0).also { save(it) }
        val negative = rule("2027-01-01T09:00:00Z", n = -2).also { save(it) }
        val noType = rule("2027-01-01T09:00:00Z", type = null).also { save(it) }
        val noStart = rule("2027-01-01T09:00:00Z").copy(startDate = null).also { save(it) }
        val oneTime = rule("2027-02-10T09:00:00Z", n = null, type = null, oneTime = true).also { save(it) }
        val future = rule("2028-06-30T09:00:00Z").also { save(it) }
        val useCase = topUp()

        useCase.topUpAll()
        useCase.topUpAll()

        listOf(zero, negative, noType, noStart).forEach { rows(it) shouldBe emptyList() }
        rows(oneTime).map { it.day() } shouldBe listOf("2027-02-10")
        rows(future).first().day() shouldBe "2028-06-30" // never earlier than its start
    }

    @Test
    fun aOneTimeRuleThatWasPaidOrSkippedIsNotCreatedAgain(): Unit = runBlocking {
        val oneTime = rule("2027-02-10T09:00:00Z", n = null, type = null, oneTime = true).also { save(it) }
        val useCase = topUp()
        useCase.topUpAll()
        val row = rows(oneTime).single()
        db.writeTransactionDao.save(row.copy(isDeleted = true))

        useCase.topUpAll()

        rows(oneTime).single().isDeleted shouldBe true
    }

    @Test
    fun localTimeAndDaylightSavingAreFollowedInTheUsersZone(): Unit = runBlocking {
        clock.zone = ZoneId.of("America/New_York")
        // 08:30 in New York is 13:30 UTC in winter and 12:30 UTC in summer.
        val rule = rule("2027-03-13T13:30:00Z", type = IntervalType.DAY).also { save(it) }
        clock.now = Instant.parse("2027-03-13T14:00:00Z")

        topUp().topUpAll()

        rows(rule).take(3).map { it.dueDate.toString() } shouldBe
            listOf("2027-03-13T13:30:00Z", "2027-03-14T12:30:00Z", "2027-03-15T12:30:00Z")
    }

    @Test
    fun aFailureHalfWayLeavesNothingChanged(): Unit = runBlocking {
        val first = rule("2027-01-31T09:00:00Z").also { save(it) }
        val second = rule("2027-01-04T09:00:00Z", type = IntervalType.WEEK).also { save(it) }
        var calls = 0
        val dying = object : WriteTransactionDao by db.writeTransactionDao {
            override suspend fun saveMany(value: List<TransactionEntity>) {
                if (++calls == 2) error("disk full")
                db.writeTransactionDao.saveMany(value)
            }
        }

        runCatching { topUp(dying).topUpAll() }.isFailure shouldBe true

        calls shouldBe 2
        rows(first) shouldBe emptyList()
        rows(second) shouldBe emptyList()
        (topUp().topUpAll() > 0) shouldBe true // and a later run still works
    }

    @Test
    fun aRestoredBackupKeepsSkippedOccurrencesSkippedAndTopsUpTheRest(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        topUp().topUpAll()
        val skipped = rows(monthly)[2].copy(isDeleted = true)
        db.writeTransactionDao.save(skipped)
        val backup = backupDataUseCase().generateJsonBackup()

        // A new device: the wallet is empty, then restored.
        withContext(Dispatchers.IO) { db.clearAllTables() }
        backupDataUseCase().importJson(backup).failure shouldBe null
        topUp().topUpAll()

        rows(monthly).count { it.id == skipped.id && it.isDeleted } shouldBe 1
        rows(monthly).count { it.day() == skipped.day() } shouldBe 1
        rows(monthly).size shouldBe 12
        db.transactionDao.findAll().none { it.id == skipped.id } shouldBe true // still hidden from every list
    }

    @Test
    fun aRestoredWalletWithoutRowsGetsItsRulesBack(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        val backup = backupDataUseCase().generateJsonBackup() // rules only, as an old backup of a wiped schedule

        withContext(Dispatchers.IO) { db.clearAllTables() }
        backupDataUseCase().importJson(backup).failure shouldBe null
        topUp().topUpAll()

        rows(monthly).size shouldBe 12
    }

    @Test
    fun deletingAnOccurrenceFromAScreenKeepsItDeleted(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        topUp().topUpAll()
        val last = rows(monthly).last()
        val repository = transactionRepository()

        val deleted = repository.deleteByIdRestorable(TransactionId(last.id))!!
        topUp().topUpAll()

        rows(monthly).count { it.day() == last.day() } shouldBe 1
        rows(monthly).last().isDeleted shouldBe true
        deleted.restore() // Undo: the exact row is back
        db.transactionDao.findById(last.id) shouldBe last
    }

    @Test
    fun deletingAllDataRemovesSkippedRowsToo_andNothingComesBackAfterwards(): Unit = runBlocking {
        val monthly = rule("2027-01-31T09:00:00Z").also { save(it) }
        topUp().topUpAll()
        db.writeTransactionDao.save(rows(monthly)[1].copy(isDeleted = true))
        db.transactionDao.findAllSkippedOccurrences().size shouldBe 1

        backupDataUseCase().deleteAllData {} shouldBe true

        db.transactionDao.findAllSkippedOccurrences() shouldBe emptyList()
        db.transactionDao.findAllOccurrencesByRuleId(monthly.id) shouldBe emptyList()
        topUp().topUpAll() shouldBe 0 // the rules went with it
    }

    @Test
    fun anImportedReminderSettingIsOneSettingsOffers_andAMissingOneChangesNothing(): Unit = runBlocking {
        val prefs = SharedPrefs(context)
        prefs.putInt(SharedPrefs.PLANNED_REMINDER_DAYS, 3)
        val backup = backupDataUseCase().generateJsonBackup()
        val key = "\"${SharedPrefs.PLANNED_REMINDER_DAYS}\":\"3\""
        (key in backup) shouldBe true

        fun restoreWith(value: String?): Int {
            val json = if (value == null) {
                backup.replace(
                    "$key,",
                    ""
                ).replace(key, "")
            } else {
                backup.replace(key, "\"${SharedPrefs.PLANNED_REMINDER_DAYS}\":\"$value\"")
            }
            runBlocking { withContext(Dispatchers.IO) { db.clearAllTables() } }
            runBlocking { backupDataUseCase().importJson(json).failure shouldBe null }
            return prefs.getInt(SharedPrefs.PLANNED_REMINDER_DAYS, -99)
        }

        restoreWith("7") shouldBe 7
        restoreWith("5") shouldBe 7 // not an option in Settings: ignored
        restoreWith("30") shouldBe 7
        restoreWith("-1") shouldBe -1
        restoreWith("abc") shouldBe -1
        restoreWith(null) shouldBe -1 // an older backup has none
    }

    private fun transactionRepository(): TransactionRepository {
        val accounts = AccountRepository(
            mapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = mockk(relaxed = true),
        )
        return TransactionRepository(
            mapper = com.fernwallet.data.repository.mapper.TransactionMapper(accounts),
            transactionDao = db.transactionDao,
            writeTransactionDao = db.writeTransactionDao,
            dispatchersProvider = TestDispatchersProvider,
            tagRepository = TagRepository(
                mapper = TagMapper(),
                tagDao = db.tagDao,
                tagAssociationDao = db.tagAssociationDao,
                writeTagDao = db.writeTagDao,
                writeTagAssociationDao = db.writeTagAssociationDao,
                dispatchersProvider = TestDispatchersProvider,
                memoFactory = fakeRepositoryMemoFactory(),
            ),
        )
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
}
