package com.fernwallet.legacy.ui.component

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.base.Toaster
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.db.dao.read.InvalidTransactionCounts
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.transfer.OrphanTransferChoice
import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.legacy.utils.toSummary
import com.fernwallet.ui.R
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.ui.transfers.OrphanTransfersDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Asks what to do with transfers left pointing at an account that older versions deleted without
 * asking. Nothing changes until the user answers; "Later" postpones the automatic prompt until the
 * next app start, and the Settings notice ([showNotice]) stays until it's answered. The result offers
 * Undo, which puts back exactly the rows that were changed (never a whole-wallet copy).
 *
 * @param autoOpen open the question by itself unless the user postponed it (app start).
 * @param showNotice show the "data needs attention" row that opens it (Settings).
 */
@Composable
fun OrphanTransfersRecovery(
    autoOpen: Boolean,
    showNotice: Boolean,
    modifier: Modifier = Modifier,
) {
    val viewModel: OrphanTransfersRecoveryViewModel = viewModel()
    // Visible: re-check after relevant writes (not on every recomposition or visit).
    DisposableEffect(Unit) {
        viewModel.attach(autoOpen)
        onDispose { viewModel.detach() }
    }
    val invalid = viewModel.invalidTransactions
    if (showNotice && invalid != null) {
        AttentionNotice(
            title = stringResource(R.string.invalid_transactions_notice),
            lines = listOf(stringResource(R.string.invalid_transactions_notice_description)) + listOf(
                invalid.nonPositiveAmount to R.string.invalid_transactions_amount,
                invalid.missingDate to R.string.invalid_transactions_date,
                invalid.missingAccount to R.string.invalid_transactions_account,
                invalid.selfTransfer to R.string.invalid_transactions_self_transfer,
            ).filter { it.first > 0 }.map { (count, text) -> stringResource(text, count) },
            modifier = modifier,
        )
    }
    val orphans = viewModel.orphans ?: return

    if (showNotice) {
        AttentionNotice(
            title = stringResource(R.string.orphan_recovery_notice),
            lines = listOf(stringResource(R.string.orphan_recovery_notice_description)),
            modifier = modifier,
            onClick = viewModel::open,
        )
    }

    if (viewModel.dialogVisible) {
        val summary = orphans.toSummary()
        OrphanTransfersDialog(
            title = stringResource(R.string.orphan_recovery_title),
            message = stringResource(
                R.string.orphan_recovery_message,
                summary.settled + summary.planned + summary.stranded
            ),
            summary = summary,
            confirmText = stringResource(R.string.orphan_transfers_continue),
            dismissText = stringResource(R.string.orphan_recovery_later),
            onConfirm = viewModel::answer,
            onDismiss = viewModel::postpone,
        )
    }
}

/** A "data needs attention" row in Settings; tappable when [onClick] is given. */
@Composable
private fun AttentionNotice(
    title: String,
    lines: List<String>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            lines.forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@HiltViewModel
class OrphanTransfersRecoveryViewModel @Inject constructor(
    private val backupDataUseCase: BackupDataUseCase,
    private val undoController: NoticeController,
    private val toaster: Toaster,
    private val resourceProvider: ResourceProvider,
    dataObserver: DataObserver,
    private val transactionDao: TransactionDao,
) : ViewModel() {
    /** Null when there is nothing to fix. */
    var orphans: OrphanTransfers? by mutableStateOf(null)
        private set
    var dialogVisible by mutableStateOf(false)
        private set

    /** Stored transactions the app can't read; null when there are none (or the check failed). */
    var invalidTransactions: InvalidTransactionCounts? by mutableStateOf(null)
        private set

    // The check is a targeted query, run only when something that can change the answer was written.
    private var stale = true
    private var loading = false
    private var rerun = false
    private var autoOpenPending = false
    private var answering = false
    private var visible = 0

    init {
        viewModelScope.launch {
            dataObserver.writeEvents.filter { it.canChangeOrphans() }.collect {
                stale = true
                // A notice that is on screen refreshes itself; otherwise the next visit does.
                if (loading) rerun = true else if (visible > 0) load()
            }
        }
    }

    fun attach(autoOpen: Boolean) {
        visible++
        autoOpenPending = autoOpen
        // Nothing to load (the cached result is current): still honour the prompt, unless postponed.
        if (stale || loading) load() else openIfDue()
    }

    fun detach() {
        visible--
    }

    private fun load() {
        if (!stale || loading) return
        stale = false
        loading = true
        viewModelScope.launch {
            try {
                check()
            } finally {
                loading = false
                // A write that arrived during the check asks for another one (a failed check doesn't loop).
                if (rerun && visible > 0) {
                    rerun = false
                    load()
                }
            }
        }
    }

    private suspend fun check() {
        invalidTransactions = try {
            transactionDao.countInvalid().takeUnless { it.isEmpty }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Couldn't count unreadable transactions")
            null
        }
        val found = try {
            backupDataUseCase.findOrphanTransfers().takeUnless { it.isEmpty }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Couldn't check for transfers to deleted accounts")
            stale = true // retried on the next visit or write
            return
        }
        orphans = found
        if (found == null) dialogVisible = false // fixed elsewhere: don't leave a stale dialog to reappear
        openIfDue()
    }

    private fun openIfDue() {
        // Never from a check that finished after the screen left, or while a repair runs.
        val allowed = visible > 0 && !answering && !postponed()
        if (autoOpenPending && allowed && orphans != null) dialogVisible = true
        autoOpenPending = false
    }

    fun open() {
        if (!answering) dialogVisible = true
    }

    fun postpone() {
        dialogVisible = false
        postponedAt = elapsedRealtimeMs()
    }

    fun answer(keep: Boolean) {
        val expected = orphans ?: return
        if (answering) return // a repair is running; a second tap must not start another
        answering = true
        dialogVisible = false
        viewModelScope.launch {
            val repair = try {
                backupDataUseCase.resolveOrphanTransfers(
                    expected = expected,
                    choice = if (keep) OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS else OrphanTransferChoice.DELETE,
                    fallbackTitle = resourceProvider.getString(R.string.orphan_transfer_title),
                )
            } finally {
                answering = false
            }
            if (repair != null) {
                orphans = null
                undoController.show(text = R.string.orphan_recovery_done) {
                    val restored = backupDataUseCase.undoOrphanRepair(repair)
                    if (!restored) toaster.error(R.string.orphan_recovery_undo_failed)
                    reload()
                    restored
                }
            } else {
                // Stale preview or a failed write: nothing changed. Show what is there now.
                toaster.error(R.string.orphan_recovery_failed)
                reload()
            }
        }
    }

    private fun reload() {
        stale = true
        load()
    }

    internal companion object {
        // "Later" lasts until the app process ends or a day passes, whichever comes first.
        @Volatile
        var postponedAt: Long? = null

        /** Counts time the device sleeps too (unlike System.nanoTime); tests replace it. */
        @Volatile
        var elapsedRealtimeMs: () -> Long = ::systemElapsedRealtimeMs
        const val POSTPONE_MS = 24 * 60 * 60 * 1000L

        private fun systemElapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

        /** Puts the process-wide postponement and clock back (tests). */
        internal fun resetForTests() {
            postponedAt = null
            elapsedRealtimeMs = ::systemElapsedRealtimeMs
        }

        fun postponed(): Boolean = postponedAt?.let { elapsedRealtimeMs() - it < POSTPONE_MS } == true

        fun DataWriteEvent.canChangeOrphans(): Boolean = this is DataWriteEvent.TransactionsChanged ||
            this is DataWriteEvent.AccountChange
    }
}
