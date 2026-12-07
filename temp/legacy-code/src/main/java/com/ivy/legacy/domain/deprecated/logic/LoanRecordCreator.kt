package com.ivy.wallet.domain.deprecated.logic

import com.ivy.legacy.LogoutLogic
import com.ivy.data.db.dao.write.WriteLoanRecordDao
import com.ivy.legacy.datamodel.LoanRecord
import com.ivy.legacy.utils.ioThread
import com.ivy.wallet.domain.deprecated.logic.model.CreateLoanRecordData
import java.util.UUID
import javax.inject.Inject

class LoanRecordCreator @Inject constructor(
    private val loanRecordWriter: WriteLoanRecordDao,
    private val logoutLogic: LogoutLogic,
) {
    suspend fun create(
        loanId: UUID,
        data: CreateLoanRecordData,
        onRefreshUI: suspend (LoanRecord) -> Unit
    ): UUID? {
        val note = data.note
        if (data.amount <= 0) return null

        // Writes requested before "Delete all data" ran are dropped: they'd restore erased data.
        val since = LogoutLogic.wipeCount.get()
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
            e.printStackTrace()
        }
        return null
    }

    suspend fun edit(
        updatedItem: LoanRecord,
        onRefreshUI: suspend (LoanRecord) -> Unit
    ) {
        if (updatedItem.amount <= 0.0) return

        val since = LogoutLogic.wipeCount.get()
        try {
            val saved = ioThread {
                logoutLogic.unlessWiping(since) {
                    loanRecordWriter.save(updatedItem.toEntity().copy(isSynced = false))
                }
            }

            if (saved != null) onRefreshUI(updatedItem)
        } catch (e: Exception) {
            e.printStackTrace()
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
            e.printStackTrace()
        }
    }
}
