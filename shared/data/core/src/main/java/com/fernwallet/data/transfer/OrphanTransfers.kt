package com.fernwallet.data.transfer

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.AccountId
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
 * Transfers that point at an account that is gone (deleted, missing, or a null destination). The rows
 * are kept exactly, so comparing a freshly found [OrphanTransfers] with the one the user was shown
 * tells whether that preview is still true.
 *
 * - [transfers] still have one account that stays: settled ones follow the user's answer; planned
 *   (unpaid) ones can't happen any more and are removed under both answers.
 * - [stranded] have no account left at all, so there is nothing to keep them on: removed under both.
 *
 * "Keep" is the rule credit-card deletion uses (`DeleteCreditCardUseCase.preservedSides`), applied
 * to rows instead of models so it also works when the other account no longer exists.
 */
data class OrphanTransfers(
    val transfers: List<TransactionEntity>,
    val stranded: List<TransactionEntity>,
    val goneAccountIds: Set<UUID>,
    /** One entry per remaining account whose balance [OrphanTransferChoice.DELETE] would change. */
    val balanceChangesIfDeleted: List<BalanceChange>,
) {
    val isEmpty: Boolean get() = transfers.isEmpty() && stranded.isEmpty()

    /** Settled transfers with an account to keep them on: the only rows the answer changes. */
    val settled: Int get() = transfers.count { it.dateTime != null }
    val planned: Int get() = transfers.size - settled

    companion object {
        /**
         * The transfers in [transactions] with an endpoint that is gone: in [deleting], not among
         * [accounts], or a null destination.
         */
        fun find(
            transactions: List<TransactionEntity>,
            deleting: Set<UUID>,
            accounts: List<AccountEntity>,
            baseCurrency: String,
        ): OrphanTransfers {
            val byId = accounts.associateBy { it.id }.filterKeys { it !in deleting }
            val transfers = transactions.filter { !it.isDeleted && it.type == TransactionType.TRANSFER }
            val gone = transfers.flatMapTo(deleting.toMutableSet()) { listOfNotNull(it.accountId, it.toAccountId) }
                .filterTo(mutableSetOf()) { it !in byId }
            // Each orphan with the account that stays, or null when none does.
            val orphans = transfers.mapNotNull { trn ->
                val sourceGone = trn.accountId in gone
                val destination = trn.toAccountId?.takeIf { it !in gone }
                when {
                    !sourceGone && destination != null -> null
                    sourceGone -> trn to destination
                    else -> trn to trn.accountId
                }
            }.sortedBy { (trn, _) -> trn.id }
            val (kept, stranded) = orphans.partition { it.second != null }

            val changes = kept.filter { (trn, _) -> trn.dateTime != null }
                .groupBy(keySelector = { it.second!! }, valueTransform = { it.first })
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
            return OrphanTransfers(kept.map { it.first }, stranded.map { it.first }, gone, changes)
        }
    }
}

/** The rows to write and the ids to delete for [choice]. */
fun OrphanTransfers.resolve(choice: OrphanTransferChoice, fallbackTitle: String?): OrphanTransferResolution {
    val keep = if (choice == OrphanTransferChoice.KEEP_ON_OTHER_ACCOUNTS) {
        transfers.filter { it.dateTime != null }
    } else {
        emptyList()
    }
    val keptIds = keep.mapTo(mutableSetOf()) { it.id }
    return OrphanTransferResolution(
        save = keep.map { it.keptSide(goneAccountIds, fallbackTitle) },
        delete = (transfers + stranded).map { it.id }.filter { it !in keptIds },
    )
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
