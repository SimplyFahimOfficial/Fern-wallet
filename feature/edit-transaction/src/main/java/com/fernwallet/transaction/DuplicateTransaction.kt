package com.fernwallet.transaction

import com.fernwallet.base.legacy.Transaction
import java.time.Instant
import java.util.UUID

/**
 * A copy that stands alone. Kept links would let editing the copy overwrite the original loan or
 * loan record, and would tie it to the planned payment the original came from. [paidFor] goes too:
 * the original's month would be wrong on the copy. An unpaid item stays unpaid.
 */
internal fun Transaction.duplicated(id: UUID, at: Instant): Transaction = copy(
    id = id,
    dateTime = dateTime?.let { at },
    loanId = null,
    loanRecordId = null,
    recurringRuleId = null,
    paidFor = null,
)
