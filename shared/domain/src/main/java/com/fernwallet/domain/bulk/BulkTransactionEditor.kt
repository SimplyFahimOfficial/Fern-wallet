@file:Suppress("DataClassDefaultValues", "DataClassTypedIDs")

package com.fernwallet.domain.bulk

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TagAssociationDao
import com.fernwallet.data.db.dao.read.TagDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.write.WriteTagAssociationDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.repository.CurrencyRepository
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/** What to do to every selected transaction (NEW-06). */
sealed interface BulkChange {
    /** `null` clears the category. */
    data class SetCategory(val categoryId: UUID?) : BulkChange
    data class MoveToAccount(val accountId: UUID) : BulkChange

    /** Adds [add] to, and removes [remove] from, the tags of each transaction; the others are kept. */
    data class ChangeTags(val add: Set<UUID>, val remove: Set<UUID>) : BulkChange
    data object Delete : BulkChange
}

/** Why a selected transaction was left as it is. */
enum class BulkSkip {
    /** Not paid yet: a planned payment has its own Pay and Skip. */
    Planned,

    /** A transfer has no single account or category to change. */
    Transfer,

    /** Part of a loan: changing or removing it would leave the loan and its account disagreeing. */
    LoanLinked,

    /** A credit card's statements are built from its transactions; moving to or from one is done one by one. */
    CreditCard,

    /** The other account has another currency, and the amount would change meaning. */
    OtherCurrency,

    /** No longer there (deleted on another screen). */
    Missing,
}

class BulkOutcome(
    /** Transactions the change was applied to. */
    val changed: Int,
    /** Selected transactions that already had the result, so nothing was written. */
    val unchanged: Int,
    val skipped: Map<BulkSkip, Int>,
    /** Puts every changed transaction back as it was; null when nothing changed. */
    val undo: BulkUndo?,
)

/**
 * One Undo for a whole bulk change. It restores a transaction only while it is still as the change left it:
 * one edited, deleted or changed again since is not overwritten, and is counted in [UndoResult.conflicts].
 */
fun interface BulkUndo {
    suspend fun undo(): UndoResult
}

data class UndoResult(val restored: Int, val conflicts: Int)

/** Which accounts the rules need to know about. */
data class BulkAccount(val id: UUID, val currency: String?, val isCreditCard: Boolean)

/** The rules of a bulk change as a pure function, so each is a unit test. */
object BulkRules {
    fun skipReason(row: TransactionEntity, change: BulkChange, accounts: Map<UUID, BulkAccount>): BulkSkip? {
        if (row.dateTime == null) return BulkSkip.Planned
        val loanLinked = row.loanId != null || row.loanRecordId != null
        return when (change) {
            is BulkChange.ChangeTags -> null
            is BulkChange.SetCategory -> BulkSkip.Transfer.takeIf { row.type == TransactionType.TRANSFER }
            BulkChange.Delete -> BulkSkip.LoanLinked.takeIf { loanLinked }
            is BulkChange.MoveToAccount -> when {
                row.type == TransactionType.TRANSFER -> BulkSkip.Transfer
                loanLinked -> BulkSkip.LoanLinked
                else -> {
                    val from = accounts[row.accountId]
                    val to = accounts[change.accountId]
                    when {
                        from == null || to == null -> BulkSkip.Missing
                        from.isCreditCard || to.isCreditCard -> BulkSkip.CreditCard
                        !from.currency.sameCurrency(to.currency) -> BulkSkip.OtherCurrency
                        else -> null
                    }
                }
            }
        }
    }

    /** Whether [row] already has what [change] would make it (nothing to write). */
    fun alreadyDone(row: TransactionEntity, change: BulkChange, tags: Set<UUID>): Boolean = when (change) {
        is BulkChange.SetCategory -> row.categoryId == change.categoryId
        is BulkChange.MoveToAccount -> row.accountId == change.accountId
        is BulkChange.ChangeTags -> (tags + change.add) - change.remove == tags
        BulkChange.Delete -> false
    }

    /** An account without a currency of its own is in the base currency, so two of them match. */
    private fun String?.sameCurrency(other: String?): Boolean =
        this?.trim().orEmpty().equals(other?.trim().orEmpty(), ignoreCase = true)
}

