@file:Suppress("DataClassTypedIDs")

package com.fernwallet.data.db.dao.read

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import java.util.UUID

/** Grouped reads for the trends (NEW-03). The statements are built by `InsightsSql`; see there. */
@Dao
interface InsightsDao {
    @RawQuery
    suspend fun flows(query: SupportSQLiteQuery): List<FlowRecord>

    @RawQuery
    suspend fun categoryFlows(query: SupportSQLiteQuery): List<CategoryFlowRecord>

    /** When the oldest settled transaction happened, in epoch milliseconds (an index lookup). */
    @Query("SELECT MIN(dateTime) FROM transactions WHERE isDeleted = 0 AND dateTime IS NOT NULL")
    suspend fun firstTransactionAt(): Long?

    /** When the next settled transaction dated after [after] (epoch ms) happens: when "so far" would change. */
    @Query("SELECT MIN(dateTime) FROM transactions WHERE isDeleted = 0 AND dateTime > :after")
    suspend fun nextTransactionAfter(after: Long): Long?
}

/** A row of a flows query. [kind] is `INCOME`, `EXPENSE`, `TRANSFER` (out of the account) or `TRANSFER_IN`. */
data class FlowRecord(val bucket: Int, val accountId: UUID, val kind: String, val total: Double)

data class CategoryFlowRecord(val bucket: Int, val accountId: UUID, val categoryId: UUID?, val total: Double)
