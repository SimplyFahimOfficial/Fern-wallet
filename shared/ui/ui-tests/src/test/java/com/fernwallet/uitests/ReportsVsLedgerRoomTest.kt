package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.AccountTypeAsset
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import com.fernwallet.data.db.entity.CreditCardEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.Transfer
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
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.legacy.domain.action.exchange.MissingExchangeRatesAct
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.legacy.domain.ledger.LedgerSnapshot
import com.fernwallet.reports.ReportFigures
import com.fernwallet.reports.amountForFilter
import com.fernwallet.reports.isInAccounts
import com.fernwallet.reports.reportFigures
import com.fernwallet.wallet.domain.action.exchange.ExchangeAct
import com.fernwallet.wallet.domain.action.transaction.CalcTrnsIncomeExpenseAct
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.math.MathContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * PR-10 Part C audit, finding 1: the figures Reports computes, against the ledger that Home and Accounts use, on real
 * Room data and through the real code paths (TransactionRepository, the account filter and [reportFigures] of the
 * Reports ViewModel, CalcTrnsIncomeExpenseAct, MissingExchangeRatesAct) for equivalent selections, with a currency
 * without a rate, credit cards (one excluded from the balance), a transfer with a fee, and planned transactions.
 *
 * What is the same: for the same accounts, Reports' settled income, expenses and balance equal the ledger's, and the
 * currencies they leave out are the same ones. What differs on purpose, and is asserted as such:
 * - A card's opening outstanding is part of the ledger balance, never a transaction, so Reports' net is the ledger
 *   balance plus it.
 * - Planned transactions are not in the settled figures at all; the projected balance adds them.
 */
@RunWith(AndroidJUnit4::class)
class ReportsVsLedgerRoomTest {
    private lateinit var db: FernRoomDatabase
    private val now = Instant.parse("2026-12-01T10:00:00Z")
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

    private val tolerance = BigDecimal("1E-15")

