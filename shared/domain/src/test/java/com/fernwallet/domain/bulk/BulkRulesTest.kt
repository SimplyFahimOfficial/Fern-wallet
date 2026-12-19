@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.domain.bulk

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.domain.insights.RateTable
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class BulkRulesTest {
    private val cash = BulkAccount(UUID.randomUUID(), "USD", false)
    private val bank = BulkAccount(UUID.randomUUID(), "usd ", false)
    private val bare = BulkAccount(UUID.randomUUID(), null, false)
    private val bare2 = BulkAccount(UUID.randomUUID(), "", false)
    private val euro = BulkAccount(UUID.randomUUID(), "EUR", false)
    private val card = BulkAccount(UUID.randomUUID(), "USD", true)
    private val accounts = listOf(cash, bank, bare, bare2, euro, card).associateBy { it.id }

    private fun row(on: BulkAccount = cash, type: TransactionType = TransactionType.EXPENSE, settled: Boolean = true) =
        TransactionEntity(on.id, type, 1.0, dateTime = Instant.EPOCH.takeIf {
            settled
        }, dueDate = Instant.EPOCH.takeIf { !settled })

    private fun move(row: TransactionEntity, to: BulkAccount) =
        BulkRules.skipReason(row, BulkChange.MoveToAccount(to.id), accounts)

    @Test
    fun `an unpaid transaction is never changed in bulk`() {
        listOf(
            BulkChange.SetCategory(null),
            BulkChange.Delete,
            BulkChange.MoveToAccount(bank.id),
            BulkChange.ChangeTags(emptySet(), emptySet())
        )
            .forEach { BulkRules.skipReason(row(settled = false), it, accounts) shouldBe BulkSkip.Planned }
    }

    @Test
    fun `currency matches ignore case and spaces, and accounts without one are in the base currency together`() {
        move(row(cash), bank) shouldBe null
        move(row(bare), bare2) shouldBe null
        move(row(cash), euro) shouldBe BulkSkip.OtherCurrency
        move(row(cash), card) shouldBe BulkSkip.CreditCard
        move(row(card), cash) shouldBe BulkSkip.CreditCard
        move(row(cash), BulkAccount(UUID.randomUUID(), "USD", false)) shouldBe BulkSkip.Missing
    }

    @Test
    fun `a transfer has no category or single account to change, but it can be tagged or deleted`() {
        val transfer = row(type = TransactionType.TRANSFER)
        BulkRules.skipReason(transfer, BulkChange.SetCategory(null), accounts) shouldBe BulkSkip.Transfer
        move(transfer, bank) shouldBe BulkSkip.Transfer
        BulkRules.skipReason(transfer, BulkChange.Delete, accounts) shouldBe null
        BulkRules.skipReason(transfer, BulkChange.ChangeTags(setOf(UUID.randomUUID()), emptySet()), accounts) shouldBe null
    }

    @Test
    fun `a loan's transactions can be recategorised and tagged, not moved or deleted`() {
        val loan = row().copy(loanId = UUID.randomUUID())
        val record = row().copy(loanRecordId = UUID.randomUUID())
        listOf(loan, record).forEach {
            BulkRules.skipReason(it, BulkChange.SetCategory(null), accounts) shouldBe null
            move(it, bank) shouldBe BulkSkip.LoanLinked
            BulkRules.skipReason(it, BulkChange.Delete, accounts) shouldBe BulkSkip.LoanLinked
        }
    }

    @Test
    fun `tags already as wanted are not a change`() {
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        BulkRules.alreadyDone(row(), BulkChange.ChangeTags(setOf(a), setOf(b)), setOf(a)) shouldBe true
        BulkRules.alreadyDone(row(), BulkChange.ChangeTags(setOf(a), setOf(b)), setOf(a, b)) shouldBe false
        BulkRules.alreadyDone(row(), BulkChange.ChangeTags(emptySet(), emptySet()), setOf(a)) shouldBe true
    }

    @Test
    fun `the total is exact in one currency, converted in several, and transfers are no amount`() {
        val rates = RateTable("USD", mapOf("EUR" to 0.5, "JPY" to 0.0))
        fun item(
            type: TransactionType,
            amount: String,
            currency: String
        ) = SelectedAmount(type, BigDecimal(amount), currency)

        val one = SelectionTotals.compute(
            listOf(
                item(TransactionType.INCOME, "100.10", "EUR"),
                item(TransactionType.EXPENSE, "40.05", "eur"),
                item(TransactionType.TRANSFER, "5", "EUR")
            ),
            rates,
        )
        one.currency shouldBe "EUR"
        one.net.compareTo(BigDecimal("60.05")) shouldBe 0 // not converted: no rounding at all
        (one.count to one.transfers) shouldBe (3 to 1)

        val many = SelectionTotals.compute(
            listOf(
                item(TransactionType.INCOME, "10", "USD"),
                item(TransactionType.EXPENSE, "5", "EUR"),
                item(TransactionType.EXPENSE, "900", "JPY")
            ),
            rates,
        )
        many.currency shouldBe "USD"
        many.net.compareTo(BigDecimal(0)) shouldBe 0 // 10 - 5/0.5
        many.leftOut shouldBe listOf("JPY")
        SelectionTotals.compute(emptyList(), rates).net.signum() shouldBe 0
    }
}
