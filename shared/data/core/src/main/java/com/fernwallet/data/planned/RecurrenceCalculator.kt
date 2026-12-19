package com.fernwallet.data.planned

import com.fernwallet.data.model.IntervalType
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * The dates of a recurring planned payment (FIN-04). Occurrence `k` is the anchor plus `k` intervals,
 * always counted from the anchor, never from the previous occurrence: a rule that starts on the 31st
 * is due on 31 Jan, 28/29 Feb, 31 Mar. Dates are local to [ZoneId], at the anchor's wall-clock time:
 * across a daylight-saving change the time of day stays and the offset changes (a time that doesn't
 * exist that day moves forward by the gap).
 */
object RecurrenceCalculator {
    /** Larger intervals aren't real schedules, and the date arithmetic would overflow with big `k`. */
    const val MAX_INTERVAL = 1_000

    fun isValid(intervalN: Int?, intervalType: IntervalType?): Boolean =
        intervalN != null && intervalN in 1..MAX_INTERVAL && intervalType != null

    /** Occurrence [k] (0 is the anchor, negative is before it), or null outside the supported dates. */
    fun occurrence(anchor: Instant, zone: ZoneId, n: Int, type: IntervalType, k: Long): Instant? = try {
        val local = anchor.atZone(zone).toLocalDateTime()
        val steps = n.toLong() * k
        val date = local.toLocalDate().let {
            when (type) {
                IntervalType.DAY -> it.plusDays(steps)
                IntervalType.WEEK -> it.plusWeeks(steps)
                IntervalType.MONTH -> it.plusMonths(steps) // clamps to the month's last day
                IntervalType.YEAR -> it.plusYears(steps)
            }
        }
        LocalDateTime.of(date, local.toLocalTime()).atZone(zone).toInstant()
    } catch (e: DateTimeException) {
        null
    } catch (e: ArithmeticException) {
        null
    }

    /** The occurrence number closest to [at]; the earlier one when [at] is exactly in the middle. */
    fun nearest(anchor: Instant, zone: ZoneId, n: Int, type: IntervalType, at: Instant): Long {
        val from = anchor.atZone(zone).toLocalDate()
        val to = at.atZone(zone).toLocalDate()
        val unit = when (type) {
            IntervalType.DAY -> ChronoUnit.DAYS
            IntervalType.WEEK -> ChronoUnit.WEEKS
            IntervalType.MONTH -> ChronoUnit.MONTHS
            IntervalType.YEAR -> ChronoUnit.YEARS
        }
        val estimate = Math.floorDiv(unit.between(from, to), n.toLong())
        return (estimate - 1..estimate + 1).minBy { k ->
            occurrence(anchor, zone, n, type, k)?.let { abs(it.epochSecond - at.epochSecond) } ?: Long.MAX_VALUE
        }
    }

    /** The first occurrence number at or after [at]. */
    fun firstAtOrAfter(anchor: Instant, zone: ZoneId, n: Int, type: IntervalType, at: Instant): Long {
        var k = nearest(anchor, zone, n, type, at)
        while (occurrence(anchor, zone, n, type, k)?.isBefore(at) == true) k++
        while (occurrence(anchor, zone, n, type, k - 1)?.isBefore(at) == false) k--
        return k
    }
}
