package com.ivy.legacy.utils

import com.ivy.data.transfer.OrphanTransfers
import com.ivy.ui.transfers.OrphanTransfersSummary
import kotlinx.collections.immutable.toImmutableList

/** What [com.ivy.ui.transfers.OrphanTransfersDialog] shows, with amounts in each account's currency format. */
fun OrphanTransfers.toSummary(): OrphanTransfersSummary = OrphanTransfersSummary(
    settled = settled,
    planned = planned,
    balanceChangesIfDeleted = balanceChangesIfDeleted.map {
        val sign = if (it.amount.signum() > 0) "+" else "-"
        "${it.accountName}: $sign${it.amount.abs().toDouble().format(it.currency)} ${it.currency}"
    }.toImmutableList(),
)
