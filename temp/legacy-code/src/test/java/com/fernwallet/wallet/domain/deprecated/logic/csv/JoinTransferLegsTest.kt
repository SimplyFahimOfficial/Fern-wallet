package com.fernwallet.wallet.domain.deprecated.logic.csv

import com.fernwallet.base.model.TransactionType
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.AccountSpec
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.CsvDraft
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.CsvSlot
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.JoinResult
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDateTime

/**
 * Financisto's two-row transfers (PR-13 review). The join sees every row in the file's order, rejected ones included.
 * The row after a transfer is its other half only when the file says so (opposite signs, two accounts, one moment);
 * a transfer whose counterpart is missing from the file is refused alone and never consumes an unrelated row.
 */
class JoinTransferLegsTest {
    private val noon = LocalDateTime.of(2026, 1, 5, 12, 0)
    private val later = LocalDateTime.of(2026, 1, 6, 9, 30)

    private fun spec(name: String) = AccountSpec(name, currency = null, color = null, icon = null, orderNum = null)

    private fun draft(row: Int, type: TransactionType, account: String, signed: Double, at: LocalDateTime) = CsvDraft(
        rows = listOf(row),
        cells = listOf("row $row"),
        type = type,
        csvAmount = signed,
        amount = kotlin.math.abs(signed),
        toAmount = null,
        dateTime = at,
        dueDate = null,
        account = spec(account),
        toAccount = null,
    )

    /** The first row of a transfer: says "transfer", money leaves (negative). */
    private fun transfer(row: Int, account: String, signed: Double = -100.0, at: LocalDateTime = noon) =
        CsvSlot(row, draft(row, TransactionType.TRANSFER, account, signed, at), true, signed, account)

    /** Any other row: an expense (negative) or income (positive). */
    private fun normal(row: Int, account: String, signed: Double, at: LocalDateTime = noon) =
        CsvSlot(row, draft(row, TransactionType.EXPENSE, account, signed, at), false, signed, account)

    /** A rejected row, with what could still be read of it. */
    private fun rejected(
        row: Int,
        isTransfer: Boolean = false,
        signed: Double? = null,
        account: String? = null,
    ) = CsvSlot(row, null, isTransfer, signed, account)

    private fun JoinResult.rows() = drafts.map { it.rows }

    private fun join(vararg slots: CsvSlot) = joinTransferLegs(slots.toList())

    // ---- a real pair ----

    @Test
    fun `a pair becomes one transfer from the negative row to the positive one, keeping the amounts`() {
        val result = join(transfer(0, "Cash", -100.0), normal(1, "Savings", 90.0), normal(2, "Card", -10.0))

        result.mergedCount shouldBe 1
        result.rejected shouldBe emptyList()
        result.rows() shouldBe listOf(listOf(0, 1), listOf(2))
        result.drafts[0].let {
            it.type shouldBe TransactionType.TRANSFER
            it.account.name shouldBe "Cash"
            it.amount shouldBe 100.0
            it.toAccount?.name shouldBe "Savings"
            it.toAmount shouldBe 90.0
        }
    }

    @Test
    fun `the direction follows the sign, also when the positive row comes first`() {
        val result = join(transfer(0, "Savings", 90.0), normal(1, "Cash", -100.0))

        result.mergedCount shouldBe 1
        result.drafts.single().let {
            it.account.name to it.amount shouldBe ("Cash" to 100.0)
            it.toAccount?.name to it.toAmount shouldBe ("Savings" to 90.0)
        }
    }

    @Test
    fun `two pairs in a row are two transfers`() {
        val result = join(transfer(0, "A"), normal(1, "B", 100.0), transfer(2, "C"), normal(3, "D", 100.0))

        result.mergedCount shouldBe 2
        result.drafts.map { it.account.name to it.toAccount?.name } shouldBe listOf("A" to "B", "C" to "D")
    }

    // ---- the counterpart is missing from the file ----

    @Test
    fun `a transfer followed by an unrelated expense is refused alone and the expense stays an expense`() {
        val result = join(transfer(0, "Cash", -100.0), normal(1, "Card", -15.0), normal(2, "Card", -3.0))

        result.rejected shouldBe listOf(0)
        result.rows() shouldBe listOf(listOf(1), listOf(2))
        result.drafts.map { it.type } shouldBe listOf(TransactionType.EXPENSE, TransactionType.EXPENSE)
        result.mergedCount shouldBe 0
    }

    @Test
    fun `a transfer followed by an income at another moment is refused alone`() {
        // Opposite signs and two accounts, but a day later: not the other half.
        val result = join(transfer(0, "Cash", -100.0, noon), normal(1, "Card", 15.0, later))

        result.rejected shouldBe listOf(0)
        result.rows() shouldBe listOf(listOf(1))
        result.drafts.single().type shouldBe TransactionType.EXPENSE
    }

