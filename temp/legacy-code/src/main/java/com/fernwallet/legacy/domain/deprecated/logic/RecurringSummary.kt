@file:Suppress("InvalidPackageDeclaration") // matches PlannedPaymentsLogic

package com.fernwallet.wallet.domain.deprecated.logic

import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * What recurring planned expenses commit the user to (NEW-05), in the base currency. Estimates: a
 * month counts 30.436875 days, and a year is twelve of them.
 */
data class RecurringSummary(
    val monthly: BigDecimal,
    val yearly: BigDecimal,
    /** Largest first. */
    val categories: List<CategoryShare>,
    /** Soonest first. */
    val next: List<NextPayment>,
    /** Rules left out of the totals because their account's currency has no exchange rate. */
    val leftOut: Int,
) {
    @Suppress("DataClassTypedIDs") // a rule's category id as stored on the rule
    data class CategoryShare(val categoryId: UUID?, val monthly: BigDecimal)
    data class NextPayment(val title: String?, val dueDate: Instant)

    companion object {
        const val MAX_NEXT = 3

        /** [monthly] pairs each rule with its monthly amount, or null when it can't be converted. */
        fun of(monthly: List<Pair<PlannedPaymentRule, BigDecimal?>>, nextDue: Map<UUID, Instant>): RecurringSummary {
            val counted = monthly.mapNotNull { (rule, amount) -> amount?.let { rule to it } }
            val total = counted.fold(BigDecimal.ZERO) { sum, (_, amount) -> sum + amount }
            return RecurringSummary(
                monthly = total,
                yearly = total.multiply(BigDecimal(MONTHS_PER_YEAR)),
                categories = counted.groupBy({ it.first.categoryId }, { it.second })
                    .map { (id, amounts) -> CategoryShare(id, amounts.fold(BigDecimal.ZERO, BigDecimal::add)) }
                    .sortedByDescending { it.monthly },
                next = counted.mapNotNull { (rule, _) -> nextDue[rule.id]?.let { NextPayment(rule.title, it) } }
                    .sortedBy { it.dueDate }
                    .take(MAX_NEXT),
                leftOut = monthly.size - counted.size,
            )
        }

        private const val MONTHS_PER_YEAR = 12
    }
}
