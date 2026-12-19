package com.fernwallet.legacy.domain.pure.transaction

import arrow.core.nonEmptyListOf
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.PositiveValue
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.TransactionMetadata
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.PositiveDouble
import com.fernwallet.data.temp.migration.getValue
import com.fernwallet.wallet.domain.pure.transaction.foldTransactions
import com.fernwallet.wallet.domain.pure.transaction.foldTransactionsSuspend
import com.fernwallet.wallet.domain.pure.transaction.sumTrns
import io.kotest.matchers.comparables.shouldBeEqualComparingTo
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** PERF-03 step 1: the folds are one loop now (they copied the list on every step) with the same sums. */
class FoldTransactionsTest {
    private val account = AccountId(UUID(1, 1))

    @Test
    fun `each value function gets its own running sum, in order`() = runTest {
        checkAll(300, Arb.list(Arb.int(1..1_000_000), 0..100)) { cents ->
            val trns = cents.mapIndexed(::income)
            val exact = cents.fold(BigDecimal.ZERO) { sum, c -> sum + BigDecimal(c).movePointLeft(2) }
            val sums = foldTransactions(
                trns,
                nonEmptyListOf({ t: Transaction, _: Unit -> t.getValue() }, { _, _ -> BigDecimal.ONE }),
                Unit,
            )
            sums[0] shouldBeEqualComparingTo exact
            sums[1] shouldBeEqualComparingTo BigDecimal(cents.size)
            foldTransactionsSuspend(trns, nonEmptyListOf({ t, _: Unit -> t.getValue() }), Unit).head shouldBe sums[0]
            sumTrns(trns, { t, _: Unit -> t.getValue() }, Unit) shouldBe sums[0]
        }
    }

    @Test
    fun `a whole wallet's history is folded in one pass`() {
        // 200,000 items: about 2e10 element copies with the old drop(1) recursion; one pass now.
        val trns = List(200_000) { income(it, 1) }
        foldTransactions(trns, nonEmptyListOf({ t, _: Unit -> t.getValue() }), Unit).head shouldBeEqualComparingTo
            BigDecimal("2000")
    }

    @Test
    fun `the suspend fold stops at the next item once cancelled`() = runTest {
        var calls = 0
        val fold = launch {
            foldTransactionsSuspend(
                transactions = List(10) { income(it, 1) },
                valueFunctions = nonEmptyListOf({ t, _: Unit ->
                    if (++calls == 3) currentCoroutineContext().cancel()
                    t.getValue()
                }),
                arg = Unit,
            )
        }
        fold.join()
        fold.isCancelled shouldBe true
        calls shouldBe 3
    }

    private fun income(i: Int, cents: Int) = Income(
        id = TransactionId(UUID(2, i.toLong())), title = null, description = null, category = null,
        time = Instant.EPOCH, settled = true,
        metadata = TransactionMetadata(recurringRuleId = null, paidForDateTime = null, loanRecordId = null),
        tags = emptyList(), value = PositiveValue(PositiveDouble.unsafe(cents / 100.0), AssetCode.unsafe("USD")),
        account = account,
    )
}
