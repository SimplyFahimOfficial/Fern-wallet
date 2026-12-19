package com.fernwallet.wallet

import android.os.Bundle
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.model.TransactionType
import com.fernwallet.creditcards.edit.CardForm
import com.fernwallet.creditcards.edit.DueRuleKind
import com.fernwallet.creditcards.edit.cardFormFromBundle
import com.fernwallet.creditcards.edit.toBundle
import com.fernwallet.data.model.IntervalType
import com.fernwallet.data.model.creditcard.CardAppearance
import com.fernwallet.data.model.creditcard.CardNetwork
import com.fernwallet.planned.edit.EditPlannedDraft
import com.fernwallet.planned.edit.amountOrNull
import com.fernwallet.planned.edit.toBundle
import com.fernwallet.transaction.EditTransactionDraft
import com.fernwallet.transaction.amountOrNull
import com.fernwallet.transaction.toBundle
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** ARCH-03: the editors' drafts go through a Bundle and the system's Parcel without losing or inventing anything. */
@RunWith(AndroidJUnit4::class)
class DraftRoundTripTest {
    // More digits than a Double holds: a draft must keep the text, not a float.
    private val amount = "12345678901234567890.123456789"

    private fun Bundle.throughTheSystem(): Bundle {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(this)
            parcel.setDataPosition(0)
            return parcel.readBundle(javaClass.classLoader)!!
        } finally {
            parcel.recycle()
        }
    }

    private val transaction = EditTransactionDraft(
        transactionId = UUID(7, 7),
        type = TransactionType.TRANSFER,
        amount = amount,
        title = "Rent",
        description = null,
        accountId = UUID(1, 1),
        toAccountId = UUID(2, 2),
        categoryId = UUID(3, 3),
        dateTime = Instant.parse("2026-12-12T10:15:30.123456789Z"),
        dueDate = null,
        exchangeRate = "0.0000123456789",
    )

    @Test
    fun `a transaction draft keeps every part exactly`() {
        val back = EditTransactionDraft.fromBundle(transaction.toBundle().throughTheSystem())

        back shouldBe transaction
        back!!.amountOrNull() shouldBe BigDecimal(amount)
    }

    @Test
    fun `a transaction draft with unusable parts drops them instead of guessing`() {
        val bundle = transaction.toBundle().apply {
            putString("account", "not-a-uuid")
            putString("date_time", "yesterday")
            putString("exchange_rate", "abc")
            putString("amount", "-5")
        }

        val back = EditTransactionDraft.fromBundle(bundle)!!

        back.accountId shouldBe null
        back.transactionId shouldBe UUID(7, 7)
        back.dateTime shouldBe null
        back.exchangeRate shouldBe null
        back.amountOrNull() shouldBe null // a negative amount is not applied
        EditTransactionDraft.fromBundle(Bundle()) shouldBe null
        EditTransactionDraft.fromBundle(Bundle().apply { putString("type", "NOT_A_TYPE") }) shouldBe null
    }

    @Test
    fun `typed amounts reach the draft as the text the user typed, not as a binary expansion`() {
        // Kotlin's Double.toBigDecimal() goes through the shortest decimal text.
        0.1.toBigDecimal().toPlainString() shouldBe "0.1"
        12.30.toBigDecimal().toPlainString() shouldBe "12.3"
        1.0E7.toBigDecimal().toPlainString() shouldBe "10000000"
        123456789.123.toBigDecimal().toPlainString() shouldBe "123456789.123"
    }

    @Test
    fun `a planned payment draft keeps the schedule and the exact amount`() {
        val draft = EditPlannedDraft(
            ruleId = UUID(8, 8),
            type = TransactionType.EXPENSE,
            amount = amount,
            title = "Gym",
            description = "monthly",
            accountId = UUID(4, 4),
            categoryId = null,
            startDate = LocalDateTime.parse("2027-01-31T08:00:00.000000001"),
            intervalN = 1,
            intervalType = IntervalType.MONTH,
            oneTime = false,
        )

        val back = EditPlannedDraft.fromBundle(draft.toBundle().throughTheSystem())

        back shouldBe draft
        back!!.amountOrNull() shouldBe BigDecimal(amount)
        EditPlannedDraft.fromBundle(draft.copy(intervalN = null, intervalType = null).toBundle()) shouldBe
            draft.copy(intervalN = null, intervalType = null)
    }

    @Test
    fun `a card form keeps the text as typed`() {
        val form = CardForm(
            bankId = "hdfc",
            nickname = "Travel",
            currency = "EUR",
            network = CardNetwork.entries.first(),
            lastFour = "0042",
            creditLimit = "1 234,50",
            statementDay = 12,
            dueRuleKind = DueRuleKind.DAYS_AFTER_STATEMENT,
            dueRuleValue = "18",
            openingOutstanding = "0.30",
            openingIsCreditBalance = true,
            openingDate = LocalDate.of(2026, 12, 1),
            appearance = CardAppearance.entries.last(),
            includeInBalance = false,
            remindersEnabled = false,
            reminderDaysBefore = 7,
        )

        cardFormFromBundle(form.toBundle().throughTheSystem()) shouldBe form
        cardFormFromBundle(null) shouldBe null
    }
}
