package com.fernwallet.transaction

import android.os.Bundle
import com.fernwallet.base.model.TransactionType
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * What the user typed into a new transaction, as text and ids only, so it fits a `SavedStateHandle`
 * (ARCH-03). Amounts are exact decimal text, never a float that could drift on the way back; ids
 * are checked against the data when the draft is applied.
 */
@Suppress("DataClassTypedIDs") // ids are checked against the data when the draft is applied
data class EditTransactionDraft(
    /** The new transaction's id: its tags are associated with it as they are chosen, and a re-save upserts. */
    val transactionId: UUID?,
    val type: TransactionType,
    val amount: String,
    val title: String?,
    val description: String?,
    val accountId: UUID?,
    val toAccountId: UUID?,
    val categoryId: UUID?,
    val dateTime: Instant?,
    val dueDate: Instant?,
    val exchangeRate: String?,
) {
    companion object {
        const val KEY = "edit_transaction_draft"
        internal const val TRANSACTION_ID = "transaction_id"

        internal const val TYPE = "type"
        internal const val AMOUNT = "amount"
        internal const val TITLE = "title"
        internal const val DESCRIPTION = "description"
        internal const val ACCOUNT = "account"
        internal const val TO_ACCOUNT = "to_account"
        internal const val CATEGORY = "category"
        internal const val DATE_TIME = "date_time"
        internal const val DUE_DATE = "due_date"
        internal const val EXCHANGE_RATE = "exchange_rate"

        /** Null when the bundle is not a draft (missing or unreadable parts are dropped, never guessed). */
        @Suppress("CyclomaticComplexMethod", "ReturnCount")
        fun fromBundle(bundle: Bundle?): EditTransactionDraft? {
            bundle ?: return null
            val type = runCatching { TransactionType.valueOf(bundle.getString(TYPE) ?: return null) }
                .getOrNull() ?: return null
            return EditTransactionDraft(
                transactionId = bundle.uuid(TRANSACTION_ID),
                type = type,
                amount = bundle.getString(AMOUNT) ?: return null,
                title = bundle.getString(TITLE),
                description = bundle.getString(DESCRIPTION),
                accountId = bundle.uuid(ACCOUNT),
                toAccountId = bundle.uuid(TO_ACCOUNT),
                categoryId = bundle.uuid(CATEGORY),
                dateTime = bundle.instant(DATE_TIME),
                dueDate = bundle.instant(DUE_DATE),
                exchangeRate = bundle.getString(EXCHANGE_RATE)?.takeIf { it.toBigDecimalOrNull() != null },
            )
        }

        private fun Bundle.uuid(key: String): UUID? =
            getString(key)?.let { runCatching { UUID.fromString(it) }.getOrNull() }

        private fun Bundle.instant(key: String): Instant? =
            getString(key)?.let { runCatching { Instant.parse(it) }.getOrNull() }
    }
}

fun EditTransactionDraft.toBundle(): Bundle = Bundle().apply {
    putString(EditTransactionDraft.TRANSACTION_ID, transactionId?.toString())
    putString(EditTransactionDraft.TYPE, type.name)
    putString(EditTransactionDraft.AMOUNT, amount)
    putString(EditTransactionDraft.TITLE, title)
    putString(EditTransactionDraft.DESCRIPTION, description)
    putString(EditTransactionDraft.ACCOUNT, accountId?.toString())
    putString(EditTransactionDraft.TO_ACCOUNT, toAccountId?.toString())
    putString(EditTransactionDraft.CATEGORY, categoryId?.toString())
    putString(EditTransactionDraft.DATE_TIME, dateTime?.toString())
    putString(EditTransactionDraft.DUE_DATE, dueDate?.toString())
    putString(EditTransactionDraft.EXCHANGE_RATE, exchangeRate)
}

/** The amount as a decimal, or null when it is not a usable non-negative number. */
fun EditTransactionDraft.amountOrNull(): BigDecimal? = amount.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
