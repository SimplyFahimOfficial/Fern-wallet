package com.ivy.wallet.domain.deprecated.logic

import arrow.core.getOrElse
import com.ivy.base.Toaster
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.DbTransactionRunner
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.PlannedPaymentRuleDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.model.IntervalType
import com.ivy.data.model.TransactionId
import com.ivy.data.repository.TransactionRepository
import com.ivy.data.repository.mapper.TransactionMapper
import com.ivy.data.temp.migration.settleNow
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.datamodel.PlannedPaymentRule
import com.ivy.legacy.datamodel.temp.toLegacyDomain
import com.ivy.ui.R
import com.ivy.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.ivy.wallet.domain.deprecated.logic.currency.sumByDoublePlannedInBaseCurrency
import com.ivy.wallet.domain.pure.exchange.ExchangeMathContext
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.math.BigDecimal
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
    private val timeProvider: TimeProvider,
    private val transactionRunner: DbTransactionRunner,
    private val toaster: Toaster,
) {
    companion object {
        private val AvgDaysInMonth = BigDecimal("30.436875")
    }

    suspend fun plannedPaymentsAmountFor(range: com.ivy.legacy.data.model.FromToTimeRange): Double {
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
        transaction: com.ivy.data.model.Transaction,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransaction: com.ivy.data.model.Transaction) -> Unit
    ) {
        if (transaction.settled) return

        val paidTransaction = transaction.settleNow()
        if (settle(listOf(Settlement(transaction.id.value, pay = !skipTransaction)))) onUpdateUI(paidTransaction)
    }

    /** Only skipping is supported for several at once (callers never pay a list). */
    suspend fun payOrGet(
        transactions: List<com.ivy.data.model.Transaction>,
        syncTransaction: Boolean = true,
        skipTransaction: Boolean = false,
        onUpdateUI: suspend (paidTransactions: List<com.ivy.data.model.Transaction>) -> Unit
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

    /**
     * Pays or skips [settlements] in one database transaction: the transaction writes and the removal
     * of one-time rules either all happen or none do. A row that was already paid, skipped or deleted
     * (a double tap, a stale list) is left alone. Returns false, with a message, if nothing was saved.
     */
    private suspend fun settle(settlements: List<Settlement>): Boolean = try {
        transactionRunner.run { settlements.forEach { settleOne(it) } }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.e(e, "Paying or skipping a planned payment failed; nothing was changed")
        failed()
    }

    private suspend fun settleOne(s: Settlement) {
        val stored = transactionDao.findById(s.id)
        if (stored == null || stored.isDeleted || stored.dateTime != null) return
        if (s.pay) {
            // Paid as stored now, so an edit made after the caller loaded its copy isn't overwritten.
            val paid = stored.copy(
                paidForDateTime = stored.dueDate,
                dueDate = null,
                dateTime = timeProvider.utcNow(),
                isSynced = false,
            )
            transactionRepository.save(with(transactionMapper) { paid.toDomain() }.getOrElse { error(it) })
        } else {
            transactionRepository.deleteById(TransactionId(s.id))
        }
        val rule = stored.recurringRuleId?.let { plannedPaymentRuleDao.findById(it) }
        // delete paid oneTime planned payment rules
        if (rule != null && rule.oneTime) plannedPaymentRuleWriter.deleteById(rule.id)
    }

    private suspend fun failed(): Boolean {
        toaster.show(R.string.save_failed)
        return false
    }
}