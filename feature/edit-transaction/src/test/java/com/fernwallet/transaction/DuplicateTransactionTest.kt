package com.fernwallet.transaction

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class DuplicateTransactionTest {
    @Test
    fun `a duplicate keeps the money and drops every link`() {
        val original = Transaction(
            accountId = UUID.randomUUID(),
            type = TransactionType.EXPENSE,
            amount = BigDecimal.TEN,
            loanId = UUID.randomUUID(),
            loanRecordId = UUID.randomUUID(),
            recurringRuleId = UUID.randomUUID(),
            paidFor = Instant.EPOCH,
            dateTime = Instant.EPOCH,
        )
        val id = UUID.randomUUID()
        val at = Instant.ofEpochSecond(1)

        original.duplicated(id, at) shouldBe Transaction(
            id = id,
            accountId = original.accountId,
            type = original.type,
            amount = original.amount,
            dateTime = at,
        )
    }

    @Test
    fun `a duplicate of an unpaid item is still unpaid`() {
        val unpaid = Transaction(
            accountId = UUID.randomUUID(),
            type = TransactionType.EXPENSE,
            amount = BigDecimal.TEN,
            dueDate = Instant.EPOCH,
        )

        val copy = unpaid.duplicated(UUID.randomUUID(), Instant.ofEpochSecond(1))

        copy.dateTime shouldBe null
        copy.dueDate shouldBe Instant.EPOCH
    }
}
