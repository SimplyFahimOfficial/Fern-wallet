package com.fernwallet.domain.account

import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.PlannedPaymentRuleDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteTagAssociationDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.data.transfer.resolve
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/** What deleting an ordinary account removes. Shown before asking, and checked again when deleting. */
data class AccountDeletionPreview(
    val account: AccountId,
    /**
     * Rows that go with the account: its own transactions and transfers that have no other account
     * left, not counting [transfers].
     */
    val transactions: Int,
    val plannedPaymentRules: Int,
    /** Transfers with accounts that stay; the user decides what happens to them. */
    val transfers: OrphanTransfers,
)

/**
 * Deletes an ordinary (non-card) account in one database transaction: its transactions and their tags,
 * its planned payments, and what the user chose for its transfers with other accounts, so no transfer
 * is left pointing at an account that doesn't exist. Its image files are deleted only after the
 * transaction committed. Credit cards use [com.fernwallet.domain.creditcard.DeleteCreditCardUseCase].
 */
class DeleteAccountUseCase @Inject constructor(
    private val accountDao: AccountDao,
    private val settingsDao: SettingsDao,
    private val transactionDao: TransactionDao,
    private val transactionWriter: WriteTransactionDao,
    private val tagAssociationWriter: WriteTagAssociationDao,
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val accountRepository: AccountRepository,
    private val transactionRunner: DbTransactionRunner,
    private val dataObserver: DataObserver,
) {
    suspend fun preview(accountId: AccountId): AccountDeletionPreview = transactionRunner.run { load(accountId).first }

    /**
     * Deletes the account exactly as [preview] describes. Returns false, changing nothing, if the
     * data no longer matches [preview] (show a fresh one) or transfers need a [choice] and there is none.
     */
    suspend fun delete(
        preview: AccountDeletionPreview,
        choice: OrphanTransferChoice?,
        fallbackTitle: String?,
    ): Boolean {
        val deleteMedia = try {
            transactionRunner.run { deleteInTransaction(preview, choice, fallbackTitle) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The account repository's memo already forgot the account; the rollback brought it back.
            dataObserver.post(DataWriteEvent.AllDataChange)
            throw e
        }
        deleteMedia?.invoke() ?: return false
        // Kept transfers are now other accounts' income and expenses: Home and open lists reload.
        dataObserver.post(DataWriteEvent.TransactionsChanged)
        return true
    }

    private suspend fun deleteInTransaction(
        preview: AccountDeletionPreview,
        choice: OrphanTransferChoice?,
        fallbackTitle: String?,
    ): (suspend () -> Unit)? {
        val (current, rows) = load(preview.account)
        if (current != preview || preview.transfers.transfers.isNotEmpty() && choice == null) return null
        // Without transfers to ask about, only stranded rows (no account left) remain: removed either way.
        val resolution = preview.transfers.resolve(choice ?: OrphanTransferChoice.DELETE, fallbackTitle)
        val kept = resolution.save.mapTo(mutableSetOf()) { it.id }
        // Before deleteAllByAccountId: kept transfers out of this account now belong to the other one.
        transactionWriter.saveMany(resolution.save)
        (resolution.delete + rows.map { it.id }).distinct().filter { it !in kept }.forEach {
            transactionWriter.deleteById(it)
            tagAssociationWriter.deleteAssociationsByAssociateId(it)
        }
        transactionWriter.deleteAllByAccountId(preview.account.value)
        plannedPaymentRuleWriter.deletedByAccountId(preview.account.value)
        return accountRepository.deleteByIdDeferringMedia(preview.account)
    }

    // The preview and the rows it was built from: the account's own rows and transfers into it.
    private suspend fun load(accountId: AccountId): Pair<AccountDeletionPreview, List<TransactionEntity>> {
        val id = accountId.value
        val rows = transactionDao.findAllByAccount(id) +
            transactionDao.findAllTransfersToAccount(id).filter { it.accountId != id }
        val transfers = OrphanTransfers.find(
            transactions = rows,
            deleting = setOf(id),
            accounts = accountDao.findAll(),
            baseCurrency = settingsDao.findFirstOrNull()?.currency.orEmpty(),
        )
        val transferIds = transfers.transfers.mapTo(mutableSetOf()) { it.id }
        val preview = AccountDeletionPreview(
            account = accountId,
            transactions = rows.count { it.id !in transferIds },
            plannedPaymentRules = plannedPaymentRuleDao.findAll().count { it.accountId == id },
            transfers = transfers,
        )
        return preview to rows
    }
}
