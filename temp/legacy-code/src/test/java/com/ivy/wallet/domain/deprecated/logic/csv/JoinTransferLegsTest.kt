package com.ivy.wallet.domain.deprecated.logic.csv

import com.ivy.base.model.TransactionType
import com.ivy.wallet.domain.deprecated.logic.csv.model.AccountSpec
import com.ivy.wallet.domain.deprecated.logic.csv.model.CsvDraft
import com.ivy.wallet.domain.deprecated.logic.csv.model.CsvSlot
import io.kotest.matchers.shouldBe
import org.junit.Test

/**
 * Financisto's two-row transfers (PR-13 review). The join sees every row in the file's order, rejected rows included,
 * so the row after a transfer is always its partner and an unrelated row can never take that place.
 */
class JoinTransferLegsTest {
    private fun spec(name: String) = AccountSpec(name, currency = null, color = null, icon = null, orderNum = null)

    private fun draft(row: Int, type: TransactionType, account: String, amount: Double = 10.0) = CsvDraft(
        rows = listOf(row),
        cells = listOf("row $row"),
        type = type,
        csvAmount = -amount,
        amount = amount,
        toAmount = null,
        dateTime = null,
        dueDate = null,
        account = spec(account),
        toAccount = null,
    )

    private fun transfer(row: Int, account: String, amount: Double = 100.0) =
        CsvSlot(row, draft(row, TransactionType.TRANSFER, account, amount), isTransfer = true)

    private fun normal(row: Int, account: String, amount: Double = 10.0) =
        CsvSlot(row, draft(row, TransactionType.EXPENSE, account, amount), isTransfer = false)

    private fun rejected(row: Int, wasTransfer: Boolean = false) = CsvSlot(row, null, wasTransfer)

    @Test
    fun `two rows become one transfer that keeps the first row and takes the second row's account and amount`() {
        val result = joinTransferLegs(listOf(transfer(0, "Cash", 100.0), normal(1, "Savings", 90.0), normal(2, "Card")))

        result.mergedCount shouldBe 1
        result.rejected shouldBe emptyList()
        result.drafts.map { it.rows } shouldBe listOf(listOf(0, 1), listOf(2))
        result.drafts[0].let {
            it.type shouldBe TransactionType.TRANSFER
            it.account.name shouldBe "Cash"
            it.amount shouldBe 100.0
            it.toAccount?.name shouldBe "Savings"
            it.toAmount shouldBe 90.0
        }
    }

    @Test
    fun `a rejected second row refuses the first and leaves the next row alone`() {
        val result = joinTransferLegs(listOf(transfer(0, "Cash"), rejected(1), normal(2, "Card")))

        result.drafts.map { it.rows } shouldBe listOf(listOf(2))
        result.drafts[0].type shouldBe TransactionType.EXPENSE
        result.rejected shouldBe listOf(0)
        result.mergedCount shouldBe 0
    }

    @Test
    fun `a rejected first row refuses the second and leaves the next row alone`() {
        val result = joinTransferLegs(listOf(rejected(0, wasTransfer = true), normal(1, "Savings"), normal(2, "Card")))

        result.drafts.map { it.rows } shouldBe listOf(listOf(2))
        result.rejected shouldBe listOf(1)
    }

    @Test
    fun `a transfer with no row after it is refused`() {
        val result = joinTransferLegs(listOf(normal(0, "Card"), transfer(1, "Cash")))

        result.drafts.map { it.rows } shouldBe listOf(listOf(0))
        result.rejected shouldBe listOf(1)
    }

    @Test
    fun `both rows naming one account, in any letter case, are refused`() {
        val result = joinTransferLegs(listOf(transfer(0, "Cash"), normal(1, "CASH")))

        result.drafts shouldBe emptyList()
        result.rejected shouldBe listOf(0, 1)
    }

    @Test
    fun `rows that are not transfers pass through in order, rejected ones stay out`() {
        val result = joinTransferLegs(listOf(normal(0, "A"), rejected(1), normal(2, "B")))

        result.drafts.map { it.rows } shouldBe listOf(listOf(0), listOf(2))
        result.rejected shouldBe emptyList()
        result.mergedCount shouldBe 0
    }

    @Test
    fun `two pairs in a row are two transfers`() {
        val result = joinTransferLegs(
            listOf(transfer(0, "A"), normal(1, "B"), transfer(2, "C"), normal(3, "D")),
        )

        result.mergedCount shouldBe 2
        result.drafts.map { it.account.name to it.toAccount?.name } shouldBe listOf("A" to "B", "C" to "D")
    }
}
