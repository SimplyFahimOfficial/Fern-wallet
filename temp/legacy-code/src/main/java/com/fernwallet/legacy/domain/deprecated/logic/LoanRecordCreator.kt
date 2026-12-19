package com.fernwallet.wallet.domain.deprecated.logic

import com.fernwallet.legacy.LogoutLogic
import com.fernwallet.data.db.dao.write.WriteLoanRecordDao
import com.fernwallet.legacy.datamodel.LoanRecord
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateLoanRecordData
import java.util.UUID
import javax.inject.Inject
import timber.log.Timber

class LoanRecordCreator @Inject constructor(
    private val loanRecordWriter: WriteLoanRecordDao,
    private val logoutLogic: LogoutLogic,
) {
    @Suppress("ReturnCount") // guard clauses, as before
    suspend fun create(
        loanId: UUID,
        data: CreateLoanRecordData,
        since: Int = LogoutLogic.wipeCount.get(), // taken when the user's action started
        onRefreshUI: suspend (LoanRecord) -> Unit
    ): UUID? {
        val note = data.note
        if (data.amount <= 0) return null

        // Writes requested before "Delete all data" ran are dropped: they'd restore erased data.
        try {
            val newItem: LoanRecord? = ioThread {
                val item = LoanRecord(
                    loanId = loanId,
                    note = note?.trim(),
                    amount = data.amount,
                    dateTime = data.dateTime,
                    isSynced = false,
                    interest = data.interest,
                    accountId = data.account?.id,
                    convertedAmount = data.convertedAmount,
                    loanRecordType = data.loanRecordType
                )

                logoutLogic.unlessWiping(since) {
                    loanRecordWriter.save(item.toEntity())
                    item
                }
            }

            newItem?.let { onRefreshUI(it) }
            return newItem?.id
        } catch (e: Exception) {
            Timber.e(e)
        }
        return null
    }

    suspend fun edit(
        updatedItem: LoanRecord,
        since: Int = LogoutLogic.wipeCount.get(),
        onRefreshUI: suspend (LoanRecord) -> Unit
    ) {
        if (updatedItem.amount <= 0.0) return

        try {
            val saved = ioThread {
                logoutLogic.unlessWiping(since) {
                    loanRecordWriter.save(updatedItem.toEntity().copy(isSynced = false))
                }
            }

            if (saved != null) onRefreshUI(updatedItem)
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    suspend fun delete(
        item: LoanRecord,
        onRefreshUI: suspend () -> Unit
    ) {
        try {
            ioThread {
                loanRecordWriter.deleteById(item.id)
            }

            onRefreshUI()
        } catch (e: Exception) {
            Timber.e(e)
        }
    }
}
