@file:Suppress(
    "DataClassDefaultValues",
    "DataClassTypedIDs",
    "DataClassFunctions",
    "CyclomaticComplexMethod",
    "NestedBlockDepth",
    "LoopWithTooManyJumpStatements",
    "ReturnCount",
)

package com.fernwallet.domain.insights

import com.fernwallet.data.insights.CategoryFlowRow
import com.fernwallet.data.insights.FlowKind
import com.fernwallet.data.insights.FlowRow
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.data.insights.OpeningBucket
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

/** An account as the trends need it. [cardOpening] is a credit card's outstanding when Fern first knew it. */
data class InsightAccount(
    val id: UUID,
    val currency: String,
    val isCreditCard: Boolean,
    val includeInBalance: Boolean,
    val cardOpening: BigDecimal? = null,
    val cardOpeningAt: Instant? = null,
)

/**
 * A loan as the Loans screen reads it: the principal, changed by its non-interest records ([LoanChange]).
 * A borrowed loan is owed, a lent one is owed to the user.
 */
data class InsightLoan(
    val id: UUID,
    val borrowed: Boolean,
    val currency: String,
    val startedAt: Instant?,
    val principal: BigDecimal,
    val changes: List<LoanChange>,
    /**
     * Currencies of records in another currency than the loan that were saved without a conversion. Counting such a
     * record at face value would add two currencies 1:1, so a loan that has one is left out and these are named.
     */
    val unconverted: List<String> = emptyList(),
)

/** [delta] raises (a loan increase) or lowers (a repayment) what is still outstanding. */
data class LoanChange(val at: Instant, val delta: BigDecimal)

/**
 * Rates from the base currency to every other, as stored (one per currency, no history). A rate that is not
 * finite or not above zero is no rate. [toBase] is the same arithmetic as the app's one conversion function:
 * divide by the rate, to 34 digits, rounding only once.
 */
class RateTable(val baseCurrency: String, ratePerBase: Map<String, Double>) {
    private val rates: Map<String, BigDecimal> = ratePerBase
        .filterValues { it > 0 && it.isFinite() }
        .mapKeys { it.key.trim().uppercase() }
        .mapValues { it.value.toBigDecimal() }

    private val base = baseCurrency.trim().uppercase()

    /** Whether [currency] can be converted at all. */
    fun canConvert(currency: String): Boolean = code(currency) == base || code(currency) in rates

    fun toBase(amount: BigDecimal, currency: String): BigDecimal? {
        val code = code(currency)
        if (code == base) return amount
        val rate = rates[code] ?: return null
        return if (amount.signum() == 0) BigDecimal.ZERO else amount.divide(rate, MathContext.DECIMAL128)
    }

    private fun code(currency: String): String = currency.trim().uppercase()
}

/**
 * One period's values in the base currency. [liabilities] is a positive amount owed, so
 * `netWorth = assets - liabilities`; [income] and [expenses] exclude transfers.
 */
data class TrendPoint(
    val bucket: MonthBucket,
    val assets: BigDecimal,
    val liabilities: BigDecimal,
    val income: BigDecimal,
    val expenses: BigDecimal,
) {
    val netWorth: BigDecimal get() = assets - liabilities
    val cashFlow: BigDecimal get() = income - expenses
}

data class TrendSeries(
    val points: List<TrendPoint>,
    /** Currencies of accounts or loans left out of every figure because they have no usable rate. */
    val missingRates: List<String>,
    /** True when some value was converted from another currency: past values then use today's rates. */
    val convertedAtCurrentRates: Boolean,
    /**
     * Currencies of loan records saved without a conversion. Their loans are left out of every figure until the
     * record is saved again: adding a rate does not change a stored record, so this is not a [missingRates] case.
     */
    @Suppress("DataClassDefaultValues")
    val unconvertedLoanRecords: List<String> = emptyList(),
)

data class CategorySpend(
    val categoryId: UUID?,
    val current: BigDecimal,
    /** The mean of the previous periods that had history, or null when there are none. */
    val average: BigDecimal?,
)

data class CategoryComparison(
    val rows: List<CategorySpend>,
    /** How many previous periods the average is over (0 to 3). */
    val periodsAveraged: Int,
    val missingRates: List<String>,
)

