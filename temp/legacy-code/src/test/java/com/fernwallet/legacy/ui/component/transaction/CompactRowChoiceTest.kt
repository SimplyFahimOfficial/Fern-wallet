package com.fernwallet.legacy.ui.component.transaction

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class CompactRowChoiceTest {
    private val paid = Transaction(
        accountId = UUID.randomUUID(),
        type = TransactionType.EXPENSE,
        amount = BigDecimal.TEN,
        dateTime = Instant.parse("2026-12-01T10:00:00Z"),
    )
    private val planned = Transaction(
        accountId = UUID.randomUUID(),
        type = TransactionType.EXPENSE,
        amount = BigDecimal.TEN,
        dueDate = Instant.parse("2026-12-05T10:00:00Z"),
    )

    @Test
    fun `a paid transaction is compact only when the setting is on`() {
        usesCompactRow(compactSetting = true, transaction = paid) shouldBe true
        usesCompactRow(compactSetting = false, transaction = paid) shouldBe false
    }

    @Test
    fun `an unpaid transaction keeps its card so its due date and actions stay`() {
        usesCompactRow(compactSetting = true, transaction = planned) shouldBe false
    }
}
