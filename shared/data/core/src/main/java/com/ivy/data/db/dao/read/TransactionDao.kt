package com.ivy.data.db.dao.read

import androidx.room.Dao
import androidx.room.Query
import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.TransactionEntity
import java.time.Instant
import java.util.UUID

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE isDeleted = 0 ORDER BY dateTime DESC, dueDate ASC")
    suspend fun findAll(): List<TransactionEntity>

    @Suppress("FunctionNaming")
    @Deprecated("legacy remove")
    @Query("SELECT * FROM transactions WHERE isDeleted = 0 LIMIT 1")
    suspend fun findAll_LIMIT_1(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND type = :type ORDER BY dateTime DESC")
    suspend fun findAllByType(type: TransactionType): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND type = :type and accountId = :accountId ORDER BY dateTime DESC"
    )
    suspend fun findAllByTypeAndAccount(
        type: TransactionType,
        accountId: UUID
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND type = :type and accountId = :accountId and dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllByTypeAndAccountBetween(
        type: TransactionType,
        accountId: UUID,
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    /**
     * Stored rows the transaction mapper rejects, by reason, so they can be reported instead of
     * vanishing. Transfers with a missing account are left to orphan recovery and not counted here.
     */
    @Query(
        "SELECT " +
            "COALESCE(SUM(NOT (amount > 0 AND amount < 1e309)), 0) AS nonPositiveAmount, " +
            "COALESCE(SUM(dateTime IS NULL AND dueDate IS NULL), 0) AS missingDate, " +
            "COALESCE(SUM(type != 'TRANSFER' AND " +
            "accountId NOT IN (SELECT id FROM accounts WHERE isDeleted = 0)), 0) AS missingAccount, " +
            "COALESCE(SUM(type = 'TRANSFER' AND toAccountId = accountId), 0) AS selfTransfer " +
            "FROM transactions WHERE isDeleted = 0"
    )
    suspend fun countInvalid(): InvalidTransactionCounts

    /** Transfers with an endpoint that isn't an active account: a cheap pre-filter for orphan transfers. */
    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND type = :type AND (toAccountId IS NULL " +
            "OR toAccountId NOT IN (SELECT id FROM accounts WHERE isDeleted = 0) " +
            "OR accountId NOT IN (SELECT id FROM accounts WHERE isDeleted = 0))"
    )
    suspend fun findAllTransfersWithMissingAccount(
        type: TransactionType = TransactionType.TRANSFER
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND type = :type and toAccountId = :toAccountId ORDER BY dateTime DESC"
    )
    suspend fun findAllTransfersToAccount(
        toAccountId: UUID,
        type: TransactionType = TransactionType.TRANSFER
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND type = :type and toAccountId = :toAccountId and dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllTransfersToAccountBetween(
        toAccountId: UUID,
        startDate: Instant,
        endDate: Instant,
        type: TransactionType = TransactionType.TRANSFER
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllBetween(
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND accountId = :accountId AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllByAccountAndBetween(
        accountId: UUID,
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND (categoryId = :categoryId) AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllByCategoryAndBetween(
        categoryId: UUID,
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND (categoryId IS NULL) AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllUnspecifiedAndBetween(
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND (categoryId = :categoryId) AND type = :type AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllByCategoryAndTypeAndBetween(
        categoryId: UUID,
        type: TransactionType,
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND (categoryId IS NULL) AND type = :type AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllUnspecifiedAndTypeAndBetween(
        type: TransactionType,
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND toAccountId = :toAccountId AND dateTime >= :startDate AND dateTime <= :endDate ORDER BY dateTime DESC"
    )
    suspend fun findAllToAccountAndBetween(
        toAccountId: UUID,
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dueDate >= :startDate AND dueDate <= :endDate ORDER BY dueDate ASC"
    )
    suspend fun findAllDueToBetween(
        startDate: Instant,
        endDate: Instant
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dueDate >= :startDate AND dueDate <= :endDate AND (categoryId = :categoryId) ORDER BY dateTime DESC, dueDate ASC"
    )
    suspend fun findAllDueToBetweenByCategory(
        startDate: Instant,
        endDate: Instant,
        categoryId: UUID
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dueDate >= :startDate AND dueDate <= :endDate AND (categoryId IS NULL) ORDER BY dateTime DESC, dueDate ASC"
    )
    suspend fun findAllDueToBetweenByCategoryUnspecified(
        startDate: Instant,
        endDate: Instant,
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dueDate >= :startDate AND dueDate <= :endDate AND accountId = :accountId ORDER BY dateTime DESC, dueDate ASC"
    )
    suspend fun findAllDueToBetweenByAccount(
        startDate: Instant,
        endDate: Instant,
        accountId: UUID
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND recurringRuleId = :recurringRuleId ORDER BY dateTime DESC"
    )
    suspend fun findAllByRecurringRuleId(recurringRuleId: UUID): List<TransactionEntity>

    /** Every row of a rule, skipped ones (soft-deleted) included: the identity of its occurrences. */
    @Query("SELECT * FROM transactions WHERE recurringRuleId = :recurringRuleId")
    suspend fun findAllOccurrencesByRuleId(recurringRuleId: UUID): List<TransactionEntity>

    /** Skipped occurrences. They stay in the wallet (and its backups) so the rule never regenerates them. */
    @Query("SELECT * FROM transactions WHERE isDeleted = 1 AND recurringRuleId IS NOT NULL AND dateTime IS NULL")
    suspend fun findAllSkippedOccurrences(): List<TransactionEntity>

    /** The earliest unpaid due date from [from] on, per rule. */
    @Query(
        "SELECT recurringRuleId AS ruleId, MIN(dueDate) AS nextDue FROM transactions " +
            "WHERE isDeleted = 0 AND dateTime IS NULL AND recurringRuleId IS NOT NULL AND dueDate >= :from " +
            "GROUP BY recurringRuleId"
    )
    suspend fun findNextDueByRule(from: Instant): List<NextDue>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dateTime >= :startDate AND dateTime <= :endDate AND type = :type ORDER BY dateTime DESC"
    )
    suspend fun findAllBetweenAndType(
        startDate: Instant,
        endDate: Instant,
        type: TransactionType
    ): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND dateTime >= :startDate AND dateTime <= :endDate AND recurringRuleId = :recurringRuleId ORDER BY dateTime DESC"
    )
    suspend fun findAllBetweenAndRecurringRuleId(
        startDate: Instant,
        endDate: Instant,
        recurringRuleId: UUID
    ): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun findById(id: UUID): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id in (:ids)")
    suspend fun findByIds(ids: List<UUID>): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE isSynced = :synced AND isDeleted = :deleted")
    suspend fun findByIsSyncedAndIsDeleted(
        synced: Boolean,
        deleted: Boolean = false
    ): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE isDeleted = 0 AND dateTime IS NOT null")
    suspend fun countHappenedTransactions(): Long

    /**
     * Search (PERF-04): transactions whose title or description is LIKE [pattern], in the order of
     * [findAll]. [pattern] escapes `%`, `_` and `\` with `\`. SQLite's LIKE ignores case for ASCII
     * only, so callers widen the pattern and filter the result exactly (see the search screen). LIKE also
     * stops at NUL, so rows with a NUL in either field are always returned for that exact filter.
     */
    @Query(
        "SELECT * FROM transactions WHERE isDeleted = 0 AND " +
            "(title LIKE :pattern ESCAPE '\\' OR description LIKE :pattern ESCAPE '\\' " +
            "OR instr(title, char(0)) > 0 OR instr(description, char(0)) > 0) " +
            "ORDER BY dateTime DESC, dueDate ASC"
    )
    suspend fun findAllByTitleOrDescriptionLike(pattern: String): List<TransactionEntity>

    // Smart Title Suggestions
    @Query("SELECT * FROM transactions WHERE title LIKE :pattern AND isDeleted = 0")
    suspend fun findAllByTitleMatchingPattern(pattern: String): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE title LIKE :pattern AND isDeleted = 0")
    suspend fun countByTitleMatchingPattern(
        pattern: String,
    ): Long

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND (categoryId = :categoryId) ORDER BY dateTime DESC")
    suspend fun findAllByCategory(
        categoryId: UUID,
    ): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE title LIKE :pattern AND categoryId = :categoryId AND isDeleted = 0")
    suspend fun countByTitleMatchingPatternAndCategoryId(
        pattern: String,
        categoryId: UUID
    ): Long

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND accountId = :accountId ORDER BY dateTime DESC")
    suspend fun findAllByAccount(
        accountId: UUID
    ): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE title LIKE :pattern AND accountId = :accountId AND isDeleted = 0")
    suspend fun countByTitleMatchingPatternAndAccountId(
        pattern: String,
        accountId: UUID
    ): Long

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND loanId = :loanId AND loanRecordId IS NULL")
    suspend fun findLoanTransaction(
        loanId: UUID
    ): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND loanRecordId = :loanRecordId")
    suspend fun findLoanRecordTransaction(
        loanRecordId: UUID
    ): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 AND loanId = :loanId")
    suspend fun findAllByLoanId(
        loanId: UUID
    ): List<TransactionEntity>
}

@Suppress("DataClassTypedIDs") // a Room query result: a rule id as stored
data class NextDue(val ruleId: UUID, val nextDue: Instant)