/**
 * Changes many transactions at once, in one database transaction, with one Undo (NEW-06, INT-08, FIN-05).
 *
 * The rules are decided again inside the transaction from the rows as they are then, so a transaction
 * deleted or edited on another screen meanwhile is judged on its current state. Anything that fails rolls back
 * every write. Each skipped transaction is counted with its reason (see [BulkSkip]) so the screen can say what
 * was left alone instead of failing the whole selection.
 *
 * Deleting a paid occurrence of a planned payment keeps the row, marked deleted, as a skipped occurrence is
 * kept: the rule still counts that date as covered and does not generate it again. Everything else is removed.
 */
class BulkTransactionEditor @Inject constructor(
    private val transactionDao: TransactionDao,
    private val writeTransactionDao: WriteTransactionDao,
    private val tagAssociationDao: TagAssociationDao,
    private val writeTagAssociationDao: WriteTagAssociationDao,
    private val accountDao: AccountDao,
    private val tagDao: TagDao,
    private val settingsDao: SettingsDao,
    private val runner: DbTransactionRunner,
) {
    /**
     * @param stillValid asked by the returned Undo, inside its own database transaction and again before it commits:
     * false means the wallet was replaced since (a restore, a wipe), and the Undo then writes nothing.
     */
    suspend fun apply(
        ids: Collection<UUID>,
        requested: BulkChange,
        stillValid: () -> Boolean = { true },
    ): BulkOutcome = runner.run {
        // A tag deleted since the dialog was opened is not added: that would leave an association to nothing.
        val change = if (requested is BulkChange.ChangeTags) {
            val live = existingTags(requested.add)
            requested.copy(add = requested.add.filterTo(HashSet()) { it in live })
        } else {
            requested
        }
        val rows = findRows(ids.distinct())
        // An account without a currency of its own is in the wallet's base currency, as everywhere else.
        val base = settingsDao.findFirstOrNull()?.currency?.trim()?.takeIf { it.isNotEmpty() }
            ?: CurrencyRepository.FALLBACK_DEFAULT_CURRENCY
        val accounts = accountDao.findAll().associate {
            it.id to BulkAccount(
                it.id,
                it.currency?.trim()?.takeIf { code -> code.isNotEmpty() } ?: base,
                it.type == AccountTypeCreditCard,
            )
        }
        val skipped = HashMap<BulkSkip, Int>()
        val missing = ids.distinct().size - rows.size
        if (missing > 0) skipped[BulkSkip.Missing] = missing
        val existingTags = if (change is BulkChange.ChangeTags) tagsOf(rows.map { it.id }) else emptyMap()

        val eligible = mutableListOf<TransactionEntity>()
        var unchanged = 0
        for (row in rows) {
            val reason = BulkRules.skipReason(row, change, accounts)
            when {
                reason != null -> skipped.merge(reason, 1, Int::plus)
                BulkRules.alreadyDone(
                    row,
                    change,
                    existingTags[row.id].orEmpty().map { it.tagId }.toSet()
                ) -> unchanged++
                else -> eligible += row
            }
        }
        if (eligible.isEmpty()) return@run BulkOutcome(0, unchanged, skipped, null)

        val undo = when (change) {
            is BulkChange.ChangeTags -> changeTags(eligible, existingTags, change, stillValid)
            else -> changeRows(eligible, change, stillValid)
        }
        BulkOutcome(eligible.size, unchanged, skipped, undo)
    }

    private suspend fun changeRows(
        rows: List<TransactionEntity>,
        change: BulkChange,
        stillValid: () -> Boolean,
    ): BulkUndo {
        val after: Map<UUID, TransactionEntity?> = rows.associate { row ->
            row.id to when (change) {
                is BulkChange.SetCategory -> row.copy(categoryId = change.categoryId, isSynced = false)
                is BulkChange.MoveToAccount -> row.copy(accountId = change.accountId, isSynced = false)
                BulkChange.Delete -> row.copy(isDeleted = true, isSynced = false).takeIf { row.recurringRuleId != null }
                is BulkChange.ChangeTags -> error("tags are changed elsewhere")
            }
        }
        // A removed row takes its tags with it, so none points at a transaction that no longer exists; Undo
        // puts back exactly these. (A row kept as a skipped occurrence is still there, with its tags.)
        val removed = after.filterValues { it == null }.keys.toList()
        val removedTags = tagsOf(removed).values.flatten()
        after.forEach { (id, entity) ->
            if (entity == null) {
                writeTagAssociationDao.deleteAssociationsByAssociateId(id)
                writeTransactionDao.deleteById(id)
            } else {
                writeTransactionDao.save(entity)
            }
        }
        val before = rows.associateBy { it.id }
        return BulkUndo {
            guarded(stillValid, before.size) {
                val now = findRows(before.keys.toList(), includeDeleted = true).associateBy { it.id }
                var restored = 0
                var conflicts = 0
                val restoredIds = HashSet<UUID>()
                for ((id, original) in before) {
                    // Still exactly as the change left it (a hard-deleted row is gone)?
                    if (now[id] == after.getValue(id)) {
                        writeTransactionDao.save(original)
                        restoredIds += id
                        restored++
                    } else {
                        conflicts++
                    }
                }
                val back = removedTags.filter { it.associatedId in restoredIds }
                val tagsLeft = existingTags(back.map { it.tagId })
                writeTagAssociationDao.save(back.filter { it.tagId in tagsLeft })
                UndoResult(restored, conflicts)
            }
        }
    }

    private suspend fun changeTags(
        rows: List<TransactionEntity>,
        existing: Map<UUID, List<TagAssociationEntity>>,
        change: BulkChange.ChangeTags,
        stillValid: () -> Boolean,
    ): BulkUndo {
        val before = rows.associate { it.id to existing[it.id].orEmpty().map { a -> a.tagId }.toSet() }
        val after = before.mapValues { (_, tags) -> (tags + change.add) - change.remove }
        write(before, after)
        return BulkUndo {
            guarded(stillValid, before.size) {
                val now = tagsOf(before.keys.toList()).mapValues { (_, list) -> list.map { it.tagId }.toSet() }
                // A transaction deleted since has no tags to put back: that would leave them pointing at nothing.
                val alive = findRows(before.keys.toList()).mapTo(HashSet()) { it.id }
                var restored = 0
                var conflicts = 0
                val back = mutableMapOf<UUID, Set<UUID>>()
                val current = mutableMapOf<UUID, Set<UUID>>()
                for ((id, original) in before) {
                    val tags = now[id].orEmpty()
                    if (id in alive && tags == after.getValue(id)) {
                        back[id] = original
                        current[id] = tags
                        restored++
                    } else {
                        conflicts++
                    }
                }
                write(current, back)
                UndoResult(restored, conflicts)
            }
        }
    }

    /** Makes each transaction's tags [to], given what they are now ([from]). */
    private suspend fun write(from: Map<UUID, Set<UUID>>, to: Map<UUID, Set<UUID>>) {
        val add = mutableListOf<TagAssociationEntity>()
        // A tag deleted since it was chosen (or since the change) is not attached again.
        val tagsLeft = existingTags(to.values.flatten())
        for ((id, wanted) in to) {
            val have = from.getValue(id)
            (wanted - have).filter { it in tagsLeft }.forEach {
                add += TagAssociationEntity(it, id, lastSyncedTime = Instant.EPOCH, isDeleted = false)
            }
            (have - wanted).forEach { writeTagAssociationDao.deleteId(tagId = it, associatedId = id) }
        }
        if (add.isNotEmpty()) writeTagAssociationDao.save(add)
    }

    /**
     * Runs an Undo in one transaction unless the wallet was replaced since the change. The check is repeated after
     * the writes, while this transaction holds the database: a replacement raises its flag before it can commit, so
     * it either committed already (seen here, everything is rolled back) or runs after this Undo.
     */
    private suspend fun guarded(stillValid: () -> Boolean, count: Int, block: suspend () -> UndoResult): UndoResult {
        if (!stillValid()) return UndoResult(0, count)
        return try {
            runner.run { block().also { if (!stillValid()) throw WalletReplaced() } }
        } catch (e: WalletReplaced) {
            UndoResult(0, count)
        }
    }

    private class WalletReplaced : RuntimeException()

    private suspend fun existingTags(ids: Collection<UUID>): Set<UUID> =
        ids.distinct().chunked(SqlChunk).flatMap { tagDao.findByIds(it) }.mapTo(HashSet()) { it.id }

    private suspend fun findRows(ids: List<UUID>, includeDeleted: Boolean = false): List<TransactionEntity> =
        ids.chunked(SqlChunk).flatMap { transactionDao.findByIds(it) }.filter { includeDeleted || !it.isDeleted }

    private suspend fun tagsOf(ids: List<UUID>): Map<UUID, List<TagAssociationEntity>> =
        ids.chunked(SqlChunk).flatMap { tagAssociationDao.findAllByAssociatedIds(it) }.groupBy { it.associatedId }

    private companion object {
        /** SQLite allows 999 arguments before Android 11. */
        const val SqlChunk = 500
    }
}