    @Test
    fun `a transfer without its counterpart does not hide the pair that follows it`() {
        val result = join(
            transfer(0, "Cash", -100.0),
            transfer(1, "Bank", -50.0),
            normal(2, "Savings", 50.0),
            normal(3, "Card", -5.0),
        )

        result.rejected shouldBe listOf(0)
        result.mergedCount shouldBe 1
        result.drafts.map { it.rows } shouldBe listOf(listOf(1, 2), listOf(3))
        result.drafts[0].let { it.account.name to it.toAccount?.name shouldBe ("Bank" to "Savings") }
    }

    @Test
    fun `a transfer in the last row has no counterpart and is refused`() {
        val result = join(normal(0, "Card", -15.0), transfer(1, "Cash"))

        result.rows() shouldBe listOf(listOf(0))
        result.rejected shouldBe listOf(1)
    }

    // ---- a counterpart that is there but broken ----

    @Test
    fun `a rejected second row with readable evidence refuses the first and leaves the next row alone`() {
        // The second row's date was bad, but its amount and account are those of a counterpart.
        val result = join(
            transfer(0, "Cash"),
            rejected(1, signed = 100.0, account = "Savings"),
            normal(2, "Card", -15.0),
        )

        result.rows() shouldBe listOf(listOf(2))
        result.rejected shouldBe listOf(0)
        result.drafts.single().type shouldBe TransactionType.EXPENSE
    }

    @Test
    fun `a rejected first row with readable evidence refuses the second and leaves the next row alone`() {
        val result = join(
            rejected(0, isTransfer = true, signed = -100.0, account = "Cash"),
            normal(1, "Savings", 100.0),
            normal(2, "Card", -15.0),
        )

        result.rows() shouldBe listOf(listOf(2))
        result.rejected shouldBe listOf(1)
    }

    @Test
    fun `a second row whose amount cannot be read refuses both rows`() {
        val result = join(
            transfer(0, "Cash"),
            rejected(1, signed = null, account = "Savings"),
            normal(2, "Card", -15.0),
        )

        result.rows() shouldBe listOf(listOf(2))
        result.rejected shouldBe listOf(0)
    }

    @Test
    fun `both rows naming one account, in any case or with spaces around it, refuse both`() {
        val result = join(transfer(0, "Cash"), normal(1, "  CASH ", 100.0), normal(2, "Card", -15.0))

        result.rows() shouldBe listOf(listOf(2))
        result.rejected shouldBe listOf(0, 1)
    }

    // ---- a malformed transfer must not take the first row of a valid pair that follows it ----

    /** A cross-currency pair, as the files have it: 100 leaves, 90 arrives. */
    private fun validPair(row: Int, from: String = "Cash2", to: String = "Savings") =
        arrayOf(transfer(row, from, -100.0), normal(row + 1, to, 90.0))

    @Test
    fun `an orphan transfer whose amount cannot be read does not take the first row of the pair after it`() {
        val result = join(
            rejected(0, isTransfer = true, signed = null, account = "Cash"),
            *validPair(1),
            normal(3, "Card", -15.0),
        )

        // The pair is intact and booked once; the coffee is an expense; nothing became income.
        result.rows() shouldBe listOf(listOf(1, 2), listOf(3))
        result.mergedCount shouldBe 1
        result.drafts[0].let {
            it.account.name to it.amount shouldBe ("Cash2" to 100.0)
            it.toAccount?.name to it.toAmount shouldBe ("Savings" to 90.0)
        }
        result.drafts.map { it.type } shouldBe listOf(TransactionType.TRANSFER, TransactionType.EXPENSE)
        result.rejected shouldBe emptyList() // the orphan has no draft: the importer counts it as failed
    }

    @Test
    fun `an orphan transfer whose account cannot be read does not take the pair after it either`() {
        val result = join(
            rejected(0, isTransfer = true, signed = -100.0, account = null),
            *validPair(1),
        )

        result.rows() shouldBe listOf(listOf(1, 2))
        result.drafts.single().type shouldBe TransactionType.TRANSFER
    }

    @Test
    fun `a malformed pair on one account does not take the transfer pair that follows it`() {
        // Cash and cash: a malformed pair. The row that follows them starts a real pair.
        val result = join(transfer(0, "Cash", -100.0), transfer(1, "cash", 100.0), normal(2, "Bank", -100.0))

        // Row 1 (typed transfer, positive) and row 2 form a pair of their own; row 0 has no counterpart.
        result.rejected shouldBe listOf(0)
        result.rows() shouldBe listOf(listOf(1, 2))
        result.drafts.single().let { it.account.name to it.toAccount?.name shouldBe ("Bank" to "cash") }
    }

