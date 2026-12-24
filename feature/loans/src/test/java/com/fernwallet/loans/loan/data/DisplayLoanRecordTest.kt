package com.fernwallet.loans.loan.data

import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.legacy.datamodel.LoanRecord
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant
import java.util.UUID

class DisplayLoanRecordTest {
    private fun display(recordCurrency: String, loanCurrency: String, converted: Double?) = DisplayLoanRecord(
        loanRecord = LoanRecord(
            amount = 10.0,
            dateTime = Instant.EPOCH,
            loanId = UUID.randomUUID(),
            convertedAmount = converted,
            loanRecordType = LoanRecordType.DECREASE,
        ),
        loanRecordCurrencyCode = recordCurrency,
        loanCurrencyCode = loanCurrency,
    )

    @Test
    fun `only a record in another currency without a conversion is unconverted`() {
        display("EUR", "USD", null).unconverted shouldBe true
        display("EUR", "USD", 11.0).unconverted shouldBe false
        display("USD", "USD", null).unconverted shouldBe false
    }

    @Test
    fun `unconverted currencies are listed once, upper case and sorted`() {
        val records = listOf(
            display("eur", "USD", null),
            display("EUR", "USD", null),
            display("inr", "USD", null),
            display("GBP", "USD", 12.0),
        )

        records.unconvertedCurrencies() shouldBe listOf("EUR", "INR")
    }

    private fun record(
        amount: Double,
        type: LoanRecordType = LoanRecordType.DECREASE,
        interest: Boolean = false,
        converted: Double? = null,
        currency: String = "USD",
    ) = DisplayLoanRecord(
        loanRecord = LoanRecord(
            amount = amount,
            dateTime = Instant.EPOCH,
            loanId = UUID.randomUUID(),
            convertedAmount = converted,
            interest = interest,
            loanRecordType = type,
        ),
        loanRecordCurrencyCode = currency,
        loanCurrencyCode = "USD",
    )

    @Test
    fun `paid, interest and total skip a record that cannot be converted`() {
        val figures = listOf(
            record(40.0),
            record(10.0, converted = 11.0, currency = "EUR"),
            record(3.0, interest = true),
            record(25.0, LoanRecordType.INCREASE),
            record(100.0, currency = "EUR"), // no conversion: left out, never added as 100 USD
            record(500.0, LoanRecordType.INCREASE, currency = "EUR"),
        ).figures(loanAmount = 1000.0)

        figures shouldBe LoanFigures(paid = 51.0, interestPaid = 3.0, total = 1025.0)
    }

    @Test
    fun `a record whose account is gone is not called another currency`() {
        val gone = DisplayLoanRecord(
            loanRecord = LoanRecord(
                amount = 10.0,
                dateTime = Instant.EPOCH,
                loanId = UUID.randomUUID(),
                accountId = UUID.randomUUID(), // an account that no longer exists: no `account` to read a currency from
                loanRecordType = LoanRecordType.DECREASE,
            ),
            account = null,
            loanRecordCurrencyCode = "USD", // the fallback when the account is unknown, here the base currency
            loanCurrencyCode = "EUR",
        )

        gone.unconverted shouldBe false
    }
}
