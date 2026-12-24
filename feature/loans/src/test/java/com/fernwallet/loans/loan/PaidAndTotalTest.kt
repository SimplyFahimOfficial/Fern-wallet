package com.fernwallet.loans.loan

import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.data.db.entity.LoanRecordEntity
import com.fernwallet.data.model.LoanType
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class PaidAndTotalTest {
    private val loanId = UUID.randomUUID()

    private fun record(
        amount: Double,
        type: LoanRecordType = LoanRecordType.DECREASE,
        interest: Boolean = false,
        converted: Double? = null,
        account: UUID? = null,
    ) = LoanRecordEntity(
        loanId = loanId,
        amount = amount,
        dateTime = Instant.EPOCH,
        interest = interest,
        loanRecordType = type,
        convertedAmount = converted,
        accountId = account,
    )

    @Test
    fun `ten payments of 0_1 pay off a loan of 1 exactly`() {
        val (paid, total) = paidAndTotal(1.0, List(10) { record(0.1) })

        // Summed as Double this is 0.9999999999999999, and the loan stayed in "pending".
        paid.compareTo(BigDecimal.ONE) shouldBe 0
        (total - paid).signum() shouldBe 0
    }

    @Test
    fun `increases add to the total and interest counts toward neither`() {
        val records = listOf(record(0.2), record(0.1, LoanRecordType.INCREASE), record(5.0, interest = true))

        val (paid, total) = paidAndTotal(1.0, records)

        paid.compareTo(BigDecimal("0.2")) shouldBe 0
        total.compareTo(BigDecimal("1.1")) shouldBe 0
    }

    private val euroAccount = UUID.randomUUID()
    private val currencies = mapOf(euroAccount to "EUR")
    private val currencyOf: (LoanRecordEntity) -> String = { currencies[it.accountId] ?: "USD" }

    @Test
    fun `a record in another currency counts through its stored conversion`() {
        val result = paidAndTotal(
            loanAmount = 1000.0,
            records = listOf(record(100.0, converted = 110.0, account = euroAccount)),
            currencyOf = currencyOf,
            loanCurrency = "USD",
        )

        result.paid.compareTo(BigDecimal("110")) shouldBe 0
        result.leftOut shouldBe emptyList()
    }

    @Test
    fun `a record in another currency without a conversion is left out, never added at its face value`() {
        val result = paidAndTotal(
            loanAmount = 1000.0,
            records = listOf(
                record(100.0, account = euroAccount), // no conversion: 100 EUR is not 100 USD
                record(40.0), // the loan's own currency needs none
                record(25.0, LoanRecordType.INCREASE, account = euroAccount),
            ),
            currencyOf = currencyOf,
            loanCurrency = "USD",
        )

        result.paid.compareTo(BigDecimal("40")) shouldBe 0
        result.total.compareTo(BigDecimal("1000")) shouldBe 0
        result.leftOut shouldBe listOf("EUR")
    }

    @Test
    fun `interest records are not counted and need no conversion`() {
        val result = paidAndTotal(
            loanAmount = 10.0,
            records = listOf(record(5.0, interest = true, account = euroAccount)),
            currencyOf = currencyOf,
            loanCurrency = "USD",
        )

        result.leftOut shouldBe emptyList()
        result.paid.signum() shouldBe 0
    }

    // Base USD; one EUR is 1.1 USD; INR has no rate.
    private val rates: suspend (BigDecimal, String) -> BigDecimal? = { amount, currency ->
        when (currency) {
            "USD" -> amount
            "EUR" -> amount * BigDecimal("1.1")
            else -> null
        }
    }

    private fun balance(type: LoanType, remaining: String, currency: String) =
        LoanBalance(type, BigDecimal(remaining), currency)

    @Test
    fun `loans in other currencies are converted before they are added`() = runTest {
        val totals = loanTotals(
            listOf(
                balance(LoanType.BORROW, "100", "USD"),
                balance(LoanType.BORROW, "100", "EUR"),
                balance(LoanType.LEND, "0.30", "USD"),
            ),
            rates,
        )

        // Before: 100 USD + 100 EUR was shown as "You owe 200 USD".
        totals.owe.compareTo(BigDecimal("210")) shouldBe 0
        totals.owed.compareTo(BigDecimal("0.30")) shouldBe 0
        totals.missingRates shouldBe emptyList()
    }

    @Test
    fun `a loan without a rate is left out and its currency named, even when it is the only one`() = runTest {
        val partial = loanTotals(
            listOf(balance(LoanType.BORROW, "100", "USD"), balance(LoanType.BORROW, "5000", "inr")),
            rates,
        )
        partial.owe.compareTo(BigDecimal("100")) shouldBe 0
        partial.missingRates shouldBe listOf("INR")

        val nothing = loanTotals(listOf(balance(LoanType.LEND, "5000", "INR")), rates)
        nothing.owed.signum() shouldBe 0
        nothing.missingRates shouldBe listOf("INR")
    }

    @Test
    fun `a settled loan needs no rate`() = runTest {
        loanTotals(listOf(balance(LoanType.BORROW, "0.00", "INR")), rates).missingRates shouldBe emptyList()
    }
}
