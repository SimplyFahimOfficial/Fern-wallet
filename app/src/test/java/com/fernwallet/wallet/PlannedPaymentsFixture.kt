package com.fernwallet.wallet

import android.content.Context
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.planned.TopUpPlannedPaymentsUseCase
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.TagMapper
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.wallet.domain.deprecated.logic.PlannedPaymentsLogic
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardNotifications
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** A planned-payments wallet on real Room (Robolectric), with the real logic and a controllable clock. */
class PlannedPaymentsFixture(val context: Context, val db: FernRoomDatabase) {
    class Clock(var now: Instant, var zone: ZoneId = ZoneId.of("UTC")) : TimeProvider {
        override fun getZoneId(): ZoneId = zone
        override fun utcNow(): Instant = now
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, zone)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }

    val clock = Clock(Instant.parse("2027-03-10T08:00:00Z"))
    val prefs = SharedPrefs(context)

    /** What the logic offered Undo for: a message and its action (NoticeController itself is tested elsewhere). */
    class Offer(val text: Int, val undo: suspend () -> Unit)

    val offers = mutableListOf<Offer>()
    val undo: NoticeController = mockk(relaxed = true) {
        every { show(any(), any(), any()) } answers { offers += Offer(firstArg(), thirdArg()) }
    }
    val notifications = CreditCardNotifications(context, prefs)
    val wallet = AccountEntity(name = "Wallet", currency = "USD", color = 0)

    private val accounts = AccountRepository(
        mapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
        accountDao = db.accountDao,
        writeAccountDao = db.writeAccountDao,
        dispatchersProvider = TestDispatchersProvider,
        memoFactory = fakeRepositoryMemoFactory(),
        mediaFiles = mockk(relaxed = true),
    )
    private val transactionMapper = TransactionMapper(accounts)
    val transactions = TransactionRepository(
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
    val logic = PlannedPaymentsLogic(
        plannedPaymentRuleDao = db.plannedPaymentRuleDao,
        transactionDao = db.transactionDao,
        settingsDao = db.settingsDao,
        exchangeRatesLogic = mockk(),
        accountDao = db.accountDao,
        transactionMapper = transactionMapper,
        plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
        transactionRepository = transactions,
        transactionWriter = db.writeTransactionDao,
        timeProvider = clock,
        transactionRunner = RoomDbTransactionRunner(db),
        toaster = mockk<Toaster>(relaxed = true),
        undoController = undo,
        dataObserver = DataObserver(),
        notifications = notifications,
    )
    val topUp = TopUpPlannedPaymentsUseCase(
        ruleDao = db.plannedPaymentRuleDao,
        transactionDao = db.transactionDao,
        transactionWriter = db.writeTransactionDao,
        transactionRunner = RoomDbTransactionRunner(db),
        timeProvider = clock,
    )

    suspend fun givenWallet(): Unit = db.writeAccountDao.save(wallet)

    fun rule(
        start: String,
        type: IntervalType? = IntervalType.MONTH,
        oneTime: Boolean = false,
        title: String? = "Rent",
        amount: Double = 10.0,
    ): PlannedPaymentRuleEntity = PlannedPaymentRuleEntity(
        startDate = Instant.parse(start),
        intervalN = if (oneTime) null else 1,
        intervalType = type,
        oneTime = oneTime,
        type = TransactionType.EXPENSE,
        accountId = wallet.id,
        amount = amount,
        title = title,
    )

    /** A saved rule with all its rows made, oldest first. */
    suspend fun givenRule(rule: PlannedPaymentRuleEntity): List<TransactionEntity> {
        db.writePlannedPaymentRuleDao.save(rule)
        topUp.topUpAll()
        return rows(rule)
    }

    suspend fun rows(rule: PlannedPaymentRuleEntity): List<TransactionEntity> =
        db.transactionDao.findAllOccurrencesByRuleId(rule.id).sortedBy { it.dueDate ?: it.paidForDateTime }
}
