package com.fernwallet.data.planned

import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.PlannedPaymentRuleDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.IntervalType
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * Keeps every planned-payment rule supplied with its upcoming occurrences (FIN-04), as ordinary
 * planned transactions (`dateTime` null, `dueDate` set, `recurringRuleId` = the rule).
 *
 * Identity: an occurrence is the rule's `k`-th [RecurrenceCalculator] date. An existing row covers the
 * occurrence closest to its due date (a paid row: the date it was paid for), so rows an older version
 * generated in UTC, with a drifted day, still count and nothing is duplicated.
 *
 * A skipped occurrence stays as a soft-deleted row (`isDeleted`), so it covers its occurrence too.
 * New rows are only added after the last covered occurrence, so a gap before it (a row an older
 * version deleted, or the user removed) is never refilled. Overdue rows are added only for the last
 * [MAX_PAST] occurrences, and at most [MAX_PER_RULE] per run: a wallet unopened for years doesn't flood.
 *
 * Each run is one database transaction (all rules or none), and idempotent: a second run adds nothing.
 */
class TopUpPlannedPaymentsUseCase @Inject constructor(
    private val ruleDao: PlannedPaymentRuleDao,
    private val transactionDao: TransactionDao,
    private val transactionWriter: WriteTransactionDao,
    private val transactionRunner: DbTransactionRunner,
    private val timeProvider: TimeProvider,
) {
    /** Tops up every rule. Returns how many planned transactions were added. */
    suspend fun topUpAll(): Int = transactionRunner.run { ruleDao.findAll().sumOf { reconcile(it, rebuild = false) } }

    /**
     * After a rule was saved (call it in the transaction that saves the rule): its unpaid rows follow
     * the rule again. A row that already matches is kept as it is; an edited amount, category or
     * schedule replaces the others. Paid and skipped rows stay, and so do overdue rows that existed.
     * Unlike [topUpAll] it refills gaps in the future, because a new schedule has different dates.
     */
    suspend fun rebuild(rule: PlannedPaymentRuleEntity): Int = transactionRunner.run { reconcile(rule, rebuild = true) }

    private suspend fun reconcile(rule: PlannedPaymentRuleEntity, rebuild: Boolean): Int {
        val anchor = rule.startDate ?: return 0
        val rows = transactionDao.findAllOccurrencesByRuleId(rule.id)
        return if (rule.oneTime) oneTime(rule, anchor, rows, rebuild) else recurring(rule, anchor, rows, rebuild)
    }

    private suspend fun oneTime(
        rule: PlannedPaymentRuleEntity,
        date: Instant,
        rows: List<TransactionEntity>,
        rebuild: Boolean,
    ): Int {
        val due = rows.filter { rebuild && it.isDue() }
        val moved = due.filter { it.dueDate != date }
        moved.forEach { transactionWriter.deleteById(it.id) }
        due.firstOrNull { it.dueDate == date }?.let { updateInPlace(rule, it) }
        return if (rows.size == moved.size) add(rule, listOf(date)) else 0
    }

    private suspend fun recurring(
        rule: PlannedPaymentRuleEntity,
        anchor: Instant,
        rows: List<TransactionEntity>,
        rebuild: Boolean,
    ): Int {
        val n = rule.intervalN
        val type = rule.intervalType
        if (n == null || type == null || !RecurrenceCalculator.isValid(n, type)) return 0
        val schedule = Schedule(anchor, timeProvider.getZoneId(), n, type)
        // A rebuild leaves overdue rows alone (identity and data); it rewrites today's and later ones.
        val rebuildable = rows.filter { rebuild && it.isDue() && it.dueDate?.isBefore(schedule.todayStart) == false }
        val dates = schedule.slotsToAdd(rows, rebuildable, rebuild).mapNotNull(schedule::at)
        return add(rule, if (rebuild) replaceDueRows(rule, rebuildable, dates) else dates)
    }

    /**
     * Brings the rebuildable rows in line with the rule: a row on a wanted date keeps its id and takes the
     * rule's details, any other is deleted (or was a duplicate). Returns the dates that still need a row.
     */
    private suspend fun replaceDueRows(
        rule: PlannedPaymentRuleEntity,
        due: List<TransactionEntity>,
        dates: List<Instant>,
    ): List<Instant> {
        val kept = mutableSetOf<Instant>()
        due.forEach { row ->
            val stays = row.dueDate in dates && kept.add(row.dueDate!!)
            if (!stays) transactionWriter.deleteById(row.id) else if (!row.matches(rule)) updateInPlace(rule, row)
        }
        return dates.filter { it !in kept }
    }

    private suspend fun updateInPlace(rule: PlannedPaymentRuleEntity, row: TransactionEntity) {
        if (row.matches(rule)) return
        transactionWriter.save(
            row.copy(
                accountId = rule.accountId,
                type = rule.type,
                amount = rule.amount,
                title = rule.title,
                description = rule.description,
                categoryId = rule.categoryId,
                isSynced = false,
            )
        )
    }

    /** A rule's dates: occurrence numbers counted from the anchor, in the user's time zone. */
    private inner class Schedule(val anchor: Instant, val zone: ZoneId, val n: Int, val type: IntervalType) {
        private val today = timeProvider.utcNow().atZone(zone).toLocalDate()

        val todayStart: Instant = today.atStartOfDay(zone).toInstant()

        // Through the same day next year, inclusive.
        private val horizon = today.plusMonths(HORIZON_MONTHS).plusDays(1).atStartOfDay(zone).toInstant()

        /** The first occurrence from today on (0 at the earliest: the anchor is never earlier). */
        private val current = RecurrenceCalculator
            .firstAtOrAfter(anchor, zone, n, type, todayStart)
            .coerceAtLeast(0)

        fun at(k: Long): Instant? = RecurrenceCalculator.occurrence(anchor, zone, n, type, k)

        private fun slot(date: Instant): Long = RecurrenceCalculator.nearest(anchor, zone, n, type, date)

        private fun ahead(from: Long): Sequence<Long> = generateSequence(from) { it + 1 }
            .takeWhile { k -> at(k)?.let { k < current + MIN_AHEAD || !it.isAfter(horizon) } == true }

        /**
         * The occurrence numbers that need a new row, at most [MAX_PER_RULE]. The cap counts new rows
         * only: a rebuild never reaches rows from before today (see [recurring]), so none is dropped for it.
         */
        fun slotsToAdd(
            rows: List<TransactionEntity>,
            rebuildable: List<TransactionEntity>,
            rebuild: Boolean
        ): List<Long> {
            val blocked = (if (rebuild) rows - rebuildable.toSet() else rows)
                .mapNotNull { it.coveredDate() }.map(::slot).toSet()
            val after = (blocked.maxOrNull() ?: -1L) + 1
            val wanted = if (rebuild) {
                // A rule with no rows at all is given a few overdue ones; otherwise from today on.
                val backfill = if (rows.isEmpty()) (current - MAX_PAST).coerceAtLeast(0) until current else emptyList()
                backfill + ahead(current)
            } else {
                (maxOf(0L, current - MAX_PAST, after) until current) + ahead(maxOf(current, after))
            }
            return wanted.filter { it >= 0 && it !in blocked }.toSortedSet().take(MAX_PER_RULE)
        }
    }

    private suspend fun add(rule: PlannedPaymentRuleEntity, dueDates: List<Instant>): Int {
        transactionWriter.saveMany(
            dueDates.map {
                TransactionEntity(
                    accountId = rule.accountId,
                    type = rule.type,
                    amount = rule.amount,
                    title = rule.title,
                    description = rule.description,
                    categoryId = rule.categoryId,
                    dueDate = it,
                    recurringRuleId = rule.id,
                )
            }
        )
        return dueDates.size
    }

    private fun TransactionEntity.isDue(): Boolean = dateTime == null && !isDeleted

    private fun TransactionEntity.matches(rule: PlannedPaymentRuleEntity): Boolean =
        accountId == rule.accountId && type == rule.type && amount == rule.amount && title == rule.title &&
            description == rule.description && categoryId == rule.categoryId

    /** The date a row stands for: when it was due, or for a paid row when it was due before it was paid. */
    private fun TransactionEntity.coveredDate(): Instant? =
        if (dateTime == null) dueDate else paidForDateTime ?: dateTime

    companion object {
        /** Overdue occurrences added to a rule that has none yet (or none for a long time). */
        const val MAX_PAST = 12L

        /** At least this many occurrences ahead, or [HORIZON_MONTHS] months, whichever reaches further. */
        const val MIN_AHEAD = 12L
        const val HORIZON_MONTHS = 12L

        /** A daily rule needs 366 for the horizon; the cap only stops a runaway. */
        const val MAX_PER_RULE = 400
    }
}