/**
 * Net worth, cash flow and category comparison from the ledger's grouped rows (NEW-03). Pure: the rows, accounts,
 * loans and rates go in, so every rule below is a unit test.
 *
 * - **Balance of an account at the end of a period**: everything before the period (the opening rows) plus the
 *   periods up to it, income and transfers in minus expenses and transfers out, each side of a transfer at its
 *   own amount, as the ledger. A credit card's opening outstanding is subtracted from the period it started in.
 * - **Net worth** counts accounts that are in the balance (as Home does). A balance above zero is an asset, below
 *   zero a liability: an overdrawn account and a credit card are both owed money. Loans add what is still
 *   outstanding: borrowed is a liability, lent an asset.
 * - **Cash flow** counts income and expenses of accounts in the balance and of every credit card (a card's spending
 *   counts even when it is hidden from the balance), never transfers.
 * - **Planned payments** are not history: only transactions that happened are in any period.
 * - **Rates**: one per currency, today's. An account or loan without one is named in `missingRates` and in no
 *   figure; it is never counted as zero or one to one.
 */
object InsightsCalculator {
    private const val MoneyScale = 8 // the finest precision any currency here has (crypto)

    fun series(
        buckets: List<MonthBucket>,
        accounts: List<InsightAccount>,
        rows: List<FlowRow>,
        loans: List<InsightLoan>,
        rates: RateTable,
    ): TrendSeries {
        val missing = sortedSetOf<String>()
        val unconverted = sortedSetOf<String>()
        var converted = false
        val size = buckets.size
        val assets = Array(size) { BigDecimal.ZERO }
        val liabilities = Array(size) { BigDecimal.ZERO }
        val income = Array(size) { BigDecimal.ZERO }
        val expenses = Array(size) { BigDecimal.ZERO }
        val rowsByAccount = rows.groupBy { it.accountId }

        for (account in accounts) {
            val inBalance = account.includeInBalance
            val inCashFlow = account.includeInBalance || account.isCreditCard
            if (!inBalance && !inCashFlow) continue
            if (!rates.canConvert(account.currency)) {
                missing += account.currency.trim().uppercase()
                continue
            }
            if (!sameCurrency(account.currency, rates)) converted = true
            val own = rowsByAccount[account.id].orEmpty()
            val deltas = Array(size + 1) { BigDecimal.ZERO } // [0] is everything before the first period
            val flowIncome = Array(size + 1) { BigDecimal.ZERO }
            val flowExpense = Array(size + 1) { BigDecimal.ZERO }
            for (row in own) {
                val slot = row.bucket - OpeningBucket // opening = 0, bucket 0 = 1
                if (slot !in 0..size) continue
                val amount = money(row.amount)
                when (row.kind) {
                    FlowKind.INCOME -> {
                        deltas[slot] += amount
                        flowIncome[slot] += amount
                    }

                    FlowKind.EXPENSE -> {
                        deltas[slot] -= amount
                        flowExpense[slot] += amount
                    }

                    FlowKind.TRANSFER_IN -> deltas[slot] += amount
                    FlowKind.TRANSFER_OUT -> deltas[slot] -= amount
                }
            }
            var running = deltas[0]
            for (i in 0 until size) {
                running += deltas[i + 1]
                if (inBalance) {
                    val opening = if (account.cardOpening != null && account.cardOpeningAt != null &&
                        account.cardOpeningAt < buckets[i].end
                    ) {
                        account.cardOpening
                    } else {
                        BigDecimal.ZERO
                    }
                    val balance = requireNotNull(rates.toBase(running - opening, account.currency))
                    if (balance.signum() >= 0) assets[i] += balance else liabilities[i] -= balance
                }
                if (inCashFlow) {
                    income[i] += requireNotNull(rates.toBase(flowIncome[i + 1], account.currency))
                    expenses[i] += requireNotNull(rates.toBase(flowExpense[i + 1], account.currency))
                }
            }
        }

        for (loan in loans) {
            val noRate = !rates.canConvert(loan.currency)
            if (noRate) missing += loan.currency.trim().uppercase()
            loan.unconverted.forEach { unconverted += it.trim().uppercase() }
            if (noRate || loan.unconverted.isNotEmpty()) continue
            if (!sameCurrency(loan.currency, rates)) converted = true
            for (i in 0 until size) {
                val end = buckets[i].end
                if (loan.startedAt != null && !loan.startedAt.isBefore(end)) continue // not yet taken
                val repaid = loan.changes.filter { it.at < end }
                    .fold(BigDecimal.ZERO) { sum, change -> sum + change.delta }
                val outstanding = loan.principal + repaid
                val value = requireNotNull(
                    rates.toBase(outstanding, loan.currency)
                ).let { if (loan.borrowed) it.negate() else it }
                if (value.signum() >= 0) assets[i] += value else liabilities[i] -= value
            }
        }

        return TrendSeries(
            points = buckets.mapIndexed { i, bucket ->
                TrendPoint(bucket, assets[i], liabilities[i], income[i], expenses[i])
            },
            missingRates = missing.toList(),
            convertedAtCurrentRates = converted,
            unconvertedLoanRecords = unconverted.toList(),
        )
    }

