package com.ivy.legacy.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.ivy.base.Toaster
import com.ivy.base.resource.ResourceProvider
import com.ivy.data.DataObserver
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.transfer.OrphanTransferChoice
import com.ivy.data.transfer.OrphanTransfers
import com.ivy.legacy.utils.toSummary
import com.ivy.ui.R
import com.ivy.ui.transfers.OrphanTransfersDialog
import com.ivy.ui.undo.UndoController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
    LaunchedEffect(Unit) { viewModel.load(autoOpen) }
    val orphans = viewModel.orphans ?: return

    if (showNotice) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clickable(role = Role.Button, onClick = viewModel::open),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.errorContainer,
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.orphan_recovery_notice),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = stringResource(R.string.orphan_recovery_notice_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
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

@HiltViewModel
class OrphanTransfersRecoveryViewModel @Inject constructor(
    private val backupDataUseCase: BackupDataUseCase,
    private val undoController: UndoController,
    private val toaster: Toaster,
    private val resourceProvider: ResourceProvider,
    dataObserver: DataObserver,
) : ViewModel() {
    /** Null when there is nothing to fix. */
    var orphans: OrphanTransfers? by mutableStateOf(null)
        private set
    var dialogVisible by mutableStateOf(false)
        private set

    // The check is a cheap query, but it still runs only after a write, not on every visit.
    private var stale = true

    init {
        viewModelScope.launch { dataObserver.writeEvents.collect { stale = true } }
    }

    fun load(autoOpen: Boolean) {
        if (!stale) return
        stale = false
        viewModelScope.launch {
            val found = try {
                backupDataUseCase.findOrphanTransfers().takeUnless { it.isEmpty }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Couldn't check for transfers to deleted accounts")
                stale = true
                return@launch
            }
            orphans = found
            if (autoOpen && found != null && !postponedThisRun) dialogVisible = true
        }
    }

    fun open() {
        dialogVisible = true
    }

    fun postpone() {
        dialogVisible = false
        postponedThisRun = true
    }

    fun answer(keep: Boolean) {
        val expected = orphans ?: return
        dialogVisible = false
        viewModelScope.launch {
            val repair = backupDataUseCase.resolveOrphanTransfers(
                expected = expected,
                choice = if (keep) OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS else OrphanTransferChoice.DELETE,
                fallbackTitle = resourceProvider.getString(R.string.orphan_transfer_title),
            )
            if (repair != null) {
                orphans = null
                undoController.show(text = R.string.orphan_recovery_done) {
                    if (!backupDataUseCase.undoOrphanRepair(repair)) toaster.show(R.string.orphan_recovery_undo_failed)
                    reload()
                }
            } else {
                // Stale preview or a failed write: nothing changed. Show what is there now.
                toaster.show(R.string.orphan_recovery_failed)
                reload()
            }
        }
    }

    private fun reload() {
        stale = true
        load(autoOpen = false)
    }

    private companion object {
        // "Later" lasts until the app process ends, so the prompt comes back on a later start.
        @Volatile
        var postponedThisRun = false
    }
}
