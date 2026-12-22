package com.fernwallet.ui.selection

import com.fernwallet.base.Toaster
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.domain.bulk.BulkSkip
import com.fernwallet.domain.bulk.BulkTransactionEditor
import com.fernwallet.domain.insights.RateTable
import com.fernwallet.ui.R
import com.fernwallet.ui.notice.NoticeController
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

/**
 * Runs a bulk change for a screen (NEW-06, INT-08): the change in one database transaction, one message saying what
 * happened and what was left alone, one Undo, and a nudge to every list to reload. No screen repeats this.
 */
class BulkActions @Inject constructor(
    private val editor: BulkTransactionEditor,
    private val undoController: NoticeController,
    private val dataObserver: DataObserver,
    private val resources: ResourceProvider,
    private val toaster: Toaster,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val settingsDao: SettingsDao,
) {
    /** The rates the selection's total needs. */
    suspend fun rates(): RateTable {
        val base = settingsDao.findFirstOrNull()?.currency ?: "USD"
        return RateTable(
            base,
            exchangeRatesDao.findAllRates().filter { it.baseCurrency.equals(base, ignoreCase = true) }
                .associate { it.currency to it.rate },
        )
    }

    /**
     * The change and its Undo are registered together and cannot be cancelled half-way: leaving the screen or
     * a cancelled reload must not lose the Undo of a change that is already committed. Lists reload from the
     * [DataWriteEvent.TransactionsChanged] posted afterwards. Undo is not offered once the wallet was replaced
     * or erased since the change, and the Undo itself checks that inside its own database transaction
     * ([BulkTransactionEditor.apply]), because it would put rows back into another wallet.
     */
    suspend fun run(ids: Set<UUID>, change: BulkChange) {
        val generation = dataObserver.walletReplacements
        val epoch = undoController.epoch
        val stillValid = { dataObserver.walletReplacements == generation }
        val outcome = withContext(NonCancellable) {
            val outcome = editor.apply(ids, change, stillValid)
            val undo = outcome.undo
            if (undo != null && stillValid()) {
                undoController.showSince(epoch, undoText(change)) {
                    val result = undo.undo()
                    dataObserver.post(DataWriteEvent.TransactionsChanged)
                    if (result.conflicts > 0) {
                        toaster.show(resources.getString(R.string.bulk_undo_conflicts, result.conflicts))
                    }
                    // Only a full restoration is "Undone"; with conflicts the message above is the answer.
                    result.conflicts == 0
                }
            }
            dataObserver.post(DataWriteEvent.TransactionsChanged)
            outcome
        }
        toaster.show(message(outcome.changed, outcome.unchanged, outcome.skipped))
    }

    private fun message(changed: Int, unchanged: Int, skipped: Map<BulkSkip, Int>): String {
        val head = if (changed > 0) {
            resources.getString(R.string.bulk_changed, changed)
        } else {
            resources.getString(R.string.bulk_nothing_changed)
        }
        val left = buildList {
            if (unchanged > 0) add(resources.getString(R.string.bulk_skip_unchanged, unchanged))
            skipped.forEach { (reason, count) -> add(resources.getString(skipText(reason), count)) }
        }
        if (left.isEmpty()) return head
        return head + " " + resources.getString(R.string.bulk_left_alone, left.joinToString(", "))
    }

    private fun skipText(reason: BulkSkip): Int = when (reason) {
        BulkSkip.Planned -> R.string.bulk_skip_planned
        BulkSkip.Transfer -> R.string.bulk_skip_transfer
        BulkSkip.LoanLinked -> R.string.bulk_skip_loan
        BulkSkip.CreditCard -> R.string.bulk_skip_card
        BulkSkip.OtherCurrency -> R.string.bulk_skip_currency
        BulkSkip.Missing -> R.string.bulk_skip_missing
    }

    private fun undoText(change: BulkChange): Int = when (change) {
        is BulkChange.SetCategory -> R.string.bulk_undo_category
        is BulkChange.MoveToAccount -> R.string.bulk_undo_account
        is BulkChange.ChangeTags -> R.string.bulk_undo_tags
        BulkChange.Delete -> R.string.bulk_undo_delete
    }
}
