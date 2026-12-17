package com.ivy.loans.loan

import com.ivy.base.model.LoanRecordType
import com.ivy.data.db.entity.LoanRecordEntity
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant
import java.util.UUID

class PaidAndTotalTest {
    private val loanId = UUID.randomUUID()

    private fun record(amount: Double, type: LoanRecordType = LoanRecordType.DECREASE, interest: Boolean = false) =
        LoanRecordEntity(
            loanId = loanId,
            amount = amount,
            dateTime = Instant.EPOCH,
            interest = interest,
            loanRecordType = type,
        )

    @Test
    fun `ten payments of 0_1 pay off a loan of 1 exactly`() {
        val (paid, total) = paidAndTotal(1.0, List(10) { record(0.1) })

        // Summed as Double this is 0.9999999999999999, and the loan stayed in "pending".
        paid shouldBe 1.0
        (paid / total >= 1.0) shouldBe true
    }

    @Test
    fun `increases add to the total and interest counts toward neither`() {
        val records = listOf(record(0.2), record(0.1, LoanRecordType.INCREASE), record(5.0, interest = true))

        paidAndTotal(1.0, records) shouldBe (0.2 to 1.1)
    }
}
