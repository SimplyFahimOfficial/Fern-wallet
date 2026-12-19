package com.fernwallet.domain.planned

import com.fernwallet.domain.planned.PaymentReminder.Kind.BEFORE_DUE
import com.fernwallet.domain.planned.PaymentReminder.Kind.DUE_TODAY
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDate
import java.util.UUID

class PlannedPaymentReminderPlannerTest {
    private val today = LocalDate.of(2027, 3, 10)
    private fun due(day: Int, month: Int = 3) = DuePayment(UUID.randomUUID(), LocalDate.of(2027, month, day))
    private fun kinds(daysBefore: Int, vararg payments: DuePayment) =
        PlannedPaymentReminderPlanner.remindersFor(
            payments.toList(),
            today,
            daysBefore
        ).map { it.dueDate.dayOfMonth to it.kind }

    @Test
    fun `a payment due today gets one due-today reminder, with or without advance days`() {
        val payment = due(10)
        kinds(0, payment) shouldBe listOf(10 to DUE_TODAY)
        kinds(3, payment) shouldBe listOf(10 to DUE_TODAY)
    }

    @Test
    fun `advance reminders start N days before and not earlier`() {
        kinds(3, due(11), due(13), due(14)) shouldBe listOf(11 to BEFORE_DUE, 13 to BEFORE_DUE)
        kinds(0, due(11), due(13)) shouldBe emptyList()
    }

    @Test
    fun `off, overdue and far payments get nothing`() {
        kinds(-1, due(10), due(11)) shouldBe emptyList()
        kinds(7, due(9), due(1)) shouldBe emptyList() // a missed reminder isn't repeated
        kinds(7, due(20)) shouldBe emptyList()
    }

    @Test
    fun `an advance window crosses the month end`() {
        val endOfMonth = LocalDate.of(2027, 3, 30)
        val reminders = PlannedPaymentReminderPlanner.remindersFor(
            listOf(DuePayment(UUID.randomUUID(), LocalDate.of(2027, 4, 1))),
            endOfMonth,
            daysBefore = 3,
        )
        reminders.map { it.kind } shouldBe listOf(BEFORE_DUE)
    }

    @Test
    fun `each reminder has its own stable dedup key, one per kind and payment`() {
        val payment = due(10)
        val first = PlannedPaymentReminderPlanner.remindersFor(listOf(payment), today, 3).single()
        val again = PlannedPaymentReminderPlanner.remindersFor(listOf(payment), today, 3).single()
        first.dedupKey shouldBe again.dedupKey
        val earlier = PlannedPaymentReminderPlanner.remindersFor(
            listOf(due(12).copy(id = payment.id)),
            today,
            3
        ).single()
        (earlier.dedupKey == first.dedupKey) shouldBe false // BEFORE_DUE vs DUE_TODAY: both may be shown, once each
    }
}
