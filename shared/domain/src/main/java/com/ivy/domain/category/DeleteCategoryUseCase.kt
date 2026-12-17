package com.ivy.domain.category

import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.DbTransactionRunner
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.model.CategoryId
import com.ivy.data.repository.CategoryRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * Deletes a category in one database transaction. Its transactions and planned payments become uncategorised
 * ("Unspecified"): left pointing at a category that no longer exists, they counted in totals but in no category
 * of the pie chart or reports, and new occurrences of a planned payment kept the dead id.
 */
class DeleteCategoryUseCase @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val transactionWriter: WriteTransactionDao,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val transactionRunner: DbTransactionRunner,
    private val dataObserver: DataObserver,
) {
    suspend fun delete(id: CategoryId) {
        try {
            transactionRunner.run {
                transactionWriter.clearCategory(id.value)
                plannedPaymentRuleWriter.clearCategory(id.value)
                categoryRepository.deleteById(id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The repository's memo already forgot the category; the rollback brought it back.
            dataObserver.post(DataWriteEvent.AllDataChange)
            throw e
        }
        dataObserver.post(DataWriteEvent.TransactionsChanged)
    }
}
