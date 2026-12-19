@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.AccountTypeAsset
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import com.fernwallet.data.db.entity.CreditCardEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.LoanEntity
import com.fernwallet.data.db.entity.LoanRecordEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.insights.InsightsRepository
import com.fernwallet.data.model.LoanType
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.CreditCardMapper
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.domain.insights.InsightsSpan
import com.fernwallet.domain.insights.InsightsUseCase
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.legacy.domain.ledger.ledgerSnapshot
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * NEW-03 on real SQLite: every month-end figure of the trends against an independent path: the ledger's own
 * functions over the transaction history cut at that month end, and `Ledger.load` for each month's income and
 * expense. A card with an opening outstanding, a card and an account hidden from the balance, a currency
 * without a rate, transfers across currencies, planned payments, a settled transaction dated in the future,
 * loans, and a write after the first load.
 */
@RunWith(AndroidJUnit4::class)
class InsightsRoomTest {
    private lateinit var db: FernRoomDatabase
    private val now = Instant.parse("2026-12-10T10:00:00Z")
    private val clock = object : TimeProvider {
        override fun getZoneId(): ZoneId = ZoneOffset.UTC
        override fun utcNow(): Instant = now
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }

    private val wallet = account("Wallet", "USD", 1.0)
    private val euro = account("Euro", "EUR", 2.0)
    private val yen = account("Yen", "JPY", 3.0)
    private val savings = account("Savings", "USD", 4.0, included = false)
    private val card = account("Card", "USD", 5.0, type = AccountTypeCreditCard)
    private val hiddenCard = account("Hidden card", "USD", 6.0, type = AccountTypeCreditCard, included = false)
    private val all = listOf(wallet, euro, yen, savings, card, hiddenCard)

