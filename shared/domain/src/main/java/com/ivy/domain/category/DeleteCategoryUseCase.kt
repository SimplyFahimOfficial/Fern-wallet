package com.ivy.domain.category

import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.DbTransactionRunner
import com.ivy.data.db.dao.read.BudgetDao
import com.ivy.data.db.dao.write.WriteBudgetDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.entity.BudgetEntity
import com.ivy.data.model.CategoryId
import com.ivy.data.repository.CategoryRepository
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
        val listed = budget.categoryIdsSerialized?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: return
        val kept = listed.filterNot { it.equals(id.value.toString(), ignoreCase = true) }
        when {
            kept.size == listed.size -> Unit
            kept.isEmpty() -> budgetWriter.deleteById(budget.id)
            else -> budgetWriter.save(budget.copy(categoryIdsSerialized = kept.joinToString(",")))
        }
    }
}
