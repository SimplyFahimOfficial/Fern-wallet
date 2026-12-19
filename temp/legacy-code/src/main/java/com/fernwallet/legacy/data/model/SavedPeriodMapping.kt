@file:Suppress("ReturnCount")

package com.fernwallet.legacy.data.model

import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.search.SavedPeriod
import java.time.Instant
import java.time.LocalDate

/**
 * [TimePeriod] as a saved filter keeps it. This month and last month are saved as such, so a saved monthly
 * report is the current month whenever it is used (the start day of the month decides which dates that is).
 */
fun TimePeriod.toSaved(startDayOfMonth: Int, today: LocalDate = LocalDate.now()): SavedPeriod? = when {
    month != null && year != null -> {
        val current = TimePeriod.currentMonthPeriodDate(startDayOfMonth, today)
        val last = current.minusMonths(1)
        when {
            month.monthValue == current.monthValue && year == current.year -> SavedPeriod(SavedPeriod.THIS_MONTH)
            month.monthValue == last.monthValue && year == last.year -> SavedPeriod(SavedPeriod.LAST_MONTH)
            else -> SavedPeriod(SavedPeriod.MONTH, a = year.toLong(), b = month.monthValue.toLong())
        }
    }

    fromToRange != null -> SavedPeriod(
        SavedPeriod.RANGE,
        a = fromToRange.from?.toEpochMilli(),
        b = fromToRange.to?.toEpochMilli(),
    )

    lastNRange != null -> SavedPeriod(
        SavedPeriod.LAST_N,
        a = lastNRange.periodN.toLong(),
        unit = lastNRange.periodType.name,
    )

    else -> null
}

/** The inverse of [toSaved]; null for a period that can't be read (a damaged entry). */
fun SavedPeriod.toTimePeriod(startDayOfMonth: Int, today: LocalDate = LocalDate.now()): TimePeriod? {
    fun month(date: LocalDate) = TimePeriod(month = Month.fromMonthValue(date.monthValue), year = date.year)
    val current = TimePeriod.currentMonthPeriodDate(startDayOfMonth, today)
    return when (kind) {
        SavedPeriod.THIS_MONTH -> month(current)
        SavedPeriod.LAST_MONTH -> month(current.minusMonths(1))
        SavedPeriod.MONTH -> {
            val monthValue = b?.toInt()?.takeIf { it in 1..MonthsInYear } ?: return null
            TimePeriod(month = Month.fromMonthValue(monthValue), year = a?.toInt() ?: return null)
        }

        SavedPeriod.RANGE -> if (a == null && b == null) {
            null
        } else {
            TimePeriod(fromToRange = FromToTimeRange(a?.let(Instant::ofEpochMilli), b?.let(Instant::ofEpochMilli)))
        }

        SavedPeriod.LAST_N -> {
            val unitType = IntervalType.entries.firstOrNull { it.name == unit } ?: return null
            val count = a?.toInt()?.takeIf { it > 0 } ?: return null
            TimePeriod(lastNRange = LastNTimeRange(count, unitType))
        }

        else -> null
    }
}

private const val MonthsInYear = 12
