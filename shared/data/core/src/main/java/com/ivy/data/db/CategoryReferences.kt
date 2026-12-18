package com.ivy.data.db

import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.write.WriteBudgetDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.entity.BudgetEntity
import com.ivy.data.db.entity.PlannedPaymentRuleEntity
import com.ivy.data.db.entity.TransactionEntity
import java.util.UUID
import javax.inject.Inject

/**
 * A budget whose categories were all deleted, so saving it as it is would leave it pointing at nothing, and
 * saving it without them would make it a budget for every category. Nothing was written.
 */
class DeletedCategoryException(val categoryIds: Set<UUID>) : IllegalStateException("A category was deleted")

/** The category ids a budget lists, in its stored form (comma separated; empty or blank means every category). */
object BudgetCategoryIds {
    fun tokens(serialized: String?): List<String> =
        serialized?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    fun uuidOf(token: String): UUID? = runCatching { UUID.fromString(token) }.getOrNull()
}

/**
 * Keeps writes from storing the id of a category that no longer exists. A screen or worker may hold a category it
 * loaded before it was deleted: saving that selection after [com.ivy.domain.category.DeleteCategoryUseCase]
 * committed would bring the dead id back, into rows that then count in totals but in no category.
 *
 * The check reads the `categories` table, never a cache, and runs in the same database transaction as the write
 * ([atomically]). Writing transactions are serialized, so either the category still exists when the write runs (and a
 * deletion that follows clears the row it wrote) or it is gone and the write never stores it.
 */
class CategoryReferenceGuard @Inject constructor(
    private val categoryDao: CategoryDao,
    private val transactionRunner: DbTransactionRunner,
) {
    /** [block] in one database transaction (it joins the caller's, if there is one). */
    suspend fun <T> atomically(block: suspend () -> T): T = transactionRunner.run(block)

    /** The ones among [ids] that are categories now. */
    suspend fun liveIds(ids: Collection<UUID>): Set<UUID> =
        ids.toSet().chunked(CHUNK).flatMapTo(HashSet()) { categoryDao.findExistingIds(it) }

    /** [rows] with the category of each row that no longer exists taken off it (uncategorised). */
    suspend fun <E> uncategorisedIfDeleted(rows: List<E>, categoryOf: (E) -> UUID?, without: (E) -> E): List<E> {
        val live = liveIds(rows.mapNotNull(categoryOf))
        return rows.map { row -> if (categoryOf(row).let { it != null && it !in live }) without(row) else row }
    }

    /**
     * [budget] without the categories that no longer exist. A budget that listed some and now lists none is never
     * saved empty (that means every category): it is refused with [DeletedCategoryException] if [strict], and
     * otherwise returned as it is, so a bulk write (restore, Undo) neither fails nor changes what the budget covers.
     */
    suspend fun withoutDeletedCategories(budget: BudgetEntity, strict: Boolean): BudgetEntity {
        val tokens = BudgetCategoryIds.tokens(budget.categoryIdsSerialized)
        val listed = tokens.mapNotNull(BudgetCategoryIds::uuidOf)
        val live = if (listed.isEmpty()) emptySet() else liveIds(listed)
        val dead = listed.toSet() - live
        val kept = tokens.filter { token -> BudgetCategoryIds.uuidOf(token).let { it == null || it in live } }
        return when {
            dead.isEmpty() -> budget
            kept.isNotEmpty() -> budget.copy(categoryIdsSerialized = kept.joinToString(","))
            strict -> throw DeletedCategoryException(dead)
            else -> budget
        }
    }

    private companion object {
        const val CHUNK = 500 // SQLite limits the number of query parameters
    }
}

/** A [WriteTransactionDao] that stores no deleted category: such a transaction is saved uncategorised. */
class CategoryCheckedTransactionDao(
    private val delegate: WriteTransactionDao,
    private val guard: CategoryReferenceGuard,
) : WriteTransactionDao by delegate {
    override suspend fun save(value: TransactionEntity): Unit = saveMany(listOf(value))

    override suspend fun saveMany(value: List<TransactionEntity>): Unit = guard.atomically {
        delegate.saveMany(guard.uncategorisedIfDeleted(value, { it.categoryId }) { it.copy(categoryId = null) })
    }
}

/** A [WritePlannedPaymentRuleDao] that stores no deleted category: such a rule is saved uncategorised. */
class CategoryCheckedPlannedPaymentRuleDao(
    private val delegate: WritePlannedPaymentRuleDao,
    private val guard: CategoryReferenceGuard,
) : WritePlannedPaymentRuleDao by delegate {
    override suspend fun save(value: PlannedPaymentRuleEntity): Unit = saveMany(listOf(value))

    override suspend fun saveMany(value: List<PlannedPaymentRuleEntity>): Unit = guard.atomically {
        delegate.saveMany(guard.uncategorisedIfDeleted(value, { it.categoryId }) { it.copy(categoryId = null) })
    }
}

/**
 * A [WriteBudgetDao] that stores no deleted category. Saving one budget (the user's edit, or a reorder) is refused with
 * [DeletedCategoryException] when it would be left without categories, and a bulk save (restore, Undo) leaves such a
 * budget as it is: see [CategoryReferenceGuard.withoutDeletedCategories].
 */
class CategoryCheckedBudgetDao(
    private val delegate: WriteBudgetDao,
    private val guard: CategoryReferenceGuard,
) : WriteBudgetDao by delegate {
    override suspend fun save(value: BudgetEntity): Unit = guard.atomically {
        delegate.save(guard.withoutDeletedCategories(value, strict = true))
    }

    override suspend fun saveMany(value: List<BudgetEntity>): Unit = guard.atomically {
        delegate.saveMany(value.map { guard.withoutDeletedCategories(it, strict = false) })
    }
}
