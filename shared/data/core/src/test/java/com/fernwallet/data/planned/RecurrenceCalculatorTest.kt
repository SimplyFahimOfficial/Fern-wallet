package com.fernwallet.data.planned

import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.model.IntervalType.DAY
import com.fernwallet.data.model.IntervalType.MONTH
import com.fernwallet.data.model.IntervalType.WEEK
import com.fernwallet.data.model.IntervalType.YEAR
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceCalculatorTest {
    private val utc = ZoneId.of("UTC")
    private val newYork = ZoneId.of("America/New_York")

    private fun at(zone: ZoneId, text: String): Instant = LocalDateTime.parse(text).atZone(zone).toInstant()

    private fun dates(zone: ZoneId, anchor: String, n: Int, type: IntervalType, count: Int) = (0L until count).map {
        RecurrenceCalculator.occurrence(at(zone, anchor), zone, n, type, it)!!.atZone(zone).toLocalDate().toString()
    }

    @Test
    fun `the 31st clamps to the month end and comes back, because occurrences count from the anchor`() {
        dates(utc, "2027-01-31T09:00", 1, MONTH, 5) shouldBe
            listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30", "2027-05-31")
    }

    @Test
    fun `leap years keep the 29th of February and a yearly rule returns to it`() {
        dates(utc, "2027-01-31T09:00", 1, MONTH, 2).last() shouldBe "2027-02-28"
        dates(utc, "2028-01-31T09:00", 1, MONTH, 2).last() shouldBe "2028-02-29"
        dates(utc, "2024-02-29T09:00", 1, YEAR, 5) shouldBe
            listOf("2024-02-29", "2025-02-28", "2026-02-28", "2027-02-28", "2028-02-29")
    }

    @Test
    fun `intervals greater than one count from the anchor`() {
        dates(utc, "2027-01-31T09:00", 3, MONTH, 3) shouldBe listOf("2027-01-31", "2027-04-30", "2027-07-31")
        dates(utc, "2027-01-04T09:00", 2, WEEK, 3) shouldBe listOf("2027-01-04", "2027-01-18", "2027-02-01")
        dates(utc, "2027-02-27T09:00", 2, DAY, 3) shouldBe listOf("2027-02-27", "2027-03-01", "2027-03-03")
    }

    @Test
    fun `the local time of day survives daylight saving changes`() {
        // US clocks spring forward on 2027-03-14 and fall back on 2027-11-07.
        val daily = dates(newYork, "2027-03-13T08:30", 1, DAY, 3)
        daily shouldBe listOf("2027-03-13", "2027-03-14", "2027-03-15")
        (0L..2L).map {
            RecurrenceCalculator.occurrence(at(newYork, "2027-03-13T08:30"), newYork, 1, DAY, it)!!
                .atZone(newYork).toLocalTime().toString()
        } shouldBe listOf("08:30", "08:30", "08:30")

        val next = RecurrenceCalculator.occurrence(at(newYork, "2027-11-06T08:30"), newYork, 1, DAY, 1)!!
        next shouldBe at(newYork, "2027-11-07T08:30") // 25 hours after the first: the offset changed
        Instant.parse("2027-11-06T12:30:00Z").plusSeconds(25 * 3600) shouldBe next
    }

    @Test
    fun `a time that doesn't exist on a DST day moves forward by the gap`() {
        val anchor = at(newYork, "2027-03-13T02:30")
        val springForward = RecurrenceCalculator.occurrence(anchor, newYork, 1, DAY, 1)!!.atZone(newYork)
        springForward.toLocalDate().toString() shouldBe "2027-03-14"
        springForward.toLocalTime().toString() shouldBe "03:30"
        // The anchor keeps counting: the next day is 02:30 again.
        RecurrenceCalculator.occurrence(anchor, newYork, 1, DAY, 2)!!.atZone(newYork).toLocalTime().toString() shouldBe
            "02:30"
    }

    @Test
    fun `a monthly rule stays on its local day in a zone far from UTC`() {
        // 00:30 on the 1st in Auckland is still the 31st in UTC: counting in UTC would drift the date.
        val auckland = ZoneId.of("Pacific/Auckland")
        dates(auckland, "2027-01-01T00:30", 1, MONTH, 4) shouldBe
            listOf("2027-01-01", "2027-02-01", "2027-03-01", "2027-04-01")
    }

    @Test
    fun `long running rules stay exact`() {
        val anchor = at(utc, "2027-01-31T09:00")
        // Occurrence 1,200 of a monthly rule: 100 years on, still the 31st or the month's last day.
        RecurrenceCalculator.occurrence(anchor, utc, 1, MONTH, 1_200)!!.atZone(utc).toLocalDate().toString() shouldBe
            "2127-01-31"
        RecurrenceCalculator.occurrence(anchor, utc, 1, DAY, 36_500)!!.atZone(utc).toLocalDate().toString() shouldBe
            "2127-01-07" // 100 years of days, 24 leap days short of the same date
        // The date range ends: no exception.
        val interval = RecurrenceCalculator.MAX_INTERVAL
        RecurrenceCalculator.occurrence(anchor, utc, interval, YEAR, 2_000_000_000L) shouldBe null
    }

    @Test
    fun `invalid intervals are refused`() {
        RecurrenceCalculator.isValid(1, DAY) shouldBe true
        RecurrenceCalculator.isValid(RecurrenceCalculator.MAX_INTERVAL, YEAR) shouldBe true
        RecurrenceCalculator.isValid(0, DAY) shouldBe false
        RecurrenceCalculator.isValid(-3, MONTH) shouldBe false
        RecurrenceCalculator.isValid(null, MONTH) shouldBe false
        RecurrenceCalculator.isValid(1, null) shouldBe false
        RecurrenceCalculator.isValid(RecurrenceCalculator.MAX_INTERVAL + 1, DAY) shouldBe false
    }

    @Test
    fun `nearest finds the occurrence a drifted legacy date stands for`() {
        val anchor = at(utc, "2027-01-31T09:00")
        // The old generator added whole months to the previous date: 31 Jan, 28 Feb, 28 Mar.
        RecurrenceCalculator.nearest(anchor, utc, 1, MONTH, at(utc, "2027-03-28T09:00")) shouldBe 2
        RecurrenceCalculator.nearest(anchor, utc, 1, MONTH, at(utc, "2027-02-28T09:00")) shouldBe 1
        RecurrenceCalculator.nearest(anchor, utc, 1, MONTH, at(utc, "2026-12-30T09:00")) shouldBe -1
        RecurrenceCalculator.nearest(anchor, utc, 2, WEEK, at(utc, "2027-03-12T00:00")) shouldBe 3
    }

    @Test
    fun `firstAtOrAfter includes an occurrence exactly at the time`() {
        val anchor = at(utc, "2027-01-31T00:00")
        RecurrenceCalculator.firstAtOrAfter(anchor, utc, 1, MONTH, at(utc, "2027-02-28T00:00")) shouldBe 1
        RecurrenceCalculator.firstAtOrAfter(anchor, utc, 1, MONTH, at(utc, "2027-02-28T00:01")) shouldBe 2

        // Long before the anchor: the result is still the first one that isn't earlier.
        val early = at(utc, "2020-01-01T00:00")
        val k = RecurrenceCalculator.firstAtOrAfter(anchor, utc, 1, MONTH, early)
        (RecurrenceCalculator.occurrence(anchor, utc, 1, MONTH, k)!! >= early) shouldBe true
        (RecurrenceCalculator.occurrence(anchor, utc, 1, MONTH, k - 1)!! < early) shouldBe true
    }
}