    @Before
    fun seed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        runBlocking {
            db.writeSettingsDao.save(
                SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = "")
            )
            db.writeAccountDao.saveMany(all)
            db.writeExchangeRatesDao.save(ExchangeRateEntity(baseCurrency = "USD", currency = "EUR", rate = 0.9))
            // No rate for JPY: its account can't be totalled.
            db.writeCreditCardDao.saveMany(
                listOf(card, hiddenCard).map {
                    CreditCardEntity(
                        accountId = it.id,
                        openingOutstanding = if (it == card) 200.0 else 0.0,
                        openingDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay(),
                    )
                }
            )
            db.writeTransactionDao.saveMany(
                listOf(
                    income(wallet, 1000.0), expense(wallet, 300.0),
                    income(euro, 90.0), expense(euro, 45.0),
                    income(yen, 5000.0),
                    income(savings, 400.0),
                    expense(card, 120.0), expense(hiddenCard, 80.0),
                    // 100 USD leaves the wallet, 85 EUR arrives (not the 90 the rate says: a fee)
                    transfer(wallet, euro, 100.0, 85.0),
                    transfer(savings, wallet, 40.0, 40.0),
                    // planned, not paid: one due tomorrow, one due yesterday
                    planned(wallet, TransactionType.INCOME, 50.0, due = now.plusSeconds(86_400)),
                    planned(wallet, TransactionType.EXPENSE, 30.0, due = now.minusSeconds(86_400)),
                )
            )
        }
    }

    @After
    fun close() = db.close()

    // ---- the cases ----

    @Test
    fun `Reports' settled net is the ledger balance plus the card's opening outstanding`(): Unit =
        runBlocking {
            val selection = listOf(wallet, euro, yen, card)
            val ledger = ledger()
            val reports = reports(selection)

            val expectedLedger = BigDecimal(640) + BigDecimal("130").divide(BigDecimal("0.9"), MathContext.DECIMAL128) -
                BigDecimal(320) // wallet 1000-300-100+40, euro in USD, card -120 - 200 opening (yen left out)
            near(ledger.balance().amount, expectedLedger)
            near(reports.balance, ledger.balance().amount + BigDecimal(200))
        }

    @Test
    fun `income and expense equal the ledger's, a card excluded from the balance included`(): Unit =
        runBlocking {
            val selection = listOf(wallet, euro, yen, card, hiddenCard)
            val ledger = ledger()
            val reports = reports(selection)

            near(reports.settled.income, ledger.income().amount)
            near(reports.settled.expense, ledger.expense().amount)
            // 1000 + 100 (euro) and 300 + 50 + 120 (card) + 80 (hidden card): the card counts though it's excluded
            near(ledger.income().amount, BigDecimal(1100))
            near(ledger.expense().amount, BigDecimal(550))
        }

    @Test
    fun `all accounts give the same total and both leave out the currency without a rate`(): Unit = runBlocking {
        val ledger = ledger()
        val reports = reports(all)
        val total = ledger.balance(withExcluded = true)

        near(reports.balance, total.amount + BigDecimal(200))
        // Neither counts the yen account; both name it (as MissingExchangeRatesAct does for the Reports notice).
        total.missingRates shouldBe listOf("JPY")
        reportsMissing(all) shouldBe total.missingRates
    }

    @Test
    fun `a selection without the yen account has nothing missing in either`(): Unit = runBlocking {
        val selection = listOf(wallet, euro)
        reportsMissing(selection) shouldBe emptyList()
        // the ledger over the same two accounts: income and expense of an account set it doesn't total are the
        // all-accounts ones, so compare the figures instead
        val euroInUsd = BigDecimal("90").divide(BigDecimal("0.9"), MathContext.DECIMAL128)
        near(reports(selection).settled.income, BigDecimal(1000) + euroInUsd)
    }

    @Test
    fun `a transfer between two selected accounts costs exactly its fee in both`(): Unit = runBlocking {
        val selection = listOf(wallet, euro)
        val reports = reports(selection)
        // wallet 1000-300+40 (from savings, outside the selection), euro 130 EUR: transfers in: 40 + 85 EUR; out: 100
        val expected = BigDecimal(1000) - BigDecimal(300) + BigDecimal(40) - BigDecimal(100) +
            BigDecimal("130").divide(BigDecimal("0.9"), MathContext.DECIMAL128)
        near(reports.balance, expected)
        val ledger = ledger()
        var ledgerOfTwo = BigDecimal.ZERO
        for (row in ledger.accounts.filter { it.account.id.value in listOf(wallet.id, euro.id) }) {
            ledgerOfTwo += ledger.convert(row.balance, row.account.asset.code)!!
        }
        near(reports.balance, ledgerOfTwo)
    }

    @Test
    fun `planned transactions stay out of the settled figures, projected adds them`(): Unit = runBlocking {
        val selection = listOf(wallet, euro, yen, card)
        val ledger = ledger()
        val reports = reports(selection)

        // The ledger reads settled rows only, so the settled figures are the same with or without the plans.
        near(reports.balance, ledger.balance().amount + BigDecimal(200))
        reports.upcomingTransactions.size shouldBe 1
        reports.overdueTransactions.size shouldBe 1
        near(reports.upcoming.income, BigDecimal(50))
        near(reports.overdue.expense, BigDecimal(30))
        // projected = settled + 50 - 30
        near(reports.projectedBalance, reports.balance + BigDecimal(20))
        reports.hasPlanned shouldBe true
        // and none of the plans is in the settled list (so not in the history, the headline or the pie chart)
        reports.settledTransactions.none { !it.settled } shouldBe true
    }

    @Test
    fun `a transaction due exactly now is overdue, not lost`(): Unit = runBlocking {
        db.writeTransactionDao.save(planned(wallet, TransactionType.EXPENSE, 7.0, due = now))
        val reports = reports(listOf(wallet))
        reports.overdueTransactions.size shouldBe 2
        reports.upcomingTransactions.size shouldBe 1
    }

    @Test
    fun `an amount filter compares what arrived for a transfer from outside the selection`(): Unit = runBlocking {
        // wallet (USD) sends 100 USD, euro (EUR) receives 85 EUR: the fee case of the fixtures.
        val transfer = transactionRepository.findAll().filterIsInstance<Transfer>()
            .first { it.fromAccount.value == wallet.id && it.toAccount.value == euro.id }
        fun filterAmount(vararg selection: AccountEntity) = transfer.amountForFilter(
            selectedAccountIds = selection.map { it.id },
            accounts = selection.map { it.toLegacyDomain() },
            baseCurrency = "USD",
        )

        // only the receiving account: 85 EUR (it was 100, taken as USD because the sender is not selected)
        val received = filterAmount(euro)
        near(received.first, BigDecimal(85))
        received.second shouldBe "EUR"
        // the sending side, alone or with the receiver, is what left
        listOf(filterAmount(wallet), filterAmount(wallet, euro)).forEach { (amount, currency) ->
            near(amount, BigDecimal(100))
            currency shouldBe "USD"
        }
    }

    // ---- the real paths ----

    private suspend fun reports(selection: List<AccountEntity>): ReportFigures {
        val ids = selection.map { it.id }
        val passed = transactionRepository.findAll().filter { it.isInAccounts(ids) }
        val calc = CalcTrnsIncomeExpenseAct(ExchangeAct(db.exchangeRatesDao))
        return reportFigures(passed, now) { trns ->
            calc(
                CalcTrnsIncomeExpenseAct.Input(
                    transactions = trns,
                    baseCurrency = "USD",
                    accounts = selection.map { it.toLegacyDomain() },
                )
            )
        }
    }

    /** What ReportViewModel.setFilter shows as the notice. */
    private suspend fun reportsMissing(selection: List<AccountEntity>): List<String> {
        val currencies = selection.map { (it.currency ?: "USD").trim().uppercase() }.toSet()
        return MissingExchangeRatesAct(db.accountDao, db.exchangeRatesDao)("USD", withExcluded = true)
            .filter { it in currencies }
    }

    private suspend fun ledger(): LedgerSnapshot {
        val runner = RoomDbTransactionRunner(db)
        return Ledger(
            accountMapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            settingsDao = db.settingsDao,
            transactionDao = db.transactionDao,
            transactionMapper = transactionMapper,
            creditCardRepository = CreditCardRepository(
                dao = db.creditCardDao,
                writeDao = db.writeCreditCardDao,
                mapper = CreditCardMapper(),
                dataObserver = DataObserver(),
                dispatchersProvider = TestDispatchersProvider,
                transactionRunner = runner,
            ),
            exchangeRatesDao = db.exchangeRatesDao,
            transactionRunner = runner,
            dispatchers = TestDispatchersProvider,
            timeProvider = clock,
            timeConverter = TestTimeConverter(),
        ).load("USD", ClosedTimeRange.allTimeFern(clock))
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

    private fun near(actual: BigDecimal, expected: BigDecimal) {
        ((actual - expected).abs() < tolerance) shouldBe true
    }

    // ---- fixtures ----

    private val settledAt = Instant.parse("2026-11-20T09:00:00Z")

    private fun account(
        name: String,
        currency: String,
        order: Double,
        type: String = AccountTypeAsset,
        included: Boolean = true,
    ) = AccountEntity(
        name = name,
        currency = currency,
        color = 0,
        orderNum = order,
        type = type,
        includeInBalance = included,
    )

    private fun income(account: AccountEntity, amount: Double) =
        TransactionEntity(account.id, TransactionType.INCOME, amount, dateTime = settledAt)

    private fun expense(account: AccountEntity, amount: Double) =
        TransactionEntity(account.id, TransactionType.EXPENSE, amount, dateTime = settledAt)

    private fun transfer(from: AccountEntity, to: AccountEntity, amount: Double, toAmount: Double) =
        TransactionEntity(
            accountId = from.id,
            type = TransactionType.TRANSFER,
            amount = amount,
            toAccountId = to.id,
            toAmount = toAmount,
            dateTime = settledAt,
        )

    private fun planned(account: AccountEntity, type: TransactionType, amount: Double, due: Instant) =
        TransactionEntity(account.id, type, amount, dateTime = null, dueDate = due, id = UUID.randomUUID())
}
