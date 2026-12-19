package com.fernwallet.legacy.domain.deprecated.logic

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.IntervalType
import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import com.fernwallet.wallet.domain.deprecated.logic.RecurringSummary
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class RecurringSummaryTest {
    private val food = UUID.randomUUID()
    private fun rule(title: String, category: UUID? = null) = PlannedPaymentRule(
        startDate = Instant.EPOCH, intervalN = 1, intervalType = IntervalType.MONTH, oneTime = false,
        type = TransactionType.EXPENSE, accountId = UUID.randomUUID(), amount = 1.0,
        categoryId = category, title = title,
    )

    @Test
    fun `totals are exact decimals, yearly is twelve months, categories are largest first`() {
        val rent = rule("Rent")
        val groceries = rule("Groceries", food)
        val tea = rule("Tea", food)

        val summary = RecurringSummary.of(
            listOf(
                rent to BigDecimal("0.1"),
                groceries to BigDecimal("0.2"),
                tea to BigDecimal("0.7"),
            ),
            emptyMap(),
        )

        summary.monthly.compareTo(BigDecimal("1.0")) shouldBe 0 // not 0.9999999999999999
        summary.yearly.compareTo(BigDecimal("12.0")) shouldBe 0
        summary.categories.map { it.categoryId to it.monthly.toPlainString() } shouldBe
            listOf(food to "0.9", null to "0.1")
        summary.leftOut shouldBe 0
    }

    @Test
    fun `a rule without an exchange rate is left out and counted, not converted 1 to 1`() {
        val summary = RecurringSummary.of(
            listOf(rule("Rent") to BigDecimal("100"), rule("Netflix EUR") to null),
            emptyMap(),
        )

        summary.monthly shouldBe BigDecimal("100")
        summary.leftOut shouldBe 1
    }

    @Test
    fun `next due dates are the three soonest of the counted rules`() {
        val a = rule("A")
        val b = rule("B")
        val c = rule("C")
        val d = rule("D")
        val missing = rule("No rate")
        val next = mapOf(
            a.id to Instant.ofEpochSecond(400),
            b.id to Instant.ofEpochSecond(100),
            c.id to Instant.ofEpochSecond(300),
            d.id to Instant.ofEpochSecond(200),
            missing.id to Instant.ofEpochSecond(50),
        )

        val summary = RecurringSummary.of(
            listOf(a, b, c, d).map { it to BigDecimal.ONE } + (missing to null),
            next
        )

        summary.next.map { it.title } shouldBe listOf("B", "D", "C")
    }

    @Test
    fun `nothing recurring gives an empty summary`() {
        val summary = RecurringSummary.of(emptyList(), emptyMap())
        summary.monthly.signum() shouldBe 0
        summary.categories shouldBe emptyList()
        summary.next shouldBe emptyList()
    }
}
