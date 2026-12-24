@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.domain.insights

import com.fernwallet.data.insights.CategoryFlowRow
import com.fernwallet.data.insights.FlowKind
import com.fernwallet.data.insights.FlowRow
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.data.insights.OpeningBucket
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class InsightsCalculatorTest {
    private val day = 86_400L
    private val jan = bucket(0, 0, 31)
    private val feb = bucket(1, 31, 59)
    private val mar = bucket(2, 59, 90)
    private val months = listOf(jan, feb, mar)
    private val usd = RateTable("USD", mapOf("EUR" to 0.5, "JPY" to 0.0, "BTC" to Double.NaN))

    private val cash = account("USD")
    private val euro = account("EUR")

    private fun bucket(index: Int, fromDay: Int, toDay: Int) =
        MonthBucket(index, Instant.ofEpochSecond(fromDay * day), Instant.ofEpochSecond(toDay * day))

    private fun account(
        currency: String,
        card: Boolean = false,
        included: Boolean = true,
        opening: String? = null,
        openingDay: Int = 0,
    ) = InsightAccount(
        id = UUID.randomUUID(),
        currency = currency,
        isCreditCard = card,
        includeInBalance = included,
        cardOpening = opening?.let(::BigDecimal),
        cardOpeningAt = opening?.let { Instant.ofEpochSecond(openingDay * day) },
    )

    private fun flow(bucket: Int, account: InsightAccount, kind: FlowKind, amount: Double) =
        FlowRow(bucket, account.id, kind, amount)

    private fun series(
        accounts: List<InsightAccount>,
        rows: List<FlowRow>,
        loans: List<InsightLoan> = emptyList(),
        rates: RateTable = usd,
    ) = InsightsCalculator.series(months, accounts, rows, loans, rates)

    private fun BigDecimal.shouldEqual(expected: String) = compareTo(BigDecimal(expected)) shouldBe 0

    @Test
    fun `net worth at each month end is the opening balance plus the periods so far`() {
        val result = series(
            listOf(cash),
            listOf(
                flow(OpeningBucket, cash, FlowKind.INCOME, 1000.0),
                flow(0, cash, FlowKind.EXPENSE, 200.0),
                flow(1, cash, FlowKind.INCOME, 500.0),
                flow(1, cash, FlowKind.EXPENSE, 50.5),
                flow(2, cash, FlowKind.EXPENSE, 1500.0), // overdrawn at the end of March
            ),
        )

        result.points.map { it.netWorth.toPlainString() } shouldBe
            listOf("800.00000000", "1249.50000000", "-250.50000000")
        result.points[0].assets.shouldEqual("800")
        result.points[2].assets.shouldEqual("0")
        result.points[2].liabilities.shouldEqual("250.5") // an overdrawn account is owed money
        result.points[1].income.shouldEqual("500")
        result.points[1].expenses.shouldEqual("50.5")
    }

    @Test
    fun `a transfer moves money between accounts without changing net worth, each side at its own amount`() {
        // 100 USD leaves cash; 49 EUR arrives (a fee and a rate: 49 EUR is 98 USD at 0.5).
        val result = series(
            listOf(cash, euro),
            listOf(
                flow(OpeningBucket, cash, FlowKind.INCOME, 1000.0),
                flow(0, cash, FlowKind.TRANSFER_OUT, 100.0),
                flow(0, euro, FlowKind.TRANSFER_IN, 49.0),
            ),
        )

        result.points[0].assets.shouldEqual("998") // 900 + 98: the 2 USD fee is lost, nothing else is
        result.points[0].income.shouldEqual("0")
        result.points[0].expenses.shouldEqual("0") // a transfer is not spending
        result.convertedAtCurrentRates shouldBe true
    }

    @Test
    fun `a credit card is a liability from the period it started, and its spending is an expense`() {
        val card = account("USD", card = true, opening = "300", openingDay = 40) // starts in February
        val result = series(
            listOf(cash, card),
            listOf(
                flow(OpeningBucket, cash, FlowKind.INCOME, 1000.0),
                flow(1, card, FlowKind.EXPENSE, 80.0),
                flow(2, card, FlowKind.TRANSFER_IN, 100.0), // a payment from cash
                flow(2, cash, FlowKind.TRANSFER_OUT, 100.0),
            ),
        )

        result.points[0].liabilities.shouldEqual("0") // the card was not known yet
        result.points[1].liabilities.shouldEqual("380") // 300 outstanding + 80 spent
        result.points[2].liabilities.shouldEqual("280")
        result.points[2].assets.shouldEqual("900")
        result.points[1].expenses.shouldEqual("80")
    }

    @Test
    fun `an account outside the balance is not net worth, but a hidden card's spending is cash flow`() {
        val savings = account("USD", included = false)
        val hiddenCard = account("USD", card = true, included = false)
        val result = series(
            listOf(cash, savings, hiddenCard),
            listOf(
                flow(0, cash, FlowKind.INCOME, 10.0),
                flow(0, savings, FlowKind.INCOME, 5000.0),
                flow(0, hiddenCard, FlowKind.EXPENSE, 40.0),
            ),
        )

        result.points[0].netWorth.shouldEqual("10")
        result.points[0].income.shouldEqual("10") // not the 5,000 of the hidden savings
        result.points[0].expenses.shouldEqual("40")
    }

    @Test
    fun `a currency without a usable rate is left out and named, never counted as zero or one to one`() {
        val yen = account("JPY") // rate 0
        val coin = account("BTC") // rate not a number
        val result = series(
            listOf(cash, yen, coin),
            listOf(
                flow(0, cash, FlowKind.INCOME, 10.0),
                flow(0, yen, FlowKind.INCOME, 1_000_000.0),
                flow(0, coin, FlowKind.INCOME, 2.0),
            ),
        )

        result.missingRates shouldBe listOf("BTC", "JPY")
        result.points[0].netWorth.shouldEqual("10")
    }

    @Test
    fun `values are converted at today's rate, and the series says so`() {
        val result = series(listOf(euro), listOf(flow(0, euro, FlowKind.INCOME, 10.0)))

        result.points[0].netWorth.shouldEqual("20") // 10 EUR at 0.5 EUR per USD
        result.convertedAtCurrentRates shouldBe true
        series(listOf(cash), listOf(flow(0, cash, FlowKind.INCOME, 1.0))).convertedAtCurrentRates shouldBe false
    }

    @Test
    fun `summing in SQL leaves float noise that never reaches the figures`() {
        val result = series(listOf(cash), listOf(flow(0, cash, FlowKind.INCOME, 0.1 + 0.2)))

        result.points[0].netWorth.toPlainString() shouldBe "0.30000000"
    }

    @Test
    fun `loans are what is still owed, borrowed a liability and lent an asset`() {
        val borrowed = InsightLoan(
            id = UUID.randomUUID(),
            borrowed = true,
            currency = "USD",
            startedAt = Instant.ofEpochSecond(35 * day),
            principal = BigDecimal(1000),
            changes = listOf(
                LoanChange(Instant.ofEpochSecond(70 * day), BigDecimal(-400)), // repaid in March
                LoanChange(Instant.ofEpochSecond(72 * day), BigDecimal(100)), // increased
            ),
        )
        val lent = InsightLoan(
            id = UUID.randomUUID(),
            borrowed = false,
            currency = "EUR",
            startedAt = null,
            principal = BigDecimal(50),
            changes = emptyList(),
        )

        val result = series(emptyList(), emptyList(), listOf(borrowed, lent))

        result.points[0].liabilities.shouldEqual("0") // taken in February
        result.points[0].assets.shouldEqual("100") // 50 EUR lent, at 0.5
        result.points[1].liabilities.shouldEqual("1000")
        result.points[2].liabilities.shouldEqual("700")
        result.points[2].netWorth.shouldEqual("-600")
    }

    @Test
    fun `a loan with a record saved without its conversion is left out and reported apart from missing rates`() {
        val loan = InsightLoan(
            id = UUID.randomUUID(),
            borrowed = true,
            currency = "USD",
            startedAt = null,
            principal = BigDecimal(1000),
            // A repayment in EUR that was never converted: at face value it would be taken off as 400 USD.
            changes = listOf(LoanChange(Instant.ofEpochSecond(70 * day), BigDecimal(-400))),
            unconverted = listOf("eur"),
        )

        val result = series(emptyList(), emptyList(), listOf(loan))

        result.points.forEach { it.liabilities.shouldEqual("0") }
        // Not a rate problem: adding a rate does not change a stored record, so it is reported apart.
        result.missingRates shouldBe emptyList()
        result.unconvertedLoanRecords shouldBe listOf("EUR")
    }

    @Test
    fun `planned payments change only the projection`() {
        val rows = listOf(
            flow(0, cash, FlowKind.EXPENSE, 30.0),
            flow(0, cash, FlowKind.INCOME, 5.0),
            flow(0, euro, FlowKind.TRANSFER_IN, 10.0),
            flow(0, cash, FlowKind.TRANSFER_OUT, 12.0),
        )

        InsightsCalculator.plannedImpact(rows, listOf(cash, euro), usd).shouldEqual("-17") // -30 + 5 + 20 - 12
        InsightsCalculator.plannedImpact(rows, listOf(account("USD")), usd).shouldEqual("0") // unknown accounts: none
    }

    @Test
    fun `categories are compared with the mean of the previous periods that have history`() {
        val food = UUID.randomUUID()
        val fun_ = UUID.randomUUID()
        val four = listOf(bucket(0, 0, 31), bucket(1, 31, 59), bucket(2, 59, 90), bucket(3, 90, 100))
        val rows = listOf(
            CategoryFlowRow(0, cash.id, food, 100.0),
            CategoryFlowRow(1, cash.id, food, 200.0),
            CategoryFlowRow(2, cash.id, food, 300.0),
            CategoryFlowRow(3, cash.id, food, 400.0),
            CategoryFlowRow(3, cash.id, fun_, 50.0),
            CategoryFlowRow(2, euro.id, null, 10.0), // 20 USD, uncategorised
        )

        val full = InsightsCalculator.categoryComparison(four, listOf(cash, euro), rows, usd, Instant.EPOCH)
        full.periodsAveraged shouldBe 3
        full.rows.first().categoryId shouldBe food
        full.rows.first().current.shouldEqual("400")
        full.rows.first().average!!.shouldEqual("200") // (100 + 200 + 300) / 3
        full.rows.first { it.categoryId == fun_ }.average!!.shouldEqual("0")
        full.rows.first {
            it.categoryId == null
        }.average!!.setScale(6, java.math.RoundingMode.HALF_UP).toPlainString() shouldBe "6.666667" // 20 USD over three periods

        // The wallet's first transaction is in the third period: only two earlier periods count.
        val young = InsightsCalculator.categoryComparison(
            four,
            listOf(cash, euro),
            rows,
            usd,
            Instant.ofEpochSecond(70 * day)
        )
        young.periodsAveraged shouldBe 1 // only March (it ends after the first transaction)
        young.rows.first().average!!.shouldEqual("300")

        // Nothing earlier: no average, not zero.
        val none = InsightsCalculator.categoryComparison(four, listOf(cash), rows, usd, Instant.ofEpochSecond(95 * day))
        none.periodsAveraged shouldBe 0
        none.rows.first().average shouldBe null
    }

    @Test
    fun `categories leave out accounts that are not counted, and name a missing rate`() {
        val hidden = account("USD", included = false)
        val yen = account("JPY")
        val food = UUID.randomUUID()
        val result = InsightsCalculator.categoryComparison(
            listOf(bucket(0, 0, 31)),
            listOf(cash, hidden, yen),
            listOf(
                CategoryFlowRow(0, cash.id, food, 10.0),
                CategoryFlowRow(0, hidden.id, food, 999.0),
                CategoryFlowRow(0, yen.id, food, 5000.0),
            ),
            usd,
            Instant.EPOCH,
        )

        result.rows.single().current.shouldEqual("10")
        result.missingRates shouldBe listOf("JPY")
    }

    @Test
    fun `the rate table converts like the app's one conversion`() {
        usd.toBase(BigDecimal("100"), "EUR")!!.shouldEqual("200")
        usd.toBase(BigDecimal("100"), "usd")!!.shouldEqual("100")
        usd.toBase(BigDecimal.ZERO, "EUR")!!.shouldEqual("0")
        usd.toBase(BigDecimal.ONE, "JPY") shouldBe null
        RateTable("USD", mapOf("EUR" to 0.511292)).toBase(BigDecimal("100.0"), "EUR")!!
            .setScale(4, java.math.RoundingMode.HALF_UP).toPlainString() shouldBe "195.5830"
    }
}