    @Before
    fun seed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        runBlocking {
            db.writeSettingsDao.save(SettingsEntity(Theme.AUTO, "USD", 0.0, ""))
            db.writeAccountDao.saveMany(all)
            db.writeExchangeRatesDao.save(ExchangeRateEntity(baseCurrency = "USD", currency = "EUR", rate = 0.9))
            db.writeCreditCardDao.saveMany(
                listOf(card, hiddenCard).map {
                    CreditCardEntity(
                        accountId = it.id,
                        openingOutstanding = if (it == card) 200.0 else 0.0,
                        openingDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
                    )
                }
            )
            db.writeTransactionDao.saveMany(
                listOf(
                    income(wallet, 1000.0, "2026-06-05"), expense(wallet, 100.0, "2026-06-10"),
                    income(euro, 200.0, "2026-06-12"), income(yen, 5000.0, "2026-06-12"),
                    expense(wallet, 50.0, "2026-09-02"),
                    transfer(wallet, euro, 100.0, 85.0, "2026-09-03"), // a fee: 85 EUR, not 90
                    expense(card, 30.0, "2026-10-04"), expense(hiddenCard, 7.0, "2026-10-05"),
                    income(wallet, 500.0, "2026-11-02"), expense(euro, 18.0, "2026-11-20"),
                    income(savings, 300.0, "2026-11-21"),
                    transfer(wallet, card, 60.0, 60.0, "2026-11-25"), // paying the card
                    expense(wallet, 25.0, "2026-12-02"),
                    expense(wallet, 999.0, "2026-12-20"), // settled but dated after now: in no figure
                    planned(wallet, TransactionType.EXPENSE, 40.0, "2026-12-20"),
                    planned(wallet, TransactionType.INCOME, 10.0, "2026-11-28"), // overdue
                    planned(wallet, TransactionType.EXPENSE, 77.0, "2027-03-01"), // past the 30 days
                )
            )
        }
    }

    @After
    fun close() = db.close()

    @Test
    fun `each month end equals the ledger's balances at that date, and each month's flow the ledger's period`(): Unit =
        runBlocking {
            val result = useCase().load(InsightsSpan.SixMonths, 1, "USD")

            result.series.points.size shouldBe 6
            val history = transactionRepository.findAll().filter { it.settled }
            val accounts = accountRepository.findAll()
            val rates = db.exchangeRatesDao.findAllRates().associate { (it.baseCurrency to it.currency) to it.toLegacyDomain() }
            result.series.points.forEach { point ->
                val end = point.bucket.end.minusMillis(1)
                val atEnd = ledgerSnapshot(
                    baseCurrency = "USD",
                    accounts = accounts,
                    history = history.filter { it.time <= end },
                    period = emptyList(),
                    openingOutstanding = if (end >= Instant.parse("2026-09-01T00:00:00Z")) {
                        mapOf(
                            card.id.asAccountId() to BigDecimal(200)
                        )
                    } else {
                        emptyMap()
                    },
                    rates = rates,
                )
                near(point.netWorth, atEnd.balance().amount)
                val period = ledger().load("USD", ClosedTimeRange(point.bucket.start, end))
                near(point.income, period.income().amount)
                near(point.expenses, period.expense().amount)
            }
            // The last point is today's balance, the same number Home shows.
            near(result.series.points.last().netWorth, ledger().load("USD").balance().amount)
            result.series.missingRates shouldBe listOf("JPY")
            result.series.convertedAtCurrentRates shouldBe true
        }

    @Test
    fun `planned payments change only the projection, within the next 30 days and overdue ones`(): Unit = runBlocking {
        val result = useCase().load(InsightsSpan.SixMonths, 1, "USD")

        near(result.plannedImpact, BigDecimal(-30)) // -40 due Dec 20, +10 overdue; the one in March is later
        near(result.netWorthAfterPlanned, result.series.points.last().netWorth - BigDecimal(30))
    }

    @Test
    fun `all history starts at the first transaction and three previous months are averaged by category`(): Unit =
        runBlocking {
            val food = java.util.UUID.randomUUID()
            db.writeTransactionDao.saveMany(
                listOf(
                    expense(wallet, 90.0, "2026-09-10", food),
                    expense(wallet, 30.0, "2026-10-10", food),
                    expense(wallet, 60.0, "2026-11-10", food),
                    expense(wallet, 100.0, "2026-12-03", food),
                    expense(euro, 9.0, "2026-12-04", food), // 10 USD
                )
            )

            val result = useCase().load(InsightsSpan.AllHistory, 1, "USD")

            result.series.points.size shouldBe 7 // June to December
            val top = result.categories.rows.first { it.categoryId == food }
            near(top.current, BigDecimal(110))
            near(top.average!!, BigDecimal(60)) // (90 + 30 + 60) / 3
            result.categories.periodsAveraged shouldBe 3
        }

    @Test
    fun `loans add what is still owed, and a write after the first load shows in the next`(): Unit = runBlocking {
        val first = useCase().load(InsightsSpan.SixMonths, 1, "USD")
        val loan = LoanEntity(
            name = "Bank",
            amount = 1000.0,
            type = LoanType.BORROW,
            accountId = wallet.id,
            dateTime = LocalDateTime.of(2026, 10, 15, 9, 0),
        )
        db.writeLoanDao.save(loan)
        db.writeLoanRecordDao.save(
            LoanRecordEntity(
                loanId = loan.id,
                amount = 300.0,
                dateTime = Instant.parse("2026-11-15T09:00:00Z"),
                loanRecordType = LoanRecordType.DECREASE,
            )
        )
        db.writeLoanRecordDao.save(
            LoanRecordEntity(
                loanId = loan.id,
                amount = 12.0,
                dateTime = Instant.parse("2026-11-16T09:00:00Z"),
                interest = true
            )
        )
        db.writeTransactionDao.save(income(wallet, 1.0, "2026-12-05")) // a write: the cached figures must change

        val second = useCase().load(InsightsSpan.SixMonths, 1, "USD")

        // Oct: the loan is taken; Nov: 300 repaid, interest changes nothing owed; Dec: 700 owed.
        near(second.series.points[3].liabilities - first.series.points[3].liabilities, BigDecimal(1000))
        near(second.series.points[4].liabilities - first.series.points[4].liabilities, BigDecimal(700))
        near(second.series.points[5].liabilities - first.series.points[5].liabilities, BigDecimal(700))
        near(second.series.points.last().income - first.series.points.last().income, BigDecimal(1)) // the write
    }

    // ---- wiring ----

    private fun useCase(): InsightsUseCase = InsightsUseCase(
        insights = insights,
        accountDao = db.accountDao,
        settingsDao = db.settingsDao,
        creditCards = creditCards,
        loanDao = db.loanDao,
        loanRecordDao = db.loanRecordDao,
        exchangeRatesDao = db.exchangeRatesDao,
        transactionRunner = RoomDbTransactionRunner(db),
        timeProvider = clock,
    )

    private val insights by lazy { InsightsRepository(db, db.insightsDao, TestDispatchersProvider) }
    private val creditCards by lazy {
        CreditCardRepository(
            dao = db.creditCardDao,
            writeDao = db.writeCreditCardDao,
            mapper = CreditCardMapper(),
            dataObserver = DataObserver(),
            dispatchersProvider = TestDispatchersProvider,
            transactionRunner = RoomDbTransactionRunner(db),
        )
    }
    private val currencies by lazy { CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider) }
    private val accountRepository by lazy {
        AccountRepository(
            mapper = AccountMapper(currencies),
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

    private fun ledger(): Ledger {
        val runner = RoomDbTransactionRunner(db)
        return Ledger(
            accountMapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            settingsDao = db.settingsDao,
            transactionDao = db.transactionDao,
            transactionMapper = transactionMapper,
            creditCardRepository = creditCards,
            exchangeRatesDao = db.exchangeRatesDao,
            transactionRunner = runner,
            dispatchers = TestDispatchersProvider,
            timeProvider = clock,
            timeConverter = TestTimeConverter(),
        )
    }

    private fun near(actual: BigDecimal, expected: BigDecimal) {
        ((actual - expected).abs() < BigDecimal("0.000001")) shouldBe true
    }

    private fun java.util.UUID.asAccountId() = com.fernwallet.data.model.AccountId(this)

    // ---- fixtures ----

    private fun at(date: String): Instant = Instant.parse("${date}T09:00:00Z")

    private fun account(name: String, currency: String, order: Double, type: String = AccountTypeAsset, included: Boolean = true) =
        AccountEntity(
            name = name,
            currency = currency,
            color = 0,
            orderNum = order,
            type = type,
            includeInBalance = included
        )

    private fun income(account: AccountEntity, amount: Double, date: String) =
        TransactionEntity(account.id, TransactionType.INCOME, amount, dateTime = at(date))

    private fun expense(account: AccountEntity, amount: Double, date: String, category: java.util.UUID? = null) =
        TransactionEntity(account.id, TransactionType.EXPENSE, amount, categoryId = category, dateTime = at(date))

    private fun transfer(from: AccountEntity, to: AccountEntity, amount: Double, toAmount: Double, date: String) =
        TransactionEntity(
            from.id,
            TransactionType.TRANSFER,
            amount,
            toAccountId = to.id,
            toAmount = toAmount,
            dateTime = at(date)
        )

    private fun planned(account: AccountEntity, type: TransactionType, amount: Double, due: String) =
        TransactionEntity(account.id, type, amount, dueDate = at(due))
}
