package com.fernwallet.domain.category

import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.BudgetCategoryIds
import com.fernwallet.data.db.CategoryReferenceGuard
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.BudgetDao
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.repository.CategoryRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Deletes a category in one database transaction, so nothing is left pointing at it:
 * - its transactions and planned payments become uncategorised ("Unspecified"). Left with the dead id, they counted
 *   in totals but in no category of the pie chart or reports, and new occurrences of a planned payment kept it;
 * - budgets stop listing it. A budget that listed only this category is deleted: with an empty list it would count
 *   every category, a different budget from the one the user made.
 *
 * If anything fails, or the caller is cancelled, nothing is changed and the error is thrown.
 */
class DeleteCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val transactionWriter: WriteTransactionDao,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val budgetDao: BudgetDao,
    private val budgetWriter: WriteBudgetDao,
    private val categoryReferences: CategoryReferenceGuard,
    private val transactionRunner: DbTransactionRunner,
    private val dataObserver: DataObserver,
) {
    suspend fun delete(id: CategoryId) {
        var committed = false
        try {
            transactionRunner.run {
                transactionWriter.clearCategory(id.value)
                plannedPaymentRuleWriter.clearCategory(id.value)
                budgetDao.findAll().forEach { budget -> removeCategory(budget, id) }
                categoryRepository.deleteById(id)
            }
            committed = true
        } finally {
            // Also on cancellation: the repository's memo forgot the category, and the rollback brought it back.
            if (!committed) withContext(NonCancellable) { dataObserver.post(DataWriteEvent.AllDataChange) }
        }
        // Committed: the screens must hear of it even if the caller is cancelled now.
        withContext(NonCancellable) { dataObserver.post(DataWriteEvent.TransactionsChanged) }
    }

    private suspend fun removeCategory(budget: BudgetEntity, id: CategoryId) {
        val listed = BudgetCategoryIds.tokens(budget.categoryIdsSerialized)
        if (listed.none { BudgetCategoryIds.uuidOf(it) == id.value }) return
        // What still exists, read now: the category being deleted is still a row here, and one deleted earlier
        // must not be written back (the budget writer refuses that, which would make this deletion fail).
        val live = categoryReferences.liveIds(listed.mapNotNull(BudgetCategoryIds::uuidOf)) - id.value
        val kept = listed.filter { token -> BudgetCategoryIds.uuidOf(token).let { it == null || it in live } }
        if (kept.isEmpty()) {
            budgetWriter.deleteById(budget.id)
        } else {
            budgetWriter.save(budget.copy(categoryIdsSerialized = kept.joinToString(",")))
        }
    }
}
