package com.fernwallet.loans.loan.data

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
}
