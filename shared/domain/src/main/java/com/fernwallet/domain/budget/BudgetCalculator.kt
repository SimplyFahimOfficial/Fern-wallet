@file:Suppress("DataClassTypedIDs", "DataClassDefaultValues", "LoopWithTooManyJumpStatements")

package com.fernwallet.domain.budget

import com.fernwallet.data.insights.CategoryFlowRow
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.domain.insights.InsightPeriods
import com.fernwallet.domain.insights.RateTable
import java.math.BigDecimal
import java.math.MathContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.UUID

/** How long a budget lasts (NEW-08). */
enum class BudgetPeriod {
    /** A month as Home counts it: from the start day of the month setting to the day before the next. */
    MONTH,

    /** Seven days from the first day of the week. */
    WEEK,

    /** Twelve such months, from the one that starts in January. */
    YEAR;

    companion object {
        /** What the database stores; a value this version doesn't know is the monthly budget they all used to be. */
        fun parse(text: String?): BudgetPeriod = entries.firstOrNull { it.name == text } ?: MONTH
    }
}

/**
 * Where a budget's periods begin and end, in the user's time zone with its own clock rules (a day is not always
 * 24 hours). Every period is `[start, end)`, and the next one starts where it ends.
 */
object BudgetPeriods {
    /** The period of [period] that contains [date]. [index] is for the caller's grouped query. */
    fun containing(
        period: BudgetPeriod,
        date: LocalDate,
        startDay: Int,
        firstDayOfWeek: DayOfWeek,
        zone: ZoneId,
        index: Int = 0,
    ): MonthBucket {
        val (from, to) = when (period) {
            BudgetPeriod.MONTH -> {
                val month = InsightPeriods.monthOf(date, startDay)
                InsightPeriods.start(month, startDay) to InsightPeriods.start(month.plusMonths(1), startDay)
            }

            BudgetPeriod.WEEK -> {
                val first = date.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
                first to first.plusWeeks(1)
            }

            BudgetPeriod.YEAR -> {
                val january = YearMonth.of(date.year, 1)
                val thisYear = InsightPeriods.start(january, startDay)
                val first = if (date >= thisYear) january else january.minusYears(1)
                InsightPeriods.start(first, startDay) to InsightPeriods.start(first.plusYears(1), startDay)
            }
        }
        return MonthBucket(index, from.atStartOfDay(zone).toInstant(), to.atStartOfDay(zone).toInstant())
    }

    /**
     * The period holding [now] and the [previous] ones before it, oldest first, indexed from 0. Each ends where the
     * next begins.
     */
    fun lastPeriods(
        period: BudgetPeriod,
        now: Instant,
        previous: Int,
        startDay: Int,
        firstDayOfWeek: DayOfWeek,
        zone: ZoneId,
    ): List<MonthBucket> {
        val periods = ArrayList<MonthBucket>()
        var current = containing(period, now.atZone(zone).toLocalDate(), startDay, firstDayOfWeek, zone)
        periods += current
        repeat(previous) {
            // the day before this one starts is in the previous period
            val dayBefore = current.start.atZone(zone).toLocalDate().minusDays(1)
            current = containing(period, dayBefore, startDay, firstDayOfWeek, zone)
            periods += current
        }
        return periods.asReversed().mapIndexed { i, bucket -> bucket.copy(index = i) }
    }
}

/** A budget as the calculator needs it. An empty [accountIds] or [categoryIds] means all of them. */
data class BudgetDefinition(
    val id: UUID,
    val limit: BigDecimal,
    val period: BudgetPeriod,
    val accountIds: Set<UUID>,
    val categoryIds: Set<UUID>,
    /** Periods that ended before this are not part of the history; null (an older budget): every period counts. */
    val createdAt: Instant?,
)

enum class BudgetStatus {
    /** Spent no more than the limit. */
    Within,

    /** Spent more than the limit. */
    Over,
}

/** One period of one budget. */
data class BudgetResult(
    val period: MonthBucket,
    val limit: BigDecimal,
    val spent: BigDecimal,
    /** Currencies of expenses left out of [spent]: no usable exchange rate (FIN-03). Sorted. */
    val leftOut: List<String>,
) {
    /** What is left of the limit; below zero when [status] is [BudgetStatus.Over]. */
    val remaining: BigDecimal get() = limit - spent
    val status: BudgetStatus get() = if (spent > limit) BudgetStatus.Over else BudgetStatus.Within

    /** Spent as a share of the limit; 0 for a limit of 0. */
    val ratio: Double get() = if (limit.signum() <= 0) 0.0 else spent.divide(limit, MathContext.DECIMAL64).toDouble()
}

/**
 * What a budget has spent, and how past periods went (NEW-08). Pure: the grouped expense rows, accounts' currencies
 * and rates go in.
 *
 * - **What counts**: expenses only. Income and transfers (money moving between the user's own accounts) never do. A
 *   budget with accounts counts those accounts; with categories, those categories (an uncategorised expense is in no
 *   category budget); with neither, every expense. This is the rule budgets always had.
 * - **Currencies**: each expense is converted with today's rate into the base currency. An account whose currency has
 *   no usable rate is left out and named in [BudgetResult.leftOut]; before, it counted as zero without a word.
 * - **Rollover is not here.** Carrying what was left or overspent into the next period changes what "remaining"
 *   means and needs its own decisions (what a late edit does, what a deleted period does); it stays deferred.
 */
object BudgetCalculator {
    fun result(
        budget: BudgetDefinition,
        period: MonthBucket,
        rows: List<CategoryFlowRow>,
        accountCurrency: Map<UUID, String>,
        rates: RateTable,
    ): BudgetResult {
        var spent = BigDecimal.ZERO
        val leftOut = sortedSetOf<String>()
        for (row in rows) {
            if (row.bucket != period.index) continue
            if (budget.accountIds.isNotEmpty() && row.accountId !in budget.accountIds) continue
            if (budget.categoryIds.isNotEmpty() && row.categoryId !in budget.categoryIds) continue
            val currency = accountCurrency[row.accountId] ?: rates.baseCurrency
            val value = rates.toBase(row.amount.toBigDecimal(), currency)
            if (value == null) leftOut += currency.trim().uppercase() else spent += value
        }
        return BudgetResult(period, budget.limit, spent, leftOut.toList())
    }

    /**
     * The results of the periods before the current one (the last element of [periods]), newest first. A budget made
     * during a period has no history for the ones before it.
     */
    fun history(
        budget: BudgetDefinition,
        periods: List<MonthBucket>,
        rows: List<CategoryFlowRow>,
        accountCurrency: Map<UUID, String>,
        rates: RateTable,
    ): List<BudgetResult> = periods.dropLast(1).asReversed()
        .filter { budget.createdAt == null || it.end > budget.createdAt }
        .map { result(budget, it, rows, accountCurrency, rates) }
}
