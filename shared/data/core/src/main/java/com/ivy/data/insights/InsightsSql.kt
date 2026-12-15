package com.ivy.data.insights

import com.ivy.data.search.FilterQuery

/**
 * The grouped statements behind the net-worth and cash-flow trends (NEW-03). One statement per series, however
 * many months: the buckets are a `VALUES` table the transactions are joined to, so each month is one range scan
 * of `index_transactions_dateTime`, and the result is one row per bucket, account and kind. `CROSS JOIN` keeps the
 * buckets as the outer loop and `INDEXED BY` names the index: left to choose, SQLite built a temporary index of
 * the whole table on every run (1.9 s for ten years of history in LargeWalletRoomTest). Bucket bounds are computed
 * in Kotlin with the time zone's own rules, so a month never starts an hour off after a clock change.
 *
 * Which rows count is the ledger's rule for which rows exist: the transaction mapper drops a row with an
 * amount that is not above zero and finite, a transfer to the same account, or a transfer whose accounts
 * are not both there. The same rows are left out here, so the trend ends where the balances do.
 */
object InsightsSql {
    /** Bucket bounds are bound arguments (two each); SQLite allows 999 before Android 11. */
    const val MaxBuckets = 480

    private const val ValidAmount = "t.amount > 0 AND t.amount < 1e309"
    private const val Live = "t.isDeleted = 0 AND $ValidAmount"
    private const val BothAccountsExist =
        "t.toAccountId IS NOT NULL AND t.toAccountId != t.accountId AND " +
            "t.toAccountId IN (SELECT id FROM accounts WHERE isDeleted = 0) AND " +
            "t.accountId IN (SELECT id FROM accounts WHERE isDeleted = 0)"
    private const val ReceivedAmount = "CASE WHEN t.toAmount > 0 AND t.toAmount < 1e309 THEN t.toAmount ELSE t.amount END"

    /** Income, expenses and transfers per bucket and account, with the opening bucket first. */
    fun flows(buckets: List<MonthBucket>): FilterQuery {
        require(buckets.isNotEmpty() && buckets.size <= MaxBuckets) { "1 to $MaxBuckets buckets" }
        val args = mutableListOf<Any>()
        val table = bucketTable(buckets, withOpening = true, args)
        val join = "FROM b CROSS JOIN transactions t INDEXED BY index_transactions_dateTime ON t.dateTime >= b.s AND t.dateTime < b.e"
        val sql = "WITH b(idx, s, e) AS (VALUES $table) " +
            "SELECT b.idx AS bucket, t.accountId AS accountId, t.type AS kind, SUM(t.amount) AS total $join " +
            "WHERE $Live AND (t.type != 'TRANSFER' OR ($BothAccountsExist)) GROUP BY b.idx, t.accountId, t.type " +
            "UNION ALL " +
            "SELECT b.idx, t.toAccountId, 'TRANSFER_IN', SUM($ReceivedAmount) $join " +
            "WHERE $Live AND t.type = 'TRANSFER' AND $BothAccountsExist GROUP BY b.idx, t.toAccountId"
        // The table is the first statement's only arguments; the second statement reads the same `b`.
        return FilterQuery(sql, args)
    }

    /** Expenses per bucket, account and category (no opening bucket: only the periods being compared). */
    fun categoryFlows(buckets: List<MonthBucket>): FilterQuery {
        require(buckets.isNotEmpty() && buckets.size <= MaxBuckets) { "1 to $MaxBuckets buckets" }
        val args = mutableListOf<Any>()
        val table = bucketTable(buckets, withOpening = false, args)
        val sql = "WITH b(idx, s, e) AS (VALUES $table) " +
            "SELECT b.idx AS bucket, t.accountId AS accountId, t.categoryId AS categoryId, SUM(t.amount) AS total " +
            "FROM b CROSS JOIN transactions t INDEXED BY index_transactions_dateTime ON t.dateTime >= b.s AND t.dateTime < b.e " +
            "WHERE $Live AND t.type = 'EXPENSE' GROUP BY b.idx, t.accountId, t.categoryId"
        return FilterQuery(sql, args)
    }

    /** Unpaid planned transactions due by [horizonMillis] (overdue ones too), as bucket 0. */
    fun planned(horizonMillis: Long): FilterQuery {
        val unpaid = "FROM transactions t WHERE $Live AND t.dateTime IS NULL AND t.dueDate <= ?"
        val sql = "SELECT 0 AS bucket, t.accountId AS accountId, t.type AS kind, SUM(t.amount) AS total $unpaid " +
            "AND (t.type != 'TRANSFER' OR ($BothAccountsExist)) GROUP BY t.accountId, t.type " +
            "UNION ALL " +
            "SELECT 0, t.toAccountId, 'TRANSFER_IN', SUM($ReceivedAmount) $unpaid " +
            "AND t.type = 'TRANSFER' AND $BothAccountsExist GROUP BY t.toAccountId"
        return FilterQuery(sql, listOf(horizonMillis, horizonMillis))
    }

    private fun bucketTable(buckets: List<MonthBucket>, withOpening: Boolean, args: MutableList<Any>): String {
        val rows = mutableListOf<String>()
        if (withOpening) {
            // Everything before the first bucket: the running balance's starting point.
            rows += "(-1, ?, ?)"
            args += Long.MIN_VALUE
            args += buckets.first().start.toEpochMilli()
        }
        buckets.forEach {
            rows += "(${it.index}, ?, ?)" // an index is our own Int, never user text
            args += it.start.toEpochMilli()
            args += it.end.toEpochMilli()
        }
        return rows.joinToString(", ")
    }
}
