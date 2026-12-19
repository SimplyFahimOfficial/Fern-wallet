package com.fernwallet.domain.insights

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class InsightPeriodsTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")

    @Test
    fun `a period starts on the start day, clamped to short months`() {
        InsightPeriods.start(YearMonth.of(2026, 2), 31) shouldBe LocalDate.of(2026, 2, 28)
        InsightPeriods.start(YearMonth.of(2024, 2), 31) shouldBe LocalDate.of(2024, 2, 29)
        InsightPeriods.start(YearMonth.of(2026, 3), 15) shouldBe LocalDate.of(2026, 3, 15)
        InsightPeriods.monthOf(LocalDate.of(2026, 3, 14), 15) shouldBe YearMonth.of(2026, 2)
        InsightPeriods.monthOf(LocalDate.of(2026, 3, 15), 15) shouldBe YearMonth.of(2026, 3)
        InsightPeriods.monthOf(LocalDate.of(2026, 3, 1), 1) shouldBe YearMonth.of(2026, 3)
        // a start day of 31 in February: the period containing Feb 28 starts that day, as TimePeriod does
        InsightPeriods.monthOf(LocalDate.of(2026, 2, 28), 31) shouldBe YearMonth.of(2026, 2)
    }

    @Test
    fun `the periods are contiguous and the last one ends now`() {
        val now = Instant.parse("2026-12-15T10:00:00Z")
        val buckets = InsightPeriods.buckets(now, utc, startDay = 1, months = 6, first = null)

        buckets.size shouldBe 6
        buckets.first().start shouldBe Instant.parse("2026-07-01T00:00:00Z")
        buckets.zipWithNext().forEach { (a, b) -> a.end shouldBe b.start }
        buckets.last().start shouldBe Instant.parse("2026-12-01T00:00:00Z")
        buckets.last().end shouldBe now.plusMillis(1) // includes a transaction at this very instant, nothing later
        buckets.map { it.index } shouldBe (0..5).toList()
    }

    @Test
    fun `a day 15 start gives periods from the 15th`() {
        val now = Instant.parse("2026-12-10T10:00:00Z") // still in the period that began on Nov 15
        val buckets = InsightPeriods.buckets(now, utc, startDay = 15, months = 2, first = null)

        buckets[0].start shouldBe Instant.parse("2026-10-15T00:00:00Z")
        buckets[0].end shouldBe Instant.parse("2026-11-15T00:00:00Z")
        buckets[1].start shouldBe Instant.parse("2026-11-15T00:00:00Z")
    }

    @Test
    fun `bounds follow the time zone's own rules across a clock change`() {
        val now = Instant.parse("2026-12-15T10:00:00Z")
        val buckets = InsightPeriods.buckets(now, berlin, startDay = 1, months = 9, first = null)

        // Berlin is UTC+2 in summer and UTC+1 in winter: midnight local is not midnight UTC.
        buckets.first { it.start == Instant.parse("2026-03-31T22:00:00Z") }.index shouldBe 0 // Apr 1, CEST
        buckets.last().start shouldBe Instant.parse("2026-11-30T23:00:00Z") // Dec 1, CET
    }

    @Test
    fun `all history starts at the first transaction's period, and at least one period exists`() {
        val now = Instant.parse("2026-12-15T10:00:00Z")

        InsightPeriods.buckets(now, utc, 1, null, Instant.parse("2025-10-20T00:00:00Z")).size shouldBe 15
        InsightPeriods.buckets(now, utc, 1, null, null).size shouldBe 1
        InsightPeriods.buckets(now, utc, 1, null, Instant.parse("2026-12-02T00:00:00Z")).size shouldBe 1
    }

    @Test
    fun `a very old wallet is capped, older history is the opening balance`() {
        val now = Instant.parse("2026-12-15T10:00:00Z")

        InsightPeriods.buckets(now, utc, 1, null, Instant.parse("1900-01-01T00:00:00Z")).size shouldBe 480
    }
}
