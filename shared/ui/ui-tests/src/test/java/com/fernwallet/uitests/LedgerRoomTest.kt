package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.RepositoryMemoFactory
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.CreditCardMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.legacy.domain.ledger.Ledger
import com.fernwallet.wallet.domain.pure.data.ClosedTimeRange
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext

/** PR-06 review follow-ups, on real Room (Robolectric): coherent reads, off-Main sums, cancellation, currency. */
@RunWith(AndroidJUnit4::class)
class LedgerRoomTest {
    private lateinit var db: FernRoomDatabase
    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = object : TimeProvider {
        override fun getZoneId(): ZoneId = ZoneOffset.UTC
        override fun utcNow(): Instant = now
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }
    private val settings = SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = "")
    private val currencies by lazy { CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider) }
    private val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)
    private val inherits = AccountEntity(name = "Inherits", currency = null, color = 0)
    private val lowercase = AccountEntity(name = "Lowercase", currency = "gbp", color = 0)
    private val blank = AccountEntity(name = "Blank", currency = " ", color = 0)
    private val period = ClosedTimeRange(Instant.parse("2026-12-01T00:00:00Z"), now)

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        // Seeded, so nothing depends on the device locale's default currency.
        runBlocking {
            db.writeSettingsDao.save(settings)
            db.writeAccountDao.saveMany(listOf(wallet, inherits, blank, lowercase))
        }
    }

    @After
    fun closeDb() = db.close()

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
    private fun ledger(
        transactions: TransactionDao = db.transactionDao,
        dispatchers: DispatchersProvider = TestDispatchersProvider,
        mapper: TransactionMapper = TransactionMapper(accountRepository),
    ): Ledger {
        val runner = RoomDbTransactionRunner(db)
        return Ledger(
            accountMapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            settingsDao = db.settingsDao,
            transactionDao = transactions,
            transactionMapper = mapper,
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
            dispatchers = dispatchers,
            timeProvider = clock,
            timeConverter = TestTimeConverter(),
        )
    }

    private fun income(account: AccountEntity, amount: Double, at: String = "2026-12-01T09:00:00Z") =
        TransactionEntity(account.id, TransactionType.INCOME, amount, dateTime = Instant.parse(at))

    @Test
    fun `a write that commits while the ledger reads is in all of the snapshot or none of it`(): Unit = runBlocking {
        db.writeTransactionDao.save(income(wallet, 10.0))
        val late = income(wallet, 5.0, at = "2026-12-01T09:30:00Z")
        var writer: Thread? = null
        var committedMidRead = false
        val spy = spyk(db.transactionDao)
        var firstRead = true
        coEvery { spy.findAllBetween(any(), any()) } coAnswers {
            val rows = callOriginal()
            if (firstRead) { // the all-time history is read; a write now races the period read
                firstRead = false
                writer = thread { runBlocking { db.writeTransactionDao.save(late) } }
                writer!!.join(500)
                committedMidRead = !writer!!.isAlive
            }
            rows
        }

        val snapshot = ledger(spy).load("USD", period)
        writer!!.join()

        // The history and the period saw the same data: the balance and the month agree.
        val row = snapshot.accounts.first { it.account.id.value == wallet.id }
        row.balance.compareTo(row.period.income) shouldBe 0
        committedMidRead shouldBe false
        // The next load has the write.
        ledger().load("USD", period).accounts.first { it.account.id.value == wallet.id }.balance
            .compareTo(BigDecimal("15")) shouldBe 0
    }

    @Test
    fun `the sums run off the caller's dispatcher and cancellation stops the load`(): Unit = runBlocking {
        val dispatched = AtomicInteger()
        val counting = object : DispatchersProvider {
            override val main: CoroutineContext = Dispatchers.Unconfined
            override val io: CoroutineContext = Dispatchers.Unconfined
            override val default: CoroutineContext = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    dispatched.incrementAndGet()
                    Dispatchers.Default.dispatch(context, block)
                }
            }
        }
        db.writeTransactionDao.save(income(wallet, 10.0))
        ledger(dispatchers = counting).load("USD", period)
        (dispatched.get() > 0) shouldBe true

        // Cancelled after the history was read: nothing is returned.
        val spy = spyk(db.transactionDao)
        lateinit var job: Job
        coEvery { spy.findAllBetween(any(), any()) } coAnswers {
            val rows = callOriginal()
            job.cancel()
            rows
        }
        var result: Any? = null
        job = launch(Dispatchers.Default) { result = ledger(spy, counting).load("USD", period) }
        job.join()
        job.isCancelled shouldBe true
        result shouldBe null
    }

    @Test
    fun `an account without a currency of its own follows the committed base currency`(): Unit = runBlocking {
        db.writeTransactionDao.save(income(inherits, 100.0))
        db.writeExchangeRatesDao.save(ExchangeRateEntity("EUR", "USD", 1.1))
        val ledger = ledger()

        // The repository's memo holds USD, as after onboarding (setBaseBaseCurrency) ...
        currencies.setBaseBaseCurrency(AssetCode.USD)
        val before = ledger.load("USD")
        before.accounts.first { it.account.id.value == inherits.id }.account.asset.code shouldBe "USD"

        // ... then the committed setting changes behind it, as Settings does through the DAO.
        db.writeSettingsDao.save(settings.copy(currency = "EUR"))
        currencies.getBaseCurrency().code shouldBe "USD" // the memo is stale
        val after = ledger.load("USD") // even a stale caller value: the committed setting wins
        after.baseCurrency shouldBe "EUR"
        after.accounts.first { it.account.id.value == inherits.id }.account.asset.code shouldBe "EUR"
        after.accounts.first { it.account.id.value == blank.id }.account.asset.code shouldBe "EUR" // blank = none
        after.accounts.first { it.account.id.value == wallet.id }.account.asset.code shouldBe "USD" // explicit
        // An explicit code in any case is kept (upper-cased), never replaced by the base currency.
        after.accounts.first { it.account.id.value == lowercase.id }.account.asset.code shouldBe "GBP"
        // 100 euros need no rate; the explicit USD account is empty.
        after.balance().amount.compareTo(BigDecimal("100")) shouldBe 0
        after.balance().missingRates shouldBe listOf("GBP") // kept as GBP, and no EUR to GBP rate exists
    }

    @Test
    fun `transactions are mapped against the snapshot's accounts, not the repository memo`(): Unit = runBlocking {
        val memoized = AccountRepository(
            mapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = RepositoryMemoFactory(DataObserver(), TestDispatchersProvider),
            mediaFiles = mockk(relaxed = true),
        )
        memoized.findAll() // memoizes the wallet in USD
        db.writeAccountDao.save(wallet.copy(currency = "GBP")) // committed behind the memo
        memoized.findById(com.fernwallet.data.model.AccountId(wallet.id))!!.asset.code shouldBe "USD" // stale

        db.writeTransactionDao.saveMany(
            listOf(
                income(wallet, 10.0),
                income(wallet.copy(id = UUID.randomUUID()), 99.0), // no such account: dropped, as before
            )
        )
        val snapshot = ledger(mapper = TransactionMapper(memoized)).load("USD", period)

        val trn = snapshot.history.single() as Income
        trn.value.asset.code shouldBe "GBP"
        snapshot.accounts.first { it.account.id.value == wallet.id }.account.asset.code shouldBe "GBP"
        snapshot.accounts.first { it.account.id.value == wallet.id }.period.income
            .compareTo(BigDecimal("10")) shouldBe 0
    }

    @Test
    fun `without a settings row the ledger falls back to the default currency`(): Unit = runBlocking {
        db.writeSettingsDao.deleteAll()
        val snapshot = ledger().load()
        snapshot.baseCurrency shouldBe CurrencyRepository.FALLBACK_DEFAULT_CURRENCY
        snapshot.accounts.first { it.account.id.value == inherits.id }.account.asset.code shouldBe "USD"
    }
}
