package com.ivy.data.transfer

import com.ivy.base.model.TransactionType
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.model.AccountId
import java.math.BigDecimal
import java.util.UUID

/** What to do with transfers whose other account is deleted or missing. The user picks; there is no default. */
enum class OrphanTransferChoice {
    /**
     * Each transfer becomes the remaining account's expense (money that left it) or income (money that
     * came in), with the same id, date, amount, category, notes and tags. Every balance stays the same.
     */
    KEEP_ON_OTHER_ACCOUNTS,

    /** The transfers are removed from both sides, so the remaining accounts' balances change. */
    DELETE,
}

/** How much an account that stays moves under [OrphanTransferChoice.DELETE], in its own currency. */
data class BalanceChange(
    val account: AccountId,
    val accountName: String,
    val currency: String,
    val amount: BigDecimal,
)

/** The rows to write and the ids to delete for one [OrphanTransferChoice]. */
data class OrphanTransferResolution(
    val save: List<TransactionEntity>,
    val delete: List<UUID>,
)

/**
 * Transfers that lose one of their two accounts while the other one stays. [transfers] are the exact
 * rows, so comparing a freshly found [OrphanTransfers] with the one the user was shown tells whether
 * that preview is still true.
 *
 * Planned (unpaid) transfers can't happen any more, so both answers remove them; they don't change a
 * balance. Settled ones follow the user's answer. "Keep" is the rule credit-card deletion uses
 * (`DeleteCreditCardUseCase.preservedSides`), applied to rows instead of models so it also works when
 * the other account no longer exists and the row can't be mapped.
 */
data class OrphanTransfers(
    val transfers: List<TransactionEntity>,
    val goneAccountIds: Set<UUID>,
    /** One entry per remaining account whose balance [OrphanTransferChoice.DELETE] would change. */
    val balanceChangesIfDeleted: List<BalanceChange>,
) {
    val isEmpty: Boolean get() = transfers.isEmpty()
    val settled: Int get() = transfers.count { it.dateTime != null }
    val planned: Int get() = transfers.size - settled

    companion object {
        /**
         * The transfers in [transactions] with exactly one account in [goneAccountIds] (a missing
         * destination counts as gone) whose other account is in [accounts]. Transfers that keep no
         * account are left out: they go with the deleted account, or an import refuses them.
         */
        fun find(
            transactions: List<TransactionEntity>,
            goneAccountIds: Set<UUID>,
            accounts: List<AccountEntity>,
            baseCurrency: String,
        ): OrphanTransfers {
            val byId = accounts.associateBy { it.id }
            // Each orphan with the account that stays.
            val orphans = transactions.mapNotNull { trn ->
                if (trn.isDeleted || trn.type != TransactionType.TRANSFER) return@mapNotNull null
                val sourceGone = trn.accountId in goneAccountIds
                val destinationGone = trn.toAccountId == null || trn.toAccountId in goneAccountIds
                val remaining = if (sourceGone) trn.toAccountId else trn.accountId
                remaining?.takeIf { sourceGone != destinationGone && it in byId }?.let { trn to it }
            }.sortedBy { (trn, _) -> trn.id }

            val changes = orphans.filter { (trn, _) -> trn.dateTime != null }
                .groupBy(keySelector = { it.second }, valueTransform = { it.first })
                .mapNotNull { (accountId, rows) ->
                    // Deleting money that left the account adds it back; deleting money that came in removes it.
                    val change = rows.sumOf { trn ->
                        if (trn.accountId == accountId) {
                            trn.amount.toBigDecimal()
                        } else {
                            trn.receivedAmount().toBigDecimal().negate()
                        }
                    }
                    val entity = byId.getValue(accountId)
                    BalanceChange(AccountId(accountId), entity.name, entity.currency ?: baseCurrency, change)
                        .takeIf { change.signum() != 0 }
                }
                .sortedBy { it.accountName }
            return OrphanTransfers(orphans.map { it.first }, goneAccountIds, changes)
        }
    }
}

/** The rows to write and the ids to delete for [choice]. */
fun OrphanTransfers.resolve(choice: OrphanTransferChoice, fallbackTitle: String?): OrphanTransferResolution {
    val (settledRows, plannedRows) = transfers.partition { it.dateTime != null }
    return when (choice) {
        OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS -> OrphanTransferResolution(
            save = settledRows.map { it.keptSide(goneAccountIds, fallbackTitle) },
            delete = plannedRows.map { it.id },
        )
        OrphanTransferChoice.DELETE -> OrphanTransferResolution(
            save = emptyList(),
            delete = transfers.map { it.id },
        )
    }
}

private fun TransactionEntity.keptSide(goneAccountIds: Set<UUID>, fallbackTitle: String?): TransactionEntity {
    val title = title?.takeIf { it.isNotBlank() } ?: fallbackTitle
    val receiver = toAccountId
    return if (receiver == null || accountId !in goneAccountIds) {
        copy(type = TransactionType.EXPENSE, toAccountId = null, toAmount = null, title = title)
    } else {
        copy(
            accountId = receiver,
            type = TransactionType.INCOME,
            amount = receivedAmount(),
            toAccountId = null,
            toAmount = null,
            title = title,
        )
    }
}

// Same fallback as the transaction mapper: no valid toAmount means the source amount.
private fun TransactionEntity.receivedAmount(): Double = toAmount?.takeIf { it > 0.0 && it.isFinite() } ?: amount
