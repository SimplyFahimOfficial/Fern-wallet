package com.fernwallet.legacy.utils

import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.ui.transfers.OrphanTransfersSummary
import com.fernwallet.wallet.domain.data.FernCurrency
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.text.DecimalFormat

/** What [com.fernwallet.ui.transfers.OrphanTransfersDialog] shows, with amounts in each account's currency format. */
fun OrphanTransfers.toSummary(): OrphanTransfersSummary = OrphanTransfersSummary(
    settled = settled,
    planned = planned,
    stranded = stranded.size,
    balanceChangesIfDeleted = balanceChangesIfDeleted.map {
        val sign = if (it.amount.signum() > 0) "+" else "-"
        "${it.accountName}: $sign${it.amount.abs().formatMoney(it.currency)} ${it.currency}"
    }.toImmutableList(),
)

// Formats the BigDecimal itself (no Double), with the same patterns as Double.format(currency).
private fun BigDecimal.formatMoney(currency: String): String =
    DecimalFormat(if (FernCurrency.fromCode(currency)?.isCrypto == true) "#,##0.#########" else "#,##0.00").format(this)
