package com.fernwallet.wallet.domain.deprecated.logic

import arrow.core.getOrElse
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.PlannedPaymentRuleDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.planned.RecurrenceCalculator
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.data.temp.migration.settleNow
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import com.fernwallet.legacy.datamodel.temp.toLegacyDomain
import com.fernwallet.ui.R
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardNotifications
import com.fernwallet.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.fernwallet.wallet.domain.deprecated.logic.currency.sumByDoublePlannedInBaseCurrency
import com.fernwallet.wallet.domain.pure.exchange.ExchangeMathContext
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject
import java.util.UUID

@Deprecated("Migrate to FP Style")
class PlannedPaymentsLogic @Inject constructor(
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val transactionDao: TransactionDao,
    private val settingsDao: SettingsDao,
    private val exchangeRatesLogic: ExchangeRatesLogic,
    private val accountDao: AccountDao,
    private val transactionMapper: TransactionMapper,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val transactionRepository: TransactionRepository,
    private val transactionWriter: WriteTransactionDao,
    private val timeProvider: TimeProvider,
    private val transactionRunner: DbTransactionRunner,
    private val toaster: Toaster,
    private val undoController: NoticeController,
    private val dataObserver: DataObserver,
    private val notifications: CreditCardNotifications,
) {
    companion object {
        private val AvgDaysInMonth = BigDecimal("30.436875")
    }

    suspend fun plannedPaymentsAmountFor(range: com.fernwallet.legacy.data.model.FromToTimeRange): Double {
        val baseCurrency = settingsDao.findFirst().currency
        val accounts = accountDao.findAll().map { it.toLegacyDomain() }

        // Amounts without a usable rate are left out; the Balance screen shows the notice.
        return transactionDao.findAllDueToBetween(
            startDate = range.from(),
            endDate = range.to()
        ).filter { it.type != TransactionType.TRANSFER }.mapNotNull {
            val amount = exchangeRatesLogic.amountBaseCurrency(
                transaction = it.toLegacyDomain(),
                baseCurrency = baseCurrency,
                accounts = accounts
            )
            if (it.type == TransactionType.EXPENSE) amount?.negate() else amount
        }.sumOf { it }.toDouble()
    }

    suspend fun oneTime(): List<PlannedPaymentRule> {
        return plannedPaymentRuleDao.findAllByOneTime(oneTime = true).map { it.toLegacyDomain() }
    }

    suspend fun oneTimeIncome(): Double {
        return oneTime()
            .filter { it.type == TransactionType.INCOME }
            .sumByDoublePlannedInBaseCurrency(
                exchangeRatesLogic = exchangeRatesLogic,
                settingsDao = settingsDao,
                accountDao = accountDao
            )
    }

    suspend fun oneTimeExpenses(): Double {
        return oneTime()
            .filter { it.type == TransactionType.EXPENSE }
            .sumByDoublePlannedInBaseCurrency(
                exchangeRatesLogic = exchangeRatesLogic,
                settingsDao = settingsDao,
                accountDao = accountDao
            )
    }

    suspend fun recurring(): List<PlannedPaymentRule> =
        plannedPaymentRuleDao.findAllByOneTime(oneTime = false).map { it.toLegacyDomain() }

    suspend fun recurringIncome(): Double {
        return recurring()
            .filter { it.type == TransactionType.INCOME }
            .sumByDoubleRecurringForMonthInBaseCurrency()
    }

    suspend fun recurringExpenses(): Double {
        return recurring()
            .filter { it.type == TransactionType.EXPENSE }
            .sumByDoubleRecurringForMonthInBaseCurrency()
    }

    /** Monthly and yearly cost of recurring expenses, by category, with the next due dates from [from] on. */
    suspend fun recurringSummary(from: Instant): RecurringSummary {
        val accounts = accountDao.findAll().map { it.toLegacyDomain() }
        val baseCurrency = settingsDao.findFirst().currency
        val rules = recurring().filter {
            it.type == TransactionType.EXPENSE && RecurrenceCalculator.isValid(it.intervalN, it.intervalType)
        }
        return RecurringSummary.of(
            monthly = rules.map { it to amountForMonthInBaseCurrency(it, baseCurrency, accounts) },
            nextDue = transactionDao.findNextDueByRule(from).associate { it.ruleId to it.nextDue },
        )
    }

    private suspend fun Iterable<PlannedPaymentRule>.sumByDoubleRecurringForMonthInBaseCurrency(): Double {
        val accounts = accountDao.findAll().map { it.toLegacyDomain() }
        val baseCurrency = settingsDao.findFirst().currency

        // Amounts without a usable rate are left out; the screen shows the notice.
        return mapNotNull {
            amountForMonthInBaseCurrency(
                plannedPayment = it,
                baseCurrency = baseCurrency,
                accounts = accounts
            )
        }.sumOf { it }.toDouble()
    }

    /** A monthly estimate in the base currency, or null when the account's currency has no usable rate. */
    private suspend fun amountForMonthInBaseCurrency(
        plannedPayment: PlannedPaymentRule,
        baseCurrency: String,
        accounts: List<Account>
    ): BigDecimal? = exchangeRatesLogic.amountBaseCurrency(
        plannedPayment = plannedPayment,
        baseCurrency = baseCurrency,
        accounts = accounts,
    )?.let { monthly(it, plannedPayment) }

    private fun monthly(amount: BigDecimal, rule: PlannedPaymentRule): BigDecimal {
        val n = rule.intervalN?.takeIf { it > 0 && !rule.oneTime }?.toBigDecimal() ?: return amount
        return when (rule.intervalType) {
            IntervalType.DAY -> amount.multiply(AvgDaysInMonth).divide(n, ExchangeMathContext)
            IntervalType.WEEK -> amount.multiply(AvgDaysInMonth).divide(n.multiply(BigDecimal(7)), ExchangeMathContext)
            IntervalType.MONTH -> amount.divide(n, ExchangeMathContext)
            IntervalType.YEAR -> amount.divide(n.multiply(BigDecimal(12)), ExchangeMathContext)
            null -> amount
        }
    }

    @Deprecated("Uses legacy Transaction")
    suspend fun payOrGetLegacy(
        transaction: Transaction,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransaction: Transaction) -> Unit
    ) {
        if (transaction.dueDate == null || transaction.dateTime != null) return

        val paidTransaction = transaction.copy(
            paidFor = transaction.dueDate,
            dueDate = null,
            dateTime = timeProvider.utcNow(),
            isSynced = false,
        )
        if (settle(listOf(Settlement(paidTransaction.id, pay = !skipTransaction)))) onUpdateUI(paidTransaction)
    }

    suspend fun payOrGet(
        transaction: com.fernwallet.data.model.Transaction,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransaction: com.fernwallet.data.model.Transaction) -> Unit
    ) {
        if (transaction.settled) return

        val paidTransaction = transaction.settleNow()
        if (settle(listOf(Settlement(transaction.id.value, pay = !skipTransaction)))) onUpdateUI(paidTransaction)
    }

    /** Only skipping is supported for several at once (callers never pay a list). */
    suspend fun payOrGet(
        transactions: List<com.fernwallet.data.model.Transaction>,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransactions: List<com.fernwallet.data.model.Transaction>) -> Unit
    ) {
        require(skipTransaction) { "Paying several planned payments at once isn't supported" }
        val due = transactions.filter { !it.settled }
        if (due.isEmpty()) return
        if (settle(due.map { Settlement(it.id.value, pay = false) })) onUpdateUI(due)
    }

    /** Only skipping is supported for several at once (callers never pay a list). */
    @Deprecated("Uses legacy Transaction")
    suspend fun payOrGetLegacy(
        transactions: List<Transaction>,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransactions: List<Transaction>) -> Unit
    ) {
        require(skipTransaction) { "Paying several planned payments at once isn't supported" }
        val due = transactions.filter { it.dueDate != null && it.dateTime == null }
        if (due.isEmpty()) return
        if (settle(due.map { Settlement(it.id, pay = false) })) onUpdateUI(due)
    }

    /** A planned transaction to pay or, with [pay] false, to skip. */
    private class Settlement(val id: UUID, val pay: Boolean)

    /** What puts a skipped payment back (INT-02): its exact row and, for a one-time payment, its rule. */
    private class Skipped(val row: TransactionEntity, val oneTimeRule: PlannedPaymentRuleEntity?)

    /** Pays or skips the planned transaction [id] (a notification button). False if nothing was saved. */
    suspend fun settleById(id: UUID, pay: Boolean): Boolean = settle(listOf(Settlement(id, pay)))

    /**
     * Pays or skips [settlements] in one database transaction: the transaction writes and the removal
     * of one-time rules either all happen or none do. A row that was already paid, skipped or deleted
     * (a double tap, a stale list) is left alone. Skipping offers Undo. Returns false, with a message,
     * if nothing was saved.
     */
    private suspend fun settle(settlements: List<Settlement>): Boolean = try {
        val skipped = transactionRunner.run { settlements.mapNotNull { settleOne(it) } }
        settlements.forEach { notifications.cancelPlanned(it.id) }
        if (skipped.isNotEmpty()) undoController.show(R.string.planned_skipped) { undoSkip(skipped) }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.e(e, "Paying or skipping a planned payment failed; nothing was changed")
        failed()
    }

    private suspend fun settleOne(s: Settlement): Skipped? {
        val stored = transactionDao.findById(s.id)
        if (stored == null || stored.isDeleted || stored.dateTime != null) return null
        val rule = stored.recurringRuleId?.let { plannedPaymentRuleDao.findById(it) }
        if (s.pay) {
            // Paid as stored now, so an edit made after the caller loaded its copy isn't overwritten.
            val paid = stored.copy(
                paidForDateTime = stored.dueDate,
                dueDate = null,
                dateTime = timeProvider.utcNow(),
                isSynced = false,
            )
            transactionRepository.save(with(transactionMapper) { paid.toDomain() }.getOrElse { error(it) })
        } else if (rule != null && !rule.oneTime) {
            // Kept as a soft-deleted row: it is how the rule knows this occurrence was skipped.
            transactionWriter.save(stored.copy(isDeleted = true, isSynced = false))
        } else {
            transactionRepository.deleteById(TransactionId(s.id))
        }
        // delete paid or skipped oneTime planned payment rules
        if (rule != null && rule.oneTime) plannedPaymentRuleWriter.deleteById(rule.id)
        return if (s.pay) null else Skipped(stored, rule?.takeIf { it.oneTime })
    }

    /**
     * Puts the skipped rows back as they were, in one transaction. A row that is back already is left
     * alone, and nothing returns for a rule that was deleted meanwhile.
     */
    /** True if every skipped row came back; one whose rule was deleted meanwhile is said so and counts as not. */
    private suspend fun undoSkip(skipped: List<Skipped>): Boolean {
        val restored = transactionRunner.run { skipped.map { restore(it) } }
        dataObserver.post(DataWriteEvent.TransactionsChanged)
        val all = restored.all { it }
        if (!all) toaster.show(R.string.planned_undo_incomplete)
        return all
    }

    private suspend fun restore(s: Skipped): Boolean {
        val ruleId = s.row.recurringRuleId
        if (s.oneTimeRule != null && plannedPaymentRuleDao.findById(s.oneTimeRule.id) == null) {
            plannedPaymentRuleWriter.save(s.oneTimeRule)
        } else if (s.oneTimeRule == null && ruleId != null && plannedPaymentRuleDao.findById(ruleId) == null) {
            return false // its rule was deleted meanwhile: the row would be an orphan
        }
        val current = transactionDao.findById(s.row.id)
        if (current == null || current.isDeleted) transactionWriter.save(s.row)
        return true
    }

    private suspend fun failed(): Boolean {
        toaster.error(R.string.save_failed)
        return false
    }
}