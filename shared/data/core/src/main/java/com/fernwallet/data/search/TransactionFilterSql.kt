package com.fernwallet.data.search

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery

/** A SELECT over `transactions` (alias `t`) and its bound [args], in the order of the `?` in [sql]. */
class FilterQuery(val sql: String, val args: List<Any>) {
    fun toSupportQuery(): SupportSQLiteQuery = SimpleSQLiteQuery(sql, args.toTypedArray())
}

/**
 * The one filter-to-SQL function behind Search and Reports (NEW-04, PERF-04). Every value is a bound
 * argument; the only text in the statement is fixed here. Lists of more than [MaxInlineList] values are
 * bound as one delimited string, so a long list can never reach SQLite's variable limit (999 before
 * Android 11).
 *
 * It returns a superset where SQL can't be exact: text (see [likePattern]) is narrowed in SQL and decided
 * by [TransactionFilter.matchesText]; `excludeText` is applied only by that rule. Everything else
 * (types, accounts, categories, tags, dates, amounts) is exact in SQL.
 *
 * Index use: a date range searches `index_transactions_dateTime` or `index_transactions_dueDate`; the
 * other conditions filter those rows.
 */
object TransactionFilterSql {
    const val MaxInlineList = 40

    /** Differences below this are rounding in the conversion, not different amounts. */
    private const val AmountEpsilon = 1e-9

    fun build(filter: TransactionFilter, amount: AmountContext? = null): FilterQuery {
        val args = mutableListOf<Any>()
        val where = mutableListOf("t.isDeleted = 0")
        val range = filter.amount?.takeIf { it.min != null || it.max != null }
        require(range == null || amount != null) { "An amount filter needs an AmountContext" }

        filter.includeText.takeIf { it.isNotEmpty() }?.let { terms ->
            where += terms.joinToString(" OR ", "(", ")") {
                args += likePattern(it.normalizedTerm())
                args += likePattern(it.normalizedTerm())
                "(t.title LIKE ? ESCAPE '\\' OR t.description LIKE ? ESCAPE '\\' " +
                    "OR instr(t.title, char(0)) > 0 OR instr(t.description, char(0)) > 0)"
            }
        }
        if (filter.types.isNotEmpty()) where += inList("t.type", filter.types.map { it.name }, args)
        if (filter.accountIds.isNotEmpty()) {
            val ids = filter.accountIds.map { it.toString() }
            where += "(" + inList("t.accountId", ids, args) + " OR (t.type = 'TRANSFER' AND " +
                inList("t.toAccountId", ids, args) + "))"
        }
        filter.categoryIds?.let { where += categoryClause(it, filter.transfersIgnoreCategory, args) }
        if (filter.includeTagIds.isNotEmpty()) where += "t.id IN (${taggedWith(filter.includeTagIds, args)})"
        if (filter.excludeTagIds.isNotEmpty()) where += "t.id NOT IN (${taggedWith(filter.excludeTagIds, args)})"
        dateClause(filter, args)?.let { where += it }
        if (range != null && amount != null) where += amountClause(filter, range, amount, args)

        val join = if (range != null) {
            " LEFT JOIN accounts fa ON fa.id = t.accountId LEFT JOIN accounts ta ON ta.id = t.toAccountId"
        } else {
            ""
        }
        // The id makes the order total, so a read in pages never repeats or skips a row.
        val sql = "SELECT t.* FROM transactions t$join WHERE ${where.joinToString(" AND ")} " +
            "ORDER BY t.dateTime DESC, t.dueDate ASC, t.id"
        return FilterQuery(sql, args)
    }

    private fun inList(column: String, values: Collection<String>, args: MutableList<Any>): String = when {
        values.isEmpty() -> "0"
        values.size <= MaxInlineList -> {
            args.addAll(values)
            values.joinToString(",", "$column IN (", ")") { "?" }
        }

        else -> {
            // Ids, type names and the like never contain a comma.
            args += values.joinToString(",", ",", ",")
            "instr(?, ',' || $column || ',') > 0"
        }
    }

    private fun categoryClause(
        categories: Set<java.util.UUID?>,
        transfersIgnoreCategory: Boolean,
        args: MutableList<Any>,
    ): String {
        val parts = mutableListOf<String>()
        categories.filterNotNull().takeIf { it.isNotEmpty() }
            ?.let { parts += inList("t.categoryId", it.map(java.util.UUID::toString), args) }
        if (null in categories) parts += "t.categoryId IS NULL"
        if (transfersIgnoreCategory) parts += "t.type = 'TRANSFER'"
        return if (parts.isEmpty()) "0" else parts.joinToString(" OR ", "(", ")")
    }

