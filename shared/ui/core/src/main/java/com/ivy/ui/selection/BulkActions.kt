package com.ivy.ui.selection

import com.ivy.base.Toaster
import com.ivy.base.resource.ResourceProvider
import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.db.dao.read.ExchangeRatesDao
import com.ivy.data.db.dao.read.SettingsDao
import com.ivy.domain.bulk.BulkChange
import com.ivy.domain.bulk.BulkSkip
import com.ivy.domain.bulk.BulkTransactionEditor
import com.ivy.domain.insights.RateTable
import com.ivy.ui.R
import com.ivy.ui.undo.UndoController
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
    private val undoController: UndoController,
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
     * [DataWriteEvent.TransactionsChanged] posted afterwards. Undo is not offered (or run) once all data was
     * replaced or erased since the change, because it would put rows back into another wallet.
     */
    suspend fun run(ids: Set<UUID>, change: BulkChange) {
        val generation = dataObserver.allDataChangeGeneration
        val epoch = undoController.epoch
        val outcome = withContext(NonCancellable) {
            val outcome = editor.apply(ids, change)
            val undo = outcome.undo
            if (undo != null && dataObserver.allDataChangeGeneration == generation) {
                undoController.showSince(epoch, undoText(change)) {
                    if (dataObserver.allDataChangeGeneration != generation) {
                        toaster.show(resources.getString(R.string.bulk_undo_conflicts, outcome.changed))
                        return@showSince
                    }
                    val result = undo.undo()
                    dataObserver.post(DataWriteEvent.TransactionsChanged)
                    if (result.conflicts > 0) {
                        toaster.show(resources.getString(R.string.bulk_undo_conflicts, result.conflicts))
                    }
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
