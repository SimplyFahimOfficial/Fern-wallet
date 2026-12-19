package com.fernwallet.wallet.domain.pure.transaction

import arrow.core.NonEmptyList
import arrow.core.nonEmptyListOf
import arrow.core.toNonEmptyListOrNull
import com.fernwallet.data.model.Transaction
import com.fernwallet.frp.Pure
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.math.BigDecimal

typealias ValueFunction<A> = (Transaction, A) -> BigDecimal
typealias SuspendValueFunction<A> = suspend (Transaction, A) -> BigDecimal

/**
 * One loop, one running sum per value function (PERF-03 step 1). The recursive version copied the
 * remaining list on every step (`drop(1)`), about n²/2 element copies. Same order of additions, so
 * the sums are identical.
 */
private inline fun <T> foldIterative(
    transactions: List<T>,
    valueFunctionCount: Int,
    beforeEach: () -> Unit = {},
    value: (index: Int, transaction: T) -> BigDecimal,
): NonEmptyList<BigDecimal> {
    val sums = Array<BigDecimal>(valueFunctionCount) { BigDecimal.ZERO }
    for (transaction in transactions) {
        beforeEach()
        for (i in sums.indices) sums[i] += value(i, transaction)
    }
    return requireNotNull(sums.asList().toNonEmptyListOrNull())
}

@Pure
fun <Arg> foldTransactions(
    transactions: List<Transaction>,
    valueFunctions: NonEmptyList<ValueFunction<Arg>>,
    arg: Arg
): NonEmptyList<BigDecimal> = foldIterative(transactions, valueFunctions.size) { i, trn ->
    valueFunctions[i](trn, arg)
}

@Pure
suspend fun <Arg> foldTransactionsSuspend(
    transactions: List<Transaction>,
    valueFunctions: NonEmptyList<SuspendValueFunction<Arg>>,
    arg: Arg
): NonEmptyList<BigDecimal> {
    val context = currentCoroutineContext()
    return foldIterative(transactions, valueFunctions.size, { context.ensureActive() }) { i, trn ->
        valueFunctions[i](trn, arg)
    }
}

suspend fun <A> sumTrns(
    transactions: List<Transaction>,
    valueFunction: SuspendValueFunction<A>,
    argument: A
): BigDecimal = foldTransactionsSuspend(transactions, nonEmptyListOf(valueFunction), argument).head

@Deprecated("Uses legacy Transaction")
object LegacyFoldTransactions {

    @Pure
    suspend fun <Arg> foldTransactionsSuspend(
        transactions: List<com.fernwallet.base.legacy.Transaction>,
        valueFunctions: NonEmptyList<suspend (com.fernwallet.base.legacy.Transaction, Arg) -> BigDecimal>,
        arg: Arg
    ): NonEmptyList<BigDecimal> {
        val context = currentCoroutineContext()
        return foldIterative(transactions, valueFunctions.size, { context.ensureActive() }) { i, trn ->
            valueFunctions[i](trn, arg)
        }
    }

    @Deprecated("Kept only to stay compatible with legacy.Transaction")
    suspend fun <A> sumTrns(
        transactions: List<com.fernwallet.base.legacy.Transaction>,
        valueFunction: suspend (com.fernwallet.base.legacy.Transaction, A) -> BigDecimal,
        argument: A
    ): BigDecimal = foldTransactionsSuspend(transactions, nonEmptyListOf(valueFunction), argument).head
}