    private fun taggedWith(tags: Set<java.util.UUID>, args: MutableList<Any>): String =
        "SELECT a.associatedId FROM tags_association a WHERE " + inList("a.tagId", tags.map { it.toString() }, args)

    /** The row's own date: when it happened, or its due date while it is unpaid. */
    private fun dateClause(filter: TransactionFilter, args: MutableList<Any>): String? {
        val from = filter.from?.toEpochMilli()
        val to = filter.to?.toEpochMilli()
        if (from == null && to == null) return null
        fun bounds(column: String): String = buildList {
            if (from != null) {
                args += from
                add("$column >= ?")
            }
            if (to != null) {
                args += to
                add("$column <= ?")
            }
        }.joinToString(" AND ")
        val happened = bounds("t.dateTime")
        return "(($happened) OR (t.dateTime IS NULL AND ${bounds("t.dueDate")}))"
    }

    /**
     * The amount in the base currency, as Reports compares it: a transfer into a selected account from one
     * outside the selection counts what arrived (`toAmount`, else `amount`, in the receiving account's
     * currency); anything else counts `amount` in its own account's currency. An unknown rate gives NULL,
     * which no range contains.
     */
    private fun amountClause(
        filter: TransactionFilter,
        range: AmountRange,
        context: AmountContext,
        args: MutableList<Any>,
    ): String {
        val selected = filter.accountIds.map { it.toString() }
        val arrived = if (selected.isEmpty()) {
            "0"
        } else {
            "(t.type = 'TRANSFER' AND ${inList("t.toAccountId", selected, args)} AND NOT " +
                "(${inList("t.accountId", selected, args)}))"
        }
        val rates = Rates(context, args)
        val received = "CASE WHEN t.toAmount > 0 THEN t.toAmount ELSE t.amount END / " + rates.lookup("ta")
        val own = "t.amount / " + rates.lookup("fa")
        val value = "CASE WHEN $arrived THEN $received ELSE $own END"
        return when {
            range.min != null && range.max != null -> {
                args += range.min.toDouble() - AmountEpsilon
                args += range.max.toDouble() + AmountEpsilon
                "($value) BETWEEN ? AND ?"
            }

            range.min != null -> {
                args += range.min.toDouble() - AmountEpsilon
                "($value) >= ?"
            }

            else -> {
                args += requireNotNull(range.max).toDouble() + AmountEpsilon
                "($value) <= ?"
            }
        }
    }

    /**
     * The rates as ONE bound string, `|EUR=0.9|JPY=150.0|`, looked up by code with `instr`. A statement that
     * listed each currency would bind several values per currency and reach SQLite's variable limit
     * (999 before Android 11) with a long rate table; this binds two values, however many currencies there are.
     * Both are numbered (`?n`) because the lookup uses each several times; a plain `?` after them continues
     * from the last number, so [args] stays in the order of the statement.
     */
    private class Rates(context: AmountContext, args: MutableList<Any>) {
        private val ratesParam: Int
        private val baseParam: Int

        init {
            val base = code(context.baseCurrency)
            val rates = mapOf(base to 1.0) + context.ratePerBase
                .filterValues { it > 0 && it.isFinite() }
                .mapKeys { code(it.key) }
                .filterKeys { it != base }
            args += rates.entries.filter { it.key.isNotEmpty() }
                .joinToString("|", "|", "|") { (code, rate) -> "${escape(code)}=$rate" }
            ratesParam = args.size
            args += base
            baseParam = args.size
        }

        /**
         * The rate of the account's currency (the wallet's base currency when it has none, or a blank one);
         * NULL when unknown, so no range contains the amount. `CAST` reads the number up to the next `|`.
         * Any code is supported: `%`, `|` and `=` are escaped on both sides, so no code can end an entry early.
         */
        fun lookup(alias: String): String =
            "(SELECT CASE WHEN c = '' OR p = 0 THEN NULL " +
                "ELSE CAST(substr(?$ratesParam, p + length(c) + 2) AS REAL) END FROM " +
                "(SELECT c, instr(?$ratesParam, '|' || c || '=') AS p FROM " +
                "(SELECT $EscapedSql AS c FROM " +
                "(SELECT UPPER(TRIM(COALESCE(NULLIF(TRIM($alias.currency), ''), ?$baseParam))) AS raw))))"

        private companion object {
            /** How SQLite upper-cases and trims: ASCII letters and spaces only, so the same rule is used here. */
            fun code(value: String): String =
                value.trim(' ').map { if (it in 'a'..'z') it.uppercaseChar() else it }.joinToString("")

            fun escape(code: String): String = code.replace("%", "%25").replace("|", "%7C").replace("=", "%3D")

            const val EscapedSql = "REPLACE(REPLACE(REPLACE(raw, '%', '%25'), '|', '%7C'), '=', '%3D')"
        }
    }
}
