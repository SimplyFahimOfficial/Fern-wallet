package com.fernwallet.domain.bulk

import com.fernwallet.base.model.TransactionType
import com.fernwallet.domain.insights.RateTable
import java.math.BigDecimal

/** One selected transaction as the total sees it: its amount in its account's [currency]. */
data class SelectedAmount(val type: TransactionType, val amount: BigDecimal, val currency: String)

/**
 * The selection bar's total. [net] is income minus expenses; a transfer moves money between the user's own
 * accounts, so it is counted in [transfers] and in no amount. When every counted transaction is in one currency
 * the total is in that currency, exact; otherwise it is in the base currency, converted at today's rates, and a
 * currency with no usable rate is left out and named in [leftOut] (never counted as zero or one to one).
 */
data class SelectionTotal(
    val count: Int,
    val net: BigDecimal,
    val currency: String,
    val transfers: Int,
    val leftOut: List<String>,
)

object SelectionTotals {
    fun compute(items: List<SelectedAmount>, rates: RateTable): SelectionTotal {
        val money = items.filter { it.type != TransactionType.TRANSFER }
        val currencies = money.map { it.currency.trim().uppercase() }.toSet()
        val single = currencies.singleOrNull()
        val leftOut = sortedSetOf<String>()
        val net = money.fold(BigDecimal.ZERO) { sum, item ->
            val signed = if (item.type == TransactionType.EXPENSE) item.amount.negate() else item.amount
            when {
                single != null -> sum + signed
                else -> rates.toBase(signed, item.currency)?.let {
                    sum + it
                } ?: sum.also { leftOut += item.currency.trim().uppercase() }
            }
        }
        return SelectionTotal(
            count = items.size,
            net = net,
            currency = single ?: rates.baseCurrency,
            transfers = items.size - money.size,
            leftOut = leftOut.toList(),
        )
    }
}
