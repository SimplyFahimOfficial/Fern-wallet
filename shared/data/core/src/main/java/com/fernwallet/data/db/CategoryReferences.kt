package com.fernwallet.data.db

import com.fernwallet.data.db.dao.read.CategoryDao
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.TransactionEntity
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

/** What a bulk budget write does with a budget that listed categories and has none left. */
enum class WhenNoCategoryIsLeft {
    /** Refuse the write ([DeletedCategoryException]): the user's edit of one budget. */
    REFUSE,

    /**
     * Keep the budget as it is, ids included: a restore or Undo must not fail, and must not make it a budget for every
     * category. The restore reports it ([BudgetCategoryLoss]). The ids stay, so the budget covers its categories again
     * if they come back (the same ids in a later restore), and nothing the file said is thrown away.
     */
    KEEP_AS_IS,
}

/**
 * A budget a restore or Undo wrote although some of the categories it lists are in no category of the wallet (a backup
 * written after an older version deleted a category and left its id in the budget, or edited by hand).
 * [noCategoryLeft]: none of its categories exists, so it counts no spending until the user chooses one.
 */
data class BudgetCategoryLoss(val budgetName: String, val noCategoryLeft: Boolean)

/**
 * Keeps writes from storing the id of a category that no longer exists. A screen or worker may hold a category it
 * loaded before it was deleted: saving that selection after [com.fernwallet.domain.category.DeleteCategoryUseCase]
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
     * saved empty (that means every category); [whenNoneLeft] says what happens instead.
     */
    suspend fun withoutDeletedCategories(budget: BudgetEntity, whenNoneLeft: WhenNoCategoryIsLeft): BudgetEntity {
        val tokens = BudgetCategoryIds.tokens(budget.categoryIdsSerialized)
        val listed = tokens.mapNotNull(BudgetCategoryIds::uuidOf)
        val live = if (listed.isEmpty()) emptySet() else liveIds(listed)
        val dead = listed.toSet() - live
        val kept = keptTokens(tokens, live)
        return when {
            dead.isEmpty() -> budget
            kept.isNotEmpty() -> budget.copy(categoryIdsSerialized = kept.joinToString(","))
            whenNoneLeft == WhenNoCategoryIsLeft.REFUSE -> throw DeletedCategoryException(dead)
            else -> budget
        }
    }

    /**
     * What a bulk write of [budgets] ([WhenNoCategoryIsLeft.KEEP_AS_IS]) changes or leaves orphaned: the budgets that
     * list a category that is not one. Read from the table, so call it in the transaction that writes them, after the
     * categories were saved. A budget that lists no category, or is deleted (never shown), is not affected.
     */
    suspend fun categoryLosses(budgets: List<BudgetEntity>): List<BudgetCategoryLoss> {
        val shown = budgets.filter { !it.isDeleted }
        val tokensOf = shown.associateWith { BudgetCategoryIds.tokens(it.categoryIdsSerialized) }
        val live = liveIds(tokensOf.values.flatten().mapNotNull(BudgetCategoryIds::uuidOf))
        return tokensOf.mapNotNull { (budget, tokens) ->
            if (tokens.mapNotNull(BudgetCategoryIds::uuidOf).all { it in live }) {
                null
            } else {
                BudgetCategoryLoss(budget.name.trim().ifEmpty { UNNAMED }, keptTokens(tokens, live).isEmpty())
            }
        }
    }

    // A token that isn't an id is not ours to judge: it stays.
    private fun keptTokens(tokens: List<String>, live: Set<UUID>): List<String> =
        tokens.filter { token -> BudgetCategoryIds.uuidOf(token).let { it == null || it in live } }

    private companion object {
        const val CHUNK = 500 // SQLite limits the number of query parameters
        const val UNNAMED = "-"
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
        delegate.save(guard.withoutDeletedCategories(value, WhenNoCategoryIsLeft.REFUSE))
    }

    override suspend fun saveMany(value: List<BudgetEntity>): Unit = guard.atomically {
        delegate.saveMany(value.map { guard.withoutDeletedCategories(it, WhenNoCategoryIsLeft.KEEP_AS_IS) })
    }
}
