package com.fernwallet.planned.edit

import android.os.Bundle
import com.fernwallet.data.model.IntervalType
import com.fernwallet.base.model.TransactionType
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID

/**
 * What the user typed into a new planned payment, as text and ids only, for a `SavedStateHandle`
 * (ARCH-03). The amount is exact decimal text, and ids are checked against the data when applied.
 */
@Suppress("DataClassTypedIDs") // ids are checked against the data when the draft is applied
data class EditPlannedDraft(
    /** The new rule's id: a re-save upserts it instead of making a second rule. */
    val ruleId: UUID?,
    val type: TransactionType,
    val amount: String,
    val title: String?,
    val description: String?,
    val accountId: UUID?,
    val categoryId: UUID?,
    val startDate: LocalDateTime?,
    val intervalN: Int?,
    val intervalType: IntervalType?,
    val oneTime: Boolean,
) {
    companion object {
        const val KEY = "edit_planned_draft"
        internal const val RULE_ID = "rule_id"
        internal const val NONE = Int.MIN_VALUE

        internal const val TYPE = "type"
        internal const val AMOUNT = "amount"
        internal const val TITLE = "title"
        internal const val DESCRIPTION = "description"
        internal const val ACCOUNT = "account"
        internal const val CATEGORY = "category"
        internal const val START_DATE = "start_date"
        internal const val INTERVAL_N = "interval_n"
        internal const val INTERVAL_TYPE = "interval_type"
        internal const val ONE_TIME = "one_time"

        /** Null when the bundle is not a draft; unreadable optional parts are dropped, never guessed. */
        @Suppress("ReturnCount")
        fun fromBundle(bundle: Bundle?): EditPlannedDraft? {
            bundle ?: return null
            val type = runCatching { TransactionType.valueOf(bundle.getString(TYPE) ?: return null) }
                .getOrNull() ?: return null
            return EditPlannedDraft(
                ruleId = bundle.getString(RULE_ID)?.let { runCatching { UUID.fromString(it) }.getOrNull() },
                type = type,
                amount = bundle.getString(AMOUNT) ?: return null,
                title = bundle.getString(TITLE),
                description = bundle.getString(DESCRIPTION),
                accountId = bundle.getString(ACCOUNT)?.let { runCatching { UUID.fromString(it) }.getOrNull() },
                categoryId = bundle.getString(CATEGORY)?.let { runCatching { UUID.fromString(it) }.getOrNull() },
                startDate = bundle.getString(START_DATE)?.let {
                    runCatching { LocalDateTime.parse(it) }.getOrNull()
                },
                intervalN = bundle.getInt(INTERVAL_N, NONE).takeIf { it != NONE },
                intervalType = bundle.getString(INTERVAL_TYPE)?.let {
                    runCatching { IntervalType.valueOf(it) }.getOrNull()
                },
                oneTime = bundle.getBoolean(ONE_TIME),
            )
        }
    }
}

fun EditPlannedDraft.toBundle(): Bundle = Bundle().apply {
    putString(EditPlannedDraft.RULE_ID, ruleId?.toString())
    putString(EditPlannedDraft.TYPE, type.name)
    putString(EditPlannedDraft.AMOUNT, amount)
    putString(EditPlannedDraft.TITLE, title)
    putString(EditPlannedDraft.DESCRIPTION, description)
    putString(EditPlannedDraft.ACCOUNT, accountId?.toString())
    putString(EditPlannedDraft.CATEGORY, categoryId?.toString())
    putString(EditPlannedDraft.START_DATE, startDate?.toString())
    putInt(EditPlannedDraft.INTERVAL_N, intervalN ?: EditPlannedDraft.NONE)
    putString(EditPlannedDraft.INTERVAL_TYPE, intervalType?.name)
    putBoolean(EditPlannedDraft.ONE_TIME, oneTime)
}

/** The amount as a decimal, or null when it is not a usable non-negative number. */
fun EditPlannedDraft.amountOrNull(): BigDecimal? = amount.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
