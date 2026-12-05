package com.ivy.domain.account

import com.ivy.data.db.DbTransactionRunner
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.read.PlannedPaymentRuleDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.db.dao.write.WritePlannedPaymentRuleDao
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.model.AccountId
import com.ivy.data.repository.AccountRepository
import com.ivy.data.transfer.OrphanTransferChoice
import com.ivy.data.transfer.OrphanTransfers
import com.ivy.data.transfer.resolve
import javax.inject.Inject

/** What deleting an ordinary account removes. Shown before asking, and checked again when deleting. */
data class AccountDeletionPreview(
    val account: AccountId,
    /** The account's own transactions that go with it, not counting [transfers]. */
    val transactions: Int,
    val plannedPaymentRules: Int,
    /** Transfers with accounts that stay; the user decides what happens to them. */
    val transfers: OrphanTransfers,
)

/**
 * Deletes an ordinary (non-card) account in one database transaction: its transactions, its planned
 * payments, and what the user chose for its transfers with other accounts, so no transfer is left
 * pointing at an account that doesn't exist. Credit cards use [com.ivy.domain.creditcard.DeleteCreditCardUseCase].
 */
class DeleteAccountUseCase @Inject constructor(
    private val accountDao: AccountDao,
    private val settingsDao: SettingsDao,
    private val transactionDao: TransactionDao,
    private val transactionWriter: WriteTransactionDao,
    private val plannedPaymentRuleDao: PlannedPaymentRuleDao,
    private val plannedPaymentRuleWriter: WritePlannedPaymentRuleDao,
    private val accountRepository: AccountRepository,
    private val transactionRunner: DbTransactionRunner,
) {
    suspend fun preview(accountId: AccountId): AccountDeletionPreview = transactionRunner.run { load(accountId) }

    /**
     * Deletes the account exactly as [preview] describes. Returns false, changing nothing, if the
     * data no longer matches [preview] (show a fresh one) or transfers need a [choice] and there is none.
     */
    suspend fun delete(
        preview: AccountDeletionPreview,
        choice: OrphanTransferChoice?,
        fallbackTitle: String?,
    ): Boolean = transactionRunner.run {
        if (load(preview.account) != preview) return@run false
        if (!preview.transfers.isEmpty) {
            val resolution = preview.transfers.resolve(choice ?: return@run false, fallbackTitle)
            // Before deleteAllByAccountId: kept transfers out of this account now belong to the other one.
            transactionWriter.saveMany(resolution.save)
            resolution.delete.forEach { transactionWriter.deleteById(it) }
        }
        transactionWriter.deleteAllByAccountId(preview.account.value)
        plannedPaymentRuleWriter.deletedByAccountId(preview.account.value)
        accountRepository.deleteById(preview.account)
        true
    }

    private suspend fun load(accountId: AccountId): AccountDeletionPreview {
        val id = accountId.value
        val own = transactionDao.findAllByAccount(id)
        val incoming = transactionDao.findAllTransfersToAccount(id).filter { it.accountId != id }
        val transfers = OrphanTransfers.find(
            transactions = own + incoming,
            goneAccountIds = setOf(id),
            accounts = accountDao.findAll(),
            baseCurrency = settingsDao.findFirstOrNull()?.currency.orEmpty(),
        )
        val transferIds = transfers.transfers.mapTo(mutableSetOf()) { it.id }
        return AccountDeletionPreview(
            account = accountId,
            transactions = own.count { it.id !in transferIds },
            plannedPaymentRules = plannedPaymentRuleDao.findAll().count { it.accountId == id },
            transfers = transfers,
        )
    }
}
