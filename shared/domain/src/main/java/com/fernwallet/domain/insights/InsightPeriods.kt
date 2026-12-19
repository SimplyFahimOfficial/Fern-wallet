package com.fernwallet.domain.insights

import com.fernwallet.data.insights.InsightsSql
import com.fernwallet.data.insights.MonthBucket
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * The periods of the trends: the same "months" as Home and Budgets, so a day-15 start gives periods from the
 * 15th to the 14th. A start day past the end of a short month is clamped to its last day (as `TimePeriod`).
 */
object InsightPeriods {
    /** The first day of the period that is named for [month]. */
    fun start(month: YearMonth, startDay: Int): LocalDate = month.atDay(startDay.coerceIn(1, month.lengthOfMonth()))

    /** The month whose period contains [date]. */
    fun monthOf(date: LocalDate, startDay: Int): YearMonth {
        val month = YearMonth.from(date)
        return if (date >= start(month, startDay)) month else month.minusMonths(1)
    }

    /**
     * The periods up to and including the one holding [now], oldest first: [months] of them, or with
     * `null` every period from the one holding [first] (at most [InsightsSql.MaxBuckets]; older history is
     * the opening balance). The last one ends at [now]: it is "so far", and equals the balances.
     */
    fun buckets(now: Instant, zone: ZoneId, startDay: Int, months: Int?, first: Instant?): List<MonthBucket> {
        val current = monthOf(now.atZone(zone).toLocalDate(), startDay)
        val count = when {
            months != null -> months
            first == null -> 1
            else -> {
                val firstMonth = monthOf(first.atZone(zone).toLocalDate(), startDay)
                (java.time.temporal.ChronoUnit.MONTHS.between(firstMonth, current).toInt() + 1)
            }
        }.coerceIn(1, InsightsSql.MaxBuckets)
        return (0 until count).map { i ->
            val month = current.minusMonths((count - 1 - i).toLong())
            val begin = start(month, startDay).atStartOfDay(zone).toInstant()
            val end = start(month.plusMonths(1), startDay).atStartOfDay(zone).toInstant()
            MonthBucket(index = i, start = begin, end = if (i == count - 1) minOf(end, now.plusMillis(1)) else end)
        }
    }
}
