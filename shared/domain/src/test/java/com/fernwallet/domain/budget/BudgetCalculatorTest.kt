@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.domain.budget

import com.fernwallet.data.insights.CategoryFlowRow
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.domain.insights.RateTable
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class BudgetCalculatorTest {
    private val utc = ZoneId.of("UTC")
    private val berlin = ZoneId.of("Europe/Berlin")
    private val cash = UUID.randomUUID()
    private val euro = UUID.randomUUID()
    private val yen = UUID.randomUUID()
    private val food = UUID.randomUUID()
    private val fun_ = UUID.randomUUID()
    private val currencies = mapOf(cash to "USD", euro to "EUR", yen to "JPY")
    private val rates = RateTable("USD", mapOf("EUR" to 0.5, "JPY" to 0.0))
    private val period = MonthBucket(0, Instant.EPOCH, Instant.ofEpochSecond(100))

    private fun budget(
        limit: String = "100",
        accounts: Set<UUID> = emptySet(),
        categories: Set<UUID> = emptySet(),
        createdAt: Instant? = null,
    ) = BudgetDefinition(UUID.randomUUID(), BigDecimal(limit), BudgetPeriod.MONTH, accounts, categories, createdAt)

    private fun spend(account: UUID, category: UUID?, amount: Double, bucket: Int = 0) =
        CategoryFlowRow(bucket, account, category, amount)

    private fun result(b: BudgetDefinition, vararg rows: CategoryFlowRow) =
        BudgetCalculator.result(b, period, rows.toList(), currencies, rates)

    @Test
    fun `a budget with no accounts or categories counts every expense of the period`() {
        val r = result(budget(), spend(cash, food, 30.0), spend(cash, null, 20.0), spend(cash, food, 99.0, bucket = 1))

        r.spent.compareTo(BigDecimal(50)) shouldBe 0
        r.remaining.compareTo(BigDecimal(50)) shouldBe 0
        r.status shouldBe BudgetStatus.Within
        r.ratio shouldBe 0.5
    }

    @Test
    fun `category and account budgets count only theirs, and an uncategorised expense is in no category budget`() {
        val rows = arrayOf(
            spend(cash, food, 10.0),
            spend(cash, fun_, 20.0),
            spend(cash, null, 40.0),
            spend(euro, food, 5.0)
        )

        result(budget(categories = setOf(food)), *rows).spent.compareTo(BigDecimal(20)) shouldBe 0 // 10 + 5 EUR (10 USD)
        result(budget(accounts = setOf(cash)), *rows).spent.compareTo(BigDecimal(70)) shouldBe 0
        result(budget(accounts = setOf(cash), categories = setOf(food, fun_)), *rows).spent.compareTo(BigDecimal(30)) shouldBe 0
    }

    @Test
    fun `other currencies are converted, and one without a rate is left out and named, not counted as zero`() {
        val r = result(budget(), spend(cash, food, 10.0), spend(euro, food, 5.0), spend(yen, food, 5000.0))

        r.spent.compareTo(BigDecimal(20)) shouldBe 0 // 10 + 5 / 0.5
        r.leftOut shouldBe listOf("JPY")
    }

    @Test
    fun `exactly the limit is within, one cent more is over, a zero limit has no ratio`() {
        result(budget("50"), spend(cash, null, 50.0)).status shouldBe BudgetStatus.Within
        val over = result(budget("50"), spend(cash, null, 50.01))
        over.status shouldBe BudgetStatus.Over
        over.remaining.signum() shouldBe -1
        result(budget("0"), spend(cash, null, 1.0)).ratio shouldBe 0.0
    }

    @Test
    fun `history is the earlier periods, newest first, and starts when the budget did`() {
        val periods = listOf(
            MonthBucket(0, Instant.ofEpochSecond(0), Instant.ofEpochSecond(100)),
            MonthBucket(1, Instant.ofEpochSecond(100), Instant.ofEpochSecond(200)),
            MonthBucket(2, Instant.ofEpochSecond(200), Instant.ofEpochSecond(300)),
            MonthBucket(3, Instant.ofEpochSecond(300), Instant.ofEpochSecond(400)), // the current one
        )
        val rows = listOf(
            spend(cash, null, 10.0, 0),
            spend(cash, null, 20.0, 1),
            spend(cash, null, 130.0, 2),
            spend(cash, null, 5.0, 3)
        )

        val all = BudgetCalculator.history(budget(), periods, rows, currencies, rates)
        all.map { it.period.index } shouldBe listOf(2, 1, 0)
        all.map { it.status } shouldBe listOf(BudgetStatus.Over, BudgetStatus.Within, BudgetStatus.Within)

        // made in the middle of period 1: period 0 happened before it existed
        val young = BudgetCalculator.history(
            budget(createdAt = Instant.ofEpochSecond(150)),
            periods,
            rows,
            currencies,
            rates
        )
        young.map { it.period.index } shouldBe listOf(2, 1)
    }

    @Test
    fun `a month follows the start day, and a short month clamps it`() {
        fun month(date: String, startDay: Int) = BudgetPeriods.containing(
            BudgetPeriod.MONTH,
            LocalDate.parse(date),
            startDay,
            DayOfWeek.MONDAY,
            utc
        )

        month("2026-12-10", 1).let {
            it.start shouldBe Instant.parse("2026-12-01T00:00:00Z")
            it.end shouldBe Instant.parse("2027-01-01T00:00:00Z")
        }
        month("2026-12-10", 15).let {
            it.start shouldBe Instant.parse("2026-11-15T00:00:00Z")
            it.end shouldBe Instant.parse("2026-12-15T00:00:00Z")
        }
        month("2026-03-05", 31).start shouldBe Instant.parse("2026-02-28T00:00:00Z") // February has no 31st
        month("2026-03-05", 31).end shouldBe Instant.parse("2026-03-31T00:00:00Z")
    }

    @Test
    fun `a week starts on the user's first day, a year on the January month start`() {
        fun week(date: String, first: DayOfWeek) = BudgetPeriods.containing(
            BudgetPeriod.WEEK,
            LocalDate.parse(date),
            1,
            first,
            utc
        )

        week("2026-12-09", DayOfWeek.MONDAY).start shouldBe Instant.parse("2026-12-07T00:00:00Z")
        week("2026-12-09", DayOfWeek.SUNDAY).start shouldBe Instant.parse("2026-12-06T00:00:00Z")
        week("2026-12-07", DayOfWeek.MONDAY).start shouldBe Instant.parse("2026-12-07T00:00:00Z") // the first day itself
        week("2026-12-13", DayOfWeek.MONDAY).end shouldBe Instant.parse("2026-12-14T00:00:00Z")

        fun year(date: String, startDay: Int) = BudgetPeriods.containing(
            BudgetPeriod.YEAR,
            LocalDate.parse(date),
            startDay,
            DayOfWeek.MONDAY,
            utc
        )
        year("2026-12-31", 1).let {
            it.start shouldBe Instant.parse("2026-01-01T00:00:00Z")
            it.end shouldBe Instant.parse("2027-01-01T00:00:00Z")
        }
        year("2026-01-10", 15).start shouldBe Instant.parse("2025-01-15T00:00:00Z") // before Jan 15: still last year's
        year("2026-01-15", 15).start shouldBe Instant.parse("2026-01-15T00:00:00Z")
    }

    @Test
    fun `periods are contiguous across a clock change, and the last one holds now`() {
        val now = Instant.parse("2026-11-02T12:00:00Z")
        val periods = BudgetPeriods.lastPeriods(BudgetPeriod.WEEK, now, previous = 6, 1, DayOfWeek.MONDAY, berlin)

        periods.size shouldBe 7
        periods.zipWithNext().forEach { (a, b) -> a.end shouldBe b.start }
        (periods.last().start <= now && now < periods.last().end) shouldBe true
        periods.map { it.index } shouldBe (0..6).toList()
        // The week of Oct 26 is 169 hours long: summer time ended on Sunday, Oct 25 in 2026... the week of Oct 19 is.
        periods.any { java.time.Duration.between(it.start, it.end).toHours() == 169L } shouldBe true

        val months = BudgetPeriods.lastPeriods(BudgetPeriod.MONTH, now, 3, 1, DayOfWeek.MONDAY, utc)
        months.map {
            it.start
        } shouldBe listOf("2026-08-01", "2026-09-01", "2026-10-01", "2026-11-01").map { Instant.parse("${it}T00:00:00Z") }
    }

    @Test
    fun `a stored period reads back, and an unknown one is the monthly budget it used to be`() {
        BudgetPeriod.parse("WEEK") shouldBe BudgetPeriod.WEEK
        BudgetPeriod.parse("YEAR") shouldBe BudgetPeriod.YEAR
        BudgetPeriod.parse("MONTH") shouldBe BudgetPeriod.MONTH
        BudgetPeriod.parse(null) shouldBe BudgetPeriod.MONTH
        BudgetPeriod.parse("QUARTER") shouldBe BudgetPeriod.MONTH
        BudgetPeriod.parse("week") shouldBe BudgetPeriod.MONTH
    }
}
