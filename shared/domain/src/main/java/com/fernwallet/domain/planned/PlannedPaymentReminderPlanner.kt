package com.fernwallet.domain.planned

import java.time.LocalDate
import java.util.UUID

/** An unpaid planned transaction and its local due date. */
@Suppress("DataClassTypedIDs") // the row id of a transaction entity, which has no typed id
data class DuePayment(val id: UUID, val dueDate: LocalDate)

/** A reminder that applies today for one planned transaction. */
@Suppress("DataClassTypedIDs") // the row id of a transaction entity, which has no typed id
data class PaymentReminder(val id: UUID, val dueDate: LocalDate, val kind: Kind) {
    enum class Kind { BEFORE_DUE, DUE_TODAY }

    /** One reminder of each kind per planned transaction, whatever the number of runs. */
    val dedupKey: String get() = "$id:$kind"
}

/**
 * Which planned payments get a reminder today (NEW-02), like [com.fernwallet.domain.creditcard.CardReminderPlanner].
 * It's recomputed from the data on every run, so paying, skipping, editing or deleting a payment ends
 * its reminder. [daysBefore] is the setting: negative is off, 0 the due day only, N also from N days
 * before. Overdue payments get none: a reminder the user missed is not repeated.
 */
object PlannedPaymentReminderPlanner {
    fun remindersFor(due: List<DuePayment>, today: LocalDate, daysBefore: Int): List<PaymentReminder> {
        if (daysBefore < 0) return emptyList()
        val lastDay = today.plusDays(daysBefore.toLong())
        return due.mapNotNull { payment ->
            val kind = when {
                payment.dueDate == today -> PaymentReminder.Kind.DUE_TODAY
                daysBefore > 0 && payment.dueDate.isAfter(today) && !payment.dueDate.isAfter(lastDay) ->
                    PaymentReminder.Kind.BEFORE_DUE
                else -> null
            }
            kind?.let { PaymentReminder(payment.id, payment.dueDate, it) }
        }.sortedBy { it.dueDate }
    }
}
