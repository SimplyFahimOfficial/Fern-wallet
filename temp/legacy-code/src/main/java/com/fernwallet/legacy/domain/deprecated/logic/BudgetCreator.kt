package com.fernwallet.legacy.domain.deprecated.logic

import com.fernwallet.base.Toaster
import com.fernwallet.data.db.DeletedCategoryException
import com.fernwallet.data.db.dao.read.BudgetDao
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.legacy.datamodel.Budget
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateBudgetData
import com.fernwallet.ui.R
import com.fernwallet.wallet.domain.pure.util.nextOrderNum
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import timber.log.Timber

class BudgetCreator @Inject constructor(
    private val budgetDao: BudgetDao,
    private val budgetWriter: WriteBudgetDao,
    private val timeProvider: com.fernwallet.base.time.TimeProvider,
    private val toaster: Toaster,
) {
    suspend fun createBudget(
        data: CreateBudgetData,
        onRefreshUI: suspend (Budget) -> Unit
    ) {
        val name = data.name
        if (name.isBlank()) return
        if (data.amount <= 0) return

        try {
            val newBudget = ioThread {
                val budget = Budget(
                    name = name.trim(),
                    amount = data.amount,
                    categoryIdsSerialized = data.categoryIdsSerialized,
                    accountIdsSerialized = data.accountIdsSerialized,
                    orderId = budgetDao.findMaxOrderNum().nextOrderNum(),
                    period = data.period,
                    // its history starts here
                    createdAt = timeProvider.utcNow(),
                    isSynced = false
                )

                budgetWriter.save(budget.toEntity())
                budget
            }

            onRefreshUI(newBudget)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DeletedCategoryException) {
            categoryDeleted(onRefreshUI = {}) // nothing was created, so there is nothing new to show
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    suspend fun editBudget(
        updatedBudget: Budget,
        onRefreshUI: suspend (Budget) -> Unit
    ) {
        if (updatedBudget.name.isBlank()) return
        if (updatedBudget.amount <= 0.0) return

        try {
            ioThread {
                budgetWriter.save(
                    updatedBudget.toEntity().copy(
                        isSynced = false
                    )
                )
            }

            onRefreshUI(updatedBudget)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DeletedCategoryException) {
            categoryDeleted(onRefreshUI = { onRefreshUI(updatedBudget) })
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    /** Nothing was saved: the budget's categories were deleted since it was opened. Say so, and show what is there. */
    private suspend fun categoryDeleted(onRefreshUI: suspend () -> Unit) {
        toaster.show(R.string.budget_category_deleted)
        onRefreshUI()
    }

    suspend fun deleteBudget(
        budget: Budget,
        onRefreshUI: suspend () -> Unit
    ) {
        try {
            ioThread {
                budgetWriter.deleteById(budget.id)
            }

            onRefreshUI()
        } catch (e: Exception) {
            Timber.e(e)
        }
    }
}
