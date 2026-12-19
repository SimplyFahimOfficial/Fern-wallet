@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.uitests

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.insights.InsightsRepository
import com.fernwallet.domain.budget.BudgetDefinition
import com.fernwallet.domain.budget.BudgetPeriod
import com.fernwallet.domain.budget.BudgetProgressUseCase
import com.fernwallet.domain.budget.BudgetStatus
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * NEW-08 on real SQLite: a database from the last release (built from Room's exported v133 schema, as a device would
 * have it) opens at v134 with every budget intact and monthly; and the progress of budgets by period, with history,
 * converted currencies, a missing rate, transfers and a write after the first load.
 */
@RunWith(AndroidJUnit4::class)
class BudgetPeriodsRoomTest {
    private var db: FernRoomDatabase? = null

    @After
    fun close() {
        db?.close()
    }

    // ---- the migration, the way production runs it ----

    private fun createV133(file: File) {
        val schema = Json.parseToJsonElement(
            File("../../data/core/schemas/com.fernwallet.data.db.FernRoomDatabase/133.json").readText()
        ).jsonObject["database"]!!.jsonObject
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        schema["entities"]!!.jsonArray.map { it.jsonObject }.forEach { entity ->
            val table = entity["tableName"]!!.jsonPrimitive.content
            raw.execSQL(entity["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            entity["indices"]?.jsonArray?.forEach {
                raw.execSQL(it.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
        }
        schema["setupQueries"]!!.jsonArray.forEach { raw.execSQL(it.jsonPrimitive.content) }
        raw.execSQL(
            "INSERT INTO budgets (name, amount, categoryIdsSerialized, accountIdsSerialized, isSynced, isDeleted, orderId, id) " +
                "VALUES ('Food', 300.0, 'c1', NULL, 0, 0, 1.0, '00000000-0000-0000-0000-000000000001')"
        )
        raw.execSQL(
            "INSERT INTO budgets (name, amount, categoryIdsSerialized, accountIdsSerialized, isSynced, isDeleted, orderId, id) " +
                "VALUES ('Total', 1000.0, NULL, NULL, 1, 0, 2.0, '00000000-0000-0000-0000-000000000002')"
        )
        raw.version = 133
        raw.close()
    }

    @Test
    fun `budgets of the last release open at 134 as the same monthly budgets`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = context.getDatabasePath("budget-migration.db").also {
            it.parentFile?.mkdirs()
        it.delete()
        }
        createV133(file)

        val opened = Room.databaseBuilder(context, FernRoomDatabase::class.java, "budget-migration.db")
            .addMigrations(*FernRoomDatabase.migrations())
            .allowMainThreadQueries()
            .build()
        db = opened

        val budgets = opened.budgetDao.findAll()
        budgets.map { it.name } shouldBe listOf("Food", "Total")
        budgets.map { it.amount } shouldBe listOf(300.0, 1000.0)
        budgets.map { it.categoryIdsSerialized } shouldBe listOf("c1", null)
        budgets.map { it.isSynced } shouldBe listOf(false, true)
        budgets.map { it.period } shouldBe listOf("MONTH", "MONTH")
        budgets.map { it.createdAt } shouldBe listOf(null, null)
        // and the new fields work: a week budget with a creation time reads back
        val week = BudgetEntity("Coffee", 20.0, null, null, orderId = 3.0, period = "WEEK", createdAt = Instant.EPOCH)
        opened.writeBudgetDao.save(week)
        opened.budgetDao.findById(week.id) shouldBe week
    }

    // ---- progress ----

    private val now = Instant.parse("2026-12-10T10:00:00Z") // a Thursday
    private val clock = object : TimeProvider {
        override fun getZoneId(): ZoneId = ZoneOffset.UTC
        override fun utcNow(): Instant = now
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val euro = AccountEntity(name = "Euro", currency = "EUR", color = 0)
    private val yen = AccountEntity(name = "Yen", currency = "JPY", color = 0)
    private val food = UUID.randomUUID()

    private fun open(): FernRoomDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build().also { db = it }
    }

    private fun expense(account: AccountEntity, amount: Double, date: String, category: UUID? = food, type: TransactionType = TransactionType.EXPENSE) =
        TransactionEntity(
            account.id,
            type,
            amount,
            categoryId = category,
            dateTime = Instant.parse("${date}T09:00:00Z")
        )

    private fun useCase(database: FernRoomDatabase) = BudgetProgressUseCase(
        insights = InsightsRepository(database, database.insightsDao, TestDispatchersProvider),
        accountDao = database.accountDao,
        settingsDao = database.settingsDao,
        exchangeRatesDao = database.exchangeRatesDao,
        transactionRunner = RoomDbTransactionRunner(database),
        timeProvider = clock,
    )

    private fun definition(period: BudgetPeriod, limit: String, categories: Set<UUID> = emptySet(), createdAt: Instant? = null) =
        BudgetDefinition(UUID.randomUUID(), BigDecimal(limit), period, emptySet(), categories, createdAt)

    @Test
    fun `monthly, weekly and yearly budgets each see their own period and the finished ones before it`(): Unit = runBlocking {
        val database = open()
        database.writeSettingsDao.save(SettingsEntity(Theme.AUTO, "USD", 0.0, ""))
        database.writeAccountDao.saveMany(listOf(wallet, euro, yen))
        database.writeExchangeRatesDao.save(ExchangeRateEntity("USD", "EUR", 0.5))
        database.writeTransactionDao.saveMany(
            listOf(
                expense(wallet, 40.0, "2026-12-02"), expense(wallet, 10.0, "2026-12-08"), // this month; this week: 10
                expense(euro, 10.0, "2026-12-09"), // 20 USD, this week
                expense(wallet, 90.0, "2026-11-20"), expense(wallet, 130.0, "2026-10-15"), // earlier months
                expense(wallet, 70.0, "2026-12-03", category = null), // uncategorised
                expense(yen, 5000.0, "2026-12-04"), // no rate
                expense(wallet, 999.0, "2026-12-05", type = TransactionType.INCOME), // not spending
                expense(wallet, 888.0, "2026-12-06", type = TransactionType.TRANSFER),
            )
        )
        val month = definition(BudgetPeriod.MONTH, "100", categories = setOf(food))
        val week = definition(BudgetPeriod.WEEK, "25")
        val year = definition(BudgetPeriod.YEAR, "5000")

        val progress = useCase(
            database
        ).load(listOf(month, week, year), "USD", startDayOfMonth = 1, firstDayOfWeek = DayOfWeek.MONDAY)

        // food this month: 40 + 10 + 20 (euro at 0.5); the yen expense is food too, left out for want of a rate
        progress.getValue(month.id).current.spent.compareTo(BigDecimal(70)) shouldBe 0
        progress.getValue(month.id).current.leftOut shouldBe listOf("JPY")
        progress.getValue(month.id).current.status shouldBe BudgetStatus.Within
        progress.getValue(month.id).history.map { it.spent.compareTo(BigDecimal.ZERO) > 0 } shouldBe
            listOf(true, true, false, false, false, false) // Nov 90, Oct 130, then nothing
        // November (90) is within the limit of 100, October (130) is over
        progress.getValue(month.id).history.take(2).map { it.status } shouldBe listOf(BudgetStatus.Within, BudgetStatus.Over)
        // this week (Mon Dec 7 to Sun Dec 13): every expense of any category, 10 + 20
        progress.getValue(week.id).current.spent.compareTo(BigDecimal(30)) shouldBe 0
        progress.getValue(week.id).current.status shouldBe BudgetStatus.Over
        progress.getValue(week.id).history.size shouldBe 6
        // this year: everything spent in 2026 that counts
        progress.getValue(year.id).history.size shouldBe 3
        progress.getValue(year.id).current.spent.compareTo(BigDecimal(40 + 10 + 20 + 90 + 130 + 70)) shouldBe 0
    }

    @Test
    fun `a budget made this month has no history, and a write shows in the next load`(): Unit = runBlocking {
        val database = open()
        database.writeSettingsDao.save(SettingsEntity(Theme.AUTO, "USD", 0.0, ""))
        database.writeAccountDao.save(wallet)
        database.writeTransactionDao.saveMany(
            listOf(expense(wallet, 10.0, "2026-12-02"), expense(wallet, 500.0, "2026-11-02"))
        )
        val fresh = definition(BudgetPeriod.MONTH, "100", createdAt = Instant.parse("2026-12-05T00:00:00Z"))
        val useCase = useCase(database)

        val first = useCase.load(listOf(fresh), "USD", 1, DayOfWeek.MONDAY).getValue(fresh.id)
        first.history shouldBe emptyList()
        first.current.spent.compareTo(BigDecimal(10)) shouldBe 0

        database.writeTransactionDao.save(expense(wallet, 95.0, "2026-12-06"))
        val second = useCase.load(listOf(fresh), "USD", 1, DayOfWeek.MONDAY).getValue(fresh.id)

        second.current.spent.compareTo(BigDecimal(105)) shouldBe 0
        second.current.status shouldBe BudgetStatus.Over
    }

    @Test
    fun `a month starting on the 15th counts from the 15th`(): Unit = runBlocking {
        val database = open()
        database.writeSettingsDao.save(SettingsEntity(Theme.AUTO, "USD", 0.0, ""))
        database.writeAccountDao.save(wallet)
        // now is Dec 10: the period began on Nov 15
        database.writeTransactionDao.saveMany(
            listOf(
                expense(wallet, 5.0, "2026-11-14"),
                expense(wallet, 7.0, "2026-11-15"),
                expense(wallet, 11.0, "2026-12-14"),
                expense(wallet, 13.0, "2026-12-15")
            )
        )
        val month = definition(BudgetPeriod.MONTH, "100")

        val result = useCase(database).load(listOf(month), "USD", 15, DayOfWeek.MONDAY).getValue(month.id)

        result.current.spent.compareTo(BigDecimal(18)) shouldBe 0 // Nov 15 and Dec 14, not Nov 14 or Dec 15
        result.history.first().spent.compareTo(BigDecimal(5)) shouldBe 0
    }
}
