package com.fernwallet.ui.transfers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fernwallet.ui.R
import kotlinx.collections.immutable.ImmutableList

/** What the transfer question shows. Amounts are already formatted in each account's currency. */
@Immutable
data class OrphanTransfersSummary(
    /** Settled transfers with an account to keep them on: the only ones the answer decides. */
    val settled: Int,
    val planned: Int,
    /** Transfers with no account left at all. */
    val stranded: Int,
    /** E.g. "Savings: +1,200.00 USD", one per account whose balance deleting would change. */
    val balanceChangesIfDeleted: ImmutableList<String>,
)

/**
 * Asks what happens to transfers that lose their other account: keep them on the remaining accounts
 * or delete them. Neither answer is preselected and [confirmText] stays disabled until one is
 * chosen. When nothing can be kept (only planned or stranded transfers) there is no choice to make,
 * but the removal still needs [confirmText]. Dismissing calls [onDismiss], which must change nothing.
 */
@Composable
fun OrphanTransfersDialog(
    title: String,
    message: String,
    summary: OrphanTransfersSummary,
    confirmText: String,
    dismissText: String,
    onConfirm: (keep: Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val needsChoice = summary.settled > 0
    var keep by rememberSaveable { mutableStateOf(if (needsChoice) null else false) }
    val deleteBody = if (summary.balanceChangesIfDeleted.isEmpty()) {
        stringResource(R.string.orphan_transfers_delete_body_no_change)
    } else {
        listOf(stringResource(R.string.orphan_transfers_delete_body))
            .plus(summary.balanceChangesIfDeleted)
            .joinToString("\n")
    }
    FernAlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(message)
                if (needsChoice) {
                    Choice(
                        selected = keep == true,
                        title = stringResource(R.string.orphan_transfers_keep),
                        body = stringResource(R.string.orphan_transfers_keep_body),
                        onSelect = { keep = true },
                    )
                    Choice(
                        selected = keep == false,
                        title = stringResource(R.string.orphan_transfers_delete),
                        body = deleteBody,
                        onSelect = { keep = false },
                    )
                }
                if (summary.planned > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.orphan_transfers_planned,
                            summary.planned,
                            summary.planned,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (summary.stranded > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.orphan_transfers_stranded,
                            summary.stranded,
                            summary.stranded,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = keep != null, onClick = { keep?.let(onConfirm) }) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText) }
        },
    )
}

@Composable
private fun Choice(
    selected: Boolean,
    title: String,
    body: String,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