    @Test
    fun `a rejected first row does not take a positive-first pair after it, and its direction is kept`() {
        // Row 0's date was bad, its amount and account are readable and fit the next row on their own.
        val result = join(
            rejected(0, isTransfer = true, signed = -100.0, account = "Cash"),
            transfer(1, "Savings", 90.0),
            normal(2, "Cash2", -100.0),
            normal(3, "Card", -15.0),
        )

        result.rows() shouldBe listOf(listOf(1, 2), listOf(3))
        result.drafts[0].let {
            it.account.name to it.amount shouldBe ("Cash2" to 100.0) // money leaves where the amount is negative
            it.toAccount?.name to it.toAmount shouldBe ("Savings" to 90.0)
        }
        result.drafts.map { it.type } shouldBe listOf(TransactionType.TRANSFER, TransactionType.EXPENSE)
    }

    @Test
    fun `a pair whose second row is typed as a transfer too is also kept after an orphan`() {
        val result = join(
            rejected(0, isTransfer = true, signed = null, account = null),
            transfer(1, "Cash2", -100.0),
            transfer(2, "Savings", 90.0),
        )

        result.rows() shouldBe listOf(listOf(1, 2))
        result.mergedCount shouldBe 1
    }

    @Test
    fun `an orphan followed by an ordinary row is ambiguous, so both are refused and nothing is booked alone`() {
        // The ordinary row may be the orphan's other half (a false income if kept) or unrelated; the file cannot say.
        val result = join(
            rejected(0, isTransfer = true, signed = null, account = "Cash"),
            normal(1, "Card", 15.0),
            *validPair(2),
        )

        result.rejected shouldBe listOf(1)
        result.rows() shouldBe listOf(listOf(2, 3))
    }

    @Test
    fun `two orphans in a row refuse each other and leave the pair after them`() {
        val result = join(
            rejected(0, isTransfer = true, signed = null, account = "A"),
            rejected(1, isTransfer = true, signed = null, account = "B"),
            *validPair(2),
        )

        result.rows() shouldBe listOf(listOf(2, 3))
        result.mergedCount shouldBe 1
    }

    @Test
    fun `an orphan at the end of the file and a pair before it are both as they should be`() {
        val result = join(*validPair(0), rejected(2, isTransfer = true, signed = null, account = "Cash"))

        result.rows() shouldBe listOf(listOf(0, 1))
        result.rejected shouldBe emptyList()
    }

    // ---- the exception must not weaken what was refused before ----

    @Test
    fun `a real pair with a rejected first row still loses both rows when no pair starts at the next row`() {
        // Row 0 is the transfer whose date was bad; row 1 is its other half, row 2 is unrelated. Booking row 1 alone
        // would be a false income of 90, so both stay refused.
        val result = join(
            rejected(0, isTransfer = true, signed = -100.0, account = "Cash"),
            normal(1, "Savings", 90.0),
            normal(2, "Card", -15.0),
        )

        result.rows() shouldBe listOf(listOf(2))
        result.rejected shouldBe listOf(1)
        result.drafts.single().type shouldBe TransactionType.EXPENSE
    }

    @Test
    fun `an ordinary row after an orphan is not a pair start even if a transfer follows it`() {
        // Row 1 is not typed as a transfer, so it cannot be the start of a pair: it stays with the orphan.
        val result = join(
            rejected(0, isTransfer = true, signed = null, account = "Cash"),
            normal(1, "Savings", 90.0),
            transfer(2, "Cash2", -100.0),
            normal(3, "Savings2", 90.0),
        )

        result.rejected shouldBe listOf(1)
        result.rows() shouldBe listOf(listOf(2, 3))
    }

    @Test
    fun `a pair start at another moment than the row after it is not a clean pair and stays with the orphan`() {
        // Row 1 is a transfer but row 2 is not its counterpart (another moment): row 1 is the orphan's other half.
        val result = join(
            rejected(0, isTransfer = true, signed = null, account = "Cash"),
            transfer(1, "Cash2", -100.0),
            normal(2, "Savings", 90.0, later),
        )

        // Row 1 went with the orphan; row 2 is not consumed and stays a plain row (the importer decides its type).
        result.rejected shouldBe listOf(1)
        result.rows() shouldBe listOf(listOf(2))
        result.mergedCount shouldBe 0
    }

    @Test
    fun `a valid transfer whose second row was rejected does not take the pair after it`() {
        // Row 0 is fine, its other half (row 1) was rejected, and rows 2 and 3 are a pair of their own.
        val result = join(
            transfer(0, "Cash", -100.0),
            rejected(1, signed = 90.0, account = "Savings"),
            *validPair(2),
        )

        result.rejected shouldBe listOf(0)
        result.rows() shouldBe listOf(listOf(2, 3))
        result.mergedCount shouldBe 1
    }

    // ---- everything else ----

    @Test
    fun `rows that are not transfers pass through in order, rejected ones stay out`() {
        val result = join(normal(0, "A", -1.0), rejected(1), normal(2, "B", -1.0))

        result.rows() shouldBe listOf(listOf(0), listOf(2))
        result.rejected shouldBe emptyList()
        result.mergedCount shouldBe 0
    }
}