    /**
     * What the unpaid planned transactions in [planned] (bucket 0) would do to the net worth: income and transfers
     * in add, expenses and transfers out subtract, each in its account's currency, for accounts in the balance.
     * Accounts without a rate are left out (and named by [series]).
     */
    fun plannedImpact(planned: List<FlowRow>, accounts: List<InsightAccount>, rates: RateTable): BigDecimal {
        val byId = accounts.filter { it.includeInBalance && rates.canConvert(it.currency) }.associateBy { it.id }
        return planned.fold(BigDecimal.ZERO) { sum, row ->
            val account = byId[row.accountId] ?: return@fold sum
            val amount = money(row.amount)
            val signed = when (row.kind) {
                FlowKind.INCOME, FlowKind.TRANSFER_IN -> amount
                FlowKind.EXPENSE, FlowKind.TRANSFER_OUT -> amount.negate()
            }
            sum + requireNotNull(rates.toBase(signed, account.currency))
        }
    }

    /**
     * Spending per category in the last bucket against the mean of up to [Previous] buckets before it that have
     * history ([firstTransactionAt]). A period before the first transaction is unknown, not a month of zero spending,
     * so a young wallet is averaged over the months it has; with none, there is no average.
     */
    fun categoryComparison(
        buckets: List<MonthBucket>,
        accounts: List<InsightAccount>,
        rows: List<CategoryFlowRow>,
        rates: RateTable,
        firstTransactionAt: Instant?,
    ): CategoryComparison {
        if (buckets.isEmpty()) return CategoryComparison(emptyList(), 0, emptyList())
        val current = buckets.last()
        val previous = buckets.dropLast(1).takeLast(Previous)
            .filter { firstTransactionAt != null && it.end > firstTransactionAt }
        val scope = accounts.filter { it.includeInBalance || it.isCreditCard }.associateBy { it.id }
        val missing = sortedSetOf<String>()
        scope.values.filterNot { rates.canConvert(it.currency) }.forEach { missing += it.currency.trim().uppercase() }
        val now = HashMap<UUID?, BigDecimal>()
        val before = HashMap<UUID?, BigDecimal>()
        for (row in rows) {
            val account = scope[row.accountId] ?: continue
            val value = rates.toBase(money(row.amount), account.currency) ?: continue
            when {
                row.bucket == current.index -> now.merge(row.categoryId, value, BigDecimal::add)
                previous.any { it.index == row.bucket } -> before.merge(row.categoryId, value, BigDecimal::add)
            }
        }
        val count = previous.size
        val spends = (now.keys + before.keys).map { id ->
            CategorySpend(
                categoryId = id,
                current = now[id] ?: BigDecimal.ZERO,
                average = if (count == 0) {
                    null
                } else {
                    (before[id] ?: BigDecimal.ZERO).divide(
                    BigDecimal(count),
                    MathContext.DECIMAL128
                )
                },
            )
        }.sortedWith(
            compareByDescending<CategorySpend> { it.current }.thenByDescending { it.average ?: BigDecimal.ZERO }
        )
        return CategoryComparison(spends, count, missing.toList())
    }

    private fun sameCurrency(currency: String, rates: RateTable): Boolean =
        currency.trim().equals(rates.baseCurrency.trim(), ignoreCase = true)

    /** A stored double as the decimal the user entered; summing in SQL leaves noise far below 1e-8. */
    private fun money(value: Double): BigDecimal = value.toBigDecimal().setScale(MoneyScale, RoundingMode.HALF_EVEN)

    /** How many earlier periods the comparison averages. */
    const val Previous = 3
}
