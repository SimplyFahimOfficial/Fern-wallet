@file:Suppress("DataClassTypedIDs")

package com.fernwallet.data.insights

import java.time.Instant
import java.util.UUID

/** One period of the trend charts: `[start, end)`. [index] counts from 0, oldest first. */
data class MonthBucket(val index: Int, val start: Instant, val end: Instant)

enum class FlowKind { INCOME, EXPENSE, TRANSFER_OUT, TRANSFER_IN }

/**
 * What one account did in one bucket, in the account's currency. [bucket] [OpeningBucket] is everything
 * before the first bucket, so a running balance can start from it. Grouped in SQL, never row by row.
 */
data class FlowRow(val bucket: Int, val accountId: UUID, val kind: FlowKind, val amount: Double)

/** Expenses of one account in one bucket for one category (null: none), in the account's currency. */
data class CategoryFlowRow(val bucket: Int, val accountId: UUID, val categoryId: UUID?, val amount: Double)

const val OpeningBucket = -1
