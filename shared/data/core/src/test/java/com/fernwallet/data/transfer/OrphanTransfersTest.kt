package com.fernwallet.data.transfer

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.AccountId
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.orNull
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class OrphanTransfersTest {
    private data class Row(
        val from: AccountEntity,
        val type: TransactionType,
        val to: AccountEntity?,
        val amount: Double,
        val settled: Boolean,
    )

    private val bank = AccountEntity(name = "Bank", currency = "USD", color = 0, id = UUID(1, 1))
    private val cash = AccountEntity(name = "Cash", currency = "EUR", color = 0, id = UUID(1, 2))
    private val gone = AccountEntity(name = "Old", currency = "INR", color = 0, id = UUID(1, 3))
    private val accounts = listOf(bank, cash, gone)
    private val day = Instant.parse("2026-03-01T10:00:00Z")

    private fun trn(
        n: Long,
        from: AccountEntity,
        type: TransactionType,
        amount: Double,
        to: AccountEntity? = null,
        toAmount: Double? = null,
        settled: Boolean = true,
    ) = TransactionEntity(
        id = UUID(2, n),
        accountId = from.id,
        type = type,
        amount = amount,
        toAccountId = to?.id,
        toAmount = toAmount,
        title = null,
        categoryId = UUID(3, 1),
        dateTime = day.takeIf { settled },
        dueDate = day.takeUnless { settled },
    )

    /** income - expense + transfers in - transfers out, the rule every balance screen uses. */
    private fun balance(rows: List<TransactionEntity>, account: UUID): BigDecimal = rows
        .filter { it.dateTime != null }
        .sumOf {
            when {
                it.type == TransactionType.TRANSFER && it.accountId == account && it.toAccountId == account ->
                    BigDecimal.ZERO
                it.accountId == account && it.type == TransactionType.INCOME -> it.amount.toBigDecimal()
                it.accountId == account -> it.amount.toBigDecimal().negate()
                it.toAccountId == account && it.type == TransactionType.TRANSFER ->
                    (it.toAmount ?: it.amount).toBigDecimal()
                else -> BigDecimal.ZERO
            }
        }

    private fun deleteGone(rows: List<TransactionEntity>, choice: OrphanTransferChoice): List<TransactionEntity> {
        val orphans = OrphanTransfers.find(rows, setOf(gone.id), listOf(bank, cash), "USD")
        val resolution = orphans.resolve(choice, fallbackTitle = "Transfer with Old")
        val saved = resolution.save.associateBy { it.id }
        return rows.filter { it.id !in resolution.delete }
            .map { saved[it.id] ?: it }
            .filter { it.accountId != gone.id } // what deleting the account itself removes
    }

    @Test
    fun `finds transfers in both directions, cross-currency, and leaves the account's own rows alone`() {
        val incoming = trn(1, bank, TransactionType.TRANSFER, 100.0, to = gone, toAmount = 8_300.0)
        val outgoing = trn(2, gone, TransactionType.TRANSFER, 4_150.0, to = cash, toAmount = 45.5)
        val planned = trn(3, bank, TransactionType.TRANSFER, 10.0, to = gone, settled = false)
        val self = trn(4, gone, TransactionType.TRANSFER, 5.0, to = gone)
        val own = trn(5, gone, TransactionType.EXPENSE, 7.0)
        val unrelated = trn(6, bank, TransactionType.TRANSFER, 1.0, to = cash)

        val orphans = OrphanTransfers.find(
            listOf(incoming, outgoing, planned, self, own, unrelated),
            setOf(gone.id),
            accounts,
            "USD",
        )

        orphans.transfers shouldContainExactlyInAnyOrder listOf(incoming, outgoing, planned)
        orphans.settled shouldBe 2
        orphans.planned shouldBe 1
        // Deleting adds back what left Bank and takes away what reached Cash, each in its own currency.
        orphans.balanceChangesIfDeleted shouldBe listOf(
            BalanceChange(AccountId(bank.id), "Bank", "USD", BigDecimal("100.0")),
            BalanceChange(AccountId(cash.id), "Cash", "EUR", BigDecimal("-45.5")),
        )
    }

    @Test
    fun `keep turns each side into the remaining account's expense or income and removes planned ones`() {
        val incoming = trn(1, bank, TransactionType.TRANSFER, 100.0, to = gone, toAmount = 8_300.0)
        val outgoing = trn(2, gone, TransactionType.TRANSFER, 4_150.0, to = cash, toAmount = 45.5)
        val planned = trn(3, bank, TransactionType.TRANSFER, 10.0, to = gone, settled = false)
        val orphans = OrphanTransfers.find(listOf(incoming, outgoing, planned), setOf(gone.id), accounts, "USD")

        val resolution = orphans.resolve(OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, "Transfer with Old")

        resolution.delete shouldBe listOf(planned.id)
        resolution.save shouldContainExactlyInAnyOrder listOf(
            incoming.copy(
                type = TransactionType.EXPENSE,
                toAccountId = null,
                toAmount = null,
                title = "Transfer with Old",
            ),
            outgoing.copy(
                accountId = cash.id,
                type = TransactionType.INCOME,
                amount = 45.5,
                toAccountId = null,
                toAmount = null,
                title = "Transfer with Old",
            ),
        )
    }

    @Test
    fun `a null destination counts as gone, and transfers with no account left are stranded`() {
        val noDestination = trn(1, bank, TransactionType.TRANSFER, 3.0)
        val noAccountAtAll = trn(2, gone, TransactionType.TRANSFER, 3.0)
        val unknownSource = AccountEntity(name = "Never existed", currency = "USD", color = 0, id = UUID(1, 9))
        val bothMissing = trn(3, unknownSource, TransactionType.TRANSFER, 3.0, to = gone)
        val fromUnknown = trn(4, unknownSource, TransactionType.TRANSFER, 3.0, to = cash)

        val orphans = OrphanTransfers.find(
            listOf(noDestination, noAccountAtAll, bothMissing, fromUnknown),
            setOf(gone.id),
            accounts,
            "USD",
        )

        orphans.transfers shouldBe listOf(noDestination, fromUnknown)
        orphans.stranded shouldBe listOf(noAccountAtAll, bothMissing)
        val resolution = orphans.resolve(OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS, null)
        resolution.delete shouldBe listOf(noAccountAtAll.id, bothMissing.id)
        resolution.save.map { it.accountId to it.type } shouldBe listOf(
            bank.id to TransactionType.EXPENSE,
            cash.id to TransactionType.INCOME,
        )
    }

    @Test
    fun `deleted rows and non-transfers are never orphans`() {
        val softDeleted = trn(1, bank, TransactionType.TRANSFER, 3.0, to = gone).copy(isDeleted = true)
        val expense = trn(2, bank, TransactionType.EXPENSE, 3.0)

        OrphanTransfers.find(listOf(softDeleted, expense), setOf(gone.id), accounts, "USD").isEmpty shouldBe true
    }

    @Test
    fun `property - keep never changes a remaining balance, delete changes it by exactly the preview`() = runTest {
        val arbRow = arbitrary {
            val type = Arb.element(TransactionType.entries).bind()
            Row(
                from = Arb.element(accounts).bind(),
                type = type,
                to = if (type == TransactionType.TRANSFER) Arb.element(accounts).orNull(0.1).bind() else null,
                amount = Arb.int(1..1_000_000).bind() / 100.0,
                settled = Arb.boolean().bind(),
            )
        }
        checkAll(300, Arb.list(arbRow, 0..30)) { specs ->
            val rows = specs.mapIndexed { i, r ->
                val toAmount = r.to?.let { r.amount * 3 } // cross-currency: the receiver gets another amount
                trn(i.toLong(), r.from, r.type, r.amount, to = r.to, toAmount = toAmount, settled = r.settled)
            }
            val orphans = OrphanTransfers.find(rows, setOf(gone.id), listOf(bank, cash), "USD")
            val before = listOf(bank, cash).associate { it.id to balance(rows, it.id) }

            val kept = deleteGone(rows, OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS)
            val deleted = deleteGone(rows, OrphanTransferChoice.DELETE)

            listOf(bank, cash).forEach { account ->
                balance(kept, account.id) shouldBeEqualComparingTo before.getValue(account.id)
                val change = orphans.balanceChangesIfDeleted.find { it.account.value == account.id }?.amount
                    ?: BigDecimal.ZERO
                balance(deleted, account.id) shouldBeEqualComparingTo before.getValue(account.id) + change
            }
            // Under either answer nothing points at the deleted account any more.
            (kept + deleted).filter { it.accountId == gone.id || it.toAccountId == gone.id }.shouldBeEmpty()
            // Planned rows can't change a balance, and no planned orphan survives.
            kept.filter { it.dateTime == null && it.id in orphans.transfers.map(TransactionEntity::id) }
                .shouldBeEmpty()
        }
    }
}
