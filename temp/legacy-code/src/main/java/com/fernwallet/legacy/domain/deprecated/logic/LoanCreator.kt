package com.fernwallet.wallet.domain.deprecated.logic

import com.fernwallet.legacy.LogoutLogic
import androidx.compose.ui.graphics.toArgb
import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.data.db.dao.write.WriteLoanDao
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateLoanData
import com.fernwallet.wallet.domain.pure.util.nextOrderNum
import java.util.UUID
import javax.inject.Inject
import timber.log.Timber

class LoanCreator @Inject constructor(
    private val dao: LoanDao,
    private val loanWriter: WriteLoanDao,
    private val logoutLogic: LogoutLogic,
) {
    @Suppress("ReturnCount") // guard clauses, as before
    suspend fun create(
        data: CreateLoanData,
        since: Int = LogoutLogic.wipeCount.get(), // taken when the user's action started
        onRefreshUI: suspend (Loan) -> Unit
    ): UUID? {
        val name = data.name
        if (name.isBlank()) return null
        if (data.amount <= 0) return null

        var loanId: UUID? = null

        // Writes requested before "Delete all data" ran are dropped: they'd restore erased data.
        try {
            val newItem = ioThread {
                val item = Loan(
                    name = name.trim(),
                    amount = data.amount,
                    type = data.type,
                    color = data.color.toArgb(),
                    icon = data.icon,
                    note = data.note,
                    orderNum = dao.findMaxOrderNum().nextOrderNum(),
                    isSynced = false,
                    accountId = data.account?.id,
                    dateTime = data.dateTime
                )
                logoutLogic.unlessWiping(since) {
                    loanWriter.save(item.toEntity())
                    loanId = item.id
                    item
                }
            }

            newItem?.let { onRefreshUI(it) }
        } catch (e: Exception) {
            Timber.e(e)
        }

        return loanId
    }

    suspend fun edit(
        updatedItem: Loan,
        since: Int = LogoutLogic.wipeCount.get(),
        onRefreshUI: suspend (Loan) -> Unit
    ) {
        if (updatedItem.name.isBlank()) return
        if (updatedItem.amount <= 0.0) return

        try {
            val saved = ioThread {
                logoutLogic.unlessWiping(since) {
                    loanWriter.save(updatedItem.toEntity().copy(isSynced = false))
                }
            }

            if (saved != null) onRefreshUI(updatedItem)
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    suspend fun delete(
        item: Loan,
        onRefreshUI: suspend () -> Unit
    ) {
        try {
            ioThread {
                loanWriter.deleteById(item.id)
            }

            onRefreshUI()
        } catch (e: Exception) {
            Timber.e(e)
        }
    }
}
