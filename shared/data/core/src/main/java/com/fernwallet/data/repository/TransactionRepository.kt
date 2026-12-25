package com.fernwallet.data.repository

import com.fernwallet.base.model.TransactionType
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.TagId
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.TransactionId
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.model.primitive.AssociationId
import com.fernwallet.data.model.primitive.NonNegativeLong
import com.fernwallet.data.model.primitive.toNonNegative
import com.fernwallet.data.repository.mapper.TransactionMapper
import com.fernwallet.data.search.AmountContext
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.data.search.TransactionFilterSql
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/** A cut of a result: the [transactions] to show and the [total] that matched. */
data class TransactionPage(val transactions: List<Transaction>, val total: Int)

class TransactionRepository @Inject constructor(
    private val mapper: TransactionMapper,
    private val transactionDao: TransactionDao,
    private val writeTransactionDao: WriteTransactionDao,
    private val dispatchersProvider: DispatchersProvider,
    private val tagRepository: TagRepository
) {
    suspend fun findAll(): List<Transaction> = withContext(dispatchersProvider.io) {
        val tagMap = async { findAllTagAssociations() }
        retrieveTrns(
            dbCall = transactionDao::findAll,
            retrieveTags = {
                tagMap.await()[it.id] ?: emptyList()
            }
        )
    }

    /**
     * The transactions that pass [filter] (NEW-04): one parameterized query (see [TransactionFilterSql]),
     * then the exact text rule on the rows that mapped. Rows the mapper rejects are dropped, as everywhere.
     * Cancelling the caller stops the query and the mapping.
     */
    suspend fun findAll(filter: TransactionFilter, amount: AmountContext? = null): List<Transaction> =
        withContext(dispatchersProvider.io) {
            val query = TransactionFilterSql.build(filter, amount).toSupportQuery()
            val tagMap = async { findAllTagAssociations() }
            retrieveTrns(
                dbCall = { transactionDao.findAllByFilter(query) },
                retrieveTags = { tagMap.await()[it.id] ?: emptyList() },
            ).filter { filter.matchesText(it.title?.value, it.description?.value) }
        }

    /**
     * The first [limit] transactions that pass [filter], and how many pass in all (PERF-04, REL-03). Search shows a
     * list, so it must not map every match of a one-letter query in a large wallet, nor read every tag
     * association. The rows are narrowed in SQL, checked with the exact text rule on the raw entities, cut to
     * [limit], and only then mapped, with the tags of those rows alone. [TransactionPage.total] counts the rows
     * that pass the filter before the mapper drops any it rejects, so it can exceed the full list by those.
     */
    suspend fun findPage(filter: TransactionFilter, amount: AmountContext? = null, limit: Int): TransactionPage =
        withContext(dispatchersProvider.io) {
            require(limit > 0) { "limit must be above zero" }
            val query = TransactionFilterSql.build(filter, amount).toSupportQuery()
            val matches = transactionDao.findAllByFilter(query).filter { filter.matchesText(it.title, it.description) }
            val page = matches.take(limit)
            val tags = if (page.isEmpty()) emptyMap() else getTagsForTransactionIds(page)
            TransactionPage(
                transactions = page.mapNotNull {
                    with(mapper) { it.toDomain(tags = tags[it.id] ?: emptyList()) }.getOrNull()
                },
                total = matches.size,
            )
        }

    suspend fun findAllIncomeByAccount(
        accountId: AccountId
    ): List<Income> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByTypeAndAccount(
                type = TransactionType.INCOME,
                accountId = accountId.value
            )
        }
    ).filterIsInstance<Income>()

    suspend fun findAllExpenseByAccount(
        accountId: AccountId
    ): List<Expense> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByTypeAndAccount(
                type = TransactionType.EXPENSE,
                accountId = accountId.value
            )
        }
    ).filterIsInstance<Expense>()

    suspend fun findAllTransferByAccount(
        accountId: AccountId
    ): List<Transfer> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByTypeAndAccount(
                type = TransactionType.TRANSFER,
                accountId = accountId.value
            )
        }
    ).filterIsInstance<Transfer>()

    suspend fun findAllTransfersToAccount(
        toAccountId: AccountId
    ): List<Transfer> = retrieveTrns(
        dbCall = {
            transactionDao.findAllTransfersToAccount(toAccountId = toAccountId.value)
        }
    ).filterIsInstance<Transfer>()

    suspend fun findAllBetween(
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = withContext(dispatchersProvider.io) {
        val transactions = transactionDao.findAllBetween(startDate, endDate)
        val tagAssociationMap = getTagsForTransactionIds(transactions)
        transactions.mapNotNull {
            val tags = tagAssociationMap[it.id] ?: emptyList()
            with(mapper) { it.toDomain(tags = tags) }.getOrNull()
        }
    }

    suspend fun findAllByAccountAndBetween(
        accountId: AccountId,
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByAccountAndBetween(
                accountId = accountId.value,
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllToAccountAndBetween(
        toAccountId: AccountId,
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllToAccountAndBetween(
                toAccountId = toAccountId.value,
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllDueToBetween(
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllDueToBetween(
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllDueToBetweenByCategory(
        startDate: Instant,
        endDate: Instant,
        categoryId: CategoryId
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllDueToBetweenByCategory(
                startDate = startDate,
                endDate = endDate,
                categoryId = categoryId.value
            )
        }
    )

    suspend fun findAllDueToBetweenByCategoryUnspecified(
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllDueToBetweenByCategoryUnspecified(
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllDueToBetweenByAccount(
        startDate: Instant,
        endDate: Instant,
        accountId: AccountId
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllDueToBetweenByAccount(
                startDate = startDate,
                endDate = endDate,
                accountId = accountId.value
            )
        }
    )

    suspend fun findAllByCategoryAndTypeAndBetween(
        categoryId: UUID,
        type: TransactionType,
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByCategoryAndTypeAndBetween(
                categoryId = categoryId,
                type = type,
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllUnspecifiedAndTypeAndBetween(
        type: TransactionType,
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllUnspecifiedAndTypeAndBetween(
                type = type,
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllUnspecifiedAndBetween(
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllUnspecifiedAndBetween(
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllByCategoryAndBetween(
        categoryId: UUID,
        startDate: Instant,
        endDate: Instant
    ): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByCategoryAndBetween(
                categoryId = categoryId,
                startDate = startDate,
                endDate = endDate
            )
        }
    )

    suspend fun findAllByRecurringRuleId(recurringRuleId: UUID): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByRecurringRuleId(recurringRuleId)
        }
    )

    suspend fun findById(
        id: TransactionId
    ): Transaction? = withContext(dispatchersProvider.io) {
        transactionDao.findById(id.value)?.let {
            with(mapper) { it.toDomain() }.getOrNull()
        }
    }

    suspend fun findByIds(ids: List<TransactionId>): List<Transaction> {
        return withContext(dispatchersProvider.io) {
            val tagMap = async { findTagsForTransactionIds(ids) }
            retrieveTrns(
                dbCall = {
                    transactionDao.findByIds(ids.map { it.value })
                },
                retrieveTags = {
                    tagMap.await()[it.id] ?: emptyList()
                }
            )
        }
    }

    suspend fun save(value: Transaction) {
        withContext(dispatchersProvider.io) {
            writeTransactionDao.save(
                with(mapper) { value.toEntity() }
            )
        }
    }

    suspend fun saveMany(value: List<Transaction>) {
        withContext(dispatchersProvider.io) {
            writeTransactionDao.saveMany(
                value.map { with(mapper) { it.toEntity() } }
            )
        }
    }

    suspend fun deleteById(id: TransactionId) {
        withContext(dispatchersProvider.io) {
            writeTransactionDao.deleteById(id.value)
        }
    }

    /**
     * Deletes the transaction and returns what puts it back: the exact row that was removed, so
     * every column (including legacy and sync fields) and its tag links are as before.
     * Null when there was no such transaction. An unpaid occurrence of a recurring rule isn't erased
     * but soft-deleted, which is how the rule knows it was removed and doesn't generate it again.
     */
    suspend fun deleteByIdRestorable(id: TransactionId): DeletedTransaction? =
        withContext(dispatchersProvider.io) {
            val entity = transactionDao.findById(id.value) ?: return@withContext null
            if (entity.recurringRuleId != null && entity.dateTime == null && !entity.isDeleted) {
                writeTransactionDao.save(entity.copy(isDeleted = true, isSynced = false))
            } else {
                writeTransactionDao.deleteById(id.value)
            }
            DeletedTransaction {
                withContext(dispatchersProvider.io) {
                    writeTransactionDao.save(entity)
                }
            }
        }

    /** A transaction removed by [deleteByIdRestorable]. */
    fun interface DeletedTransaction {
        suspend fun restore()
    }

    suspend fun deleteAllByAccountId(accountId: AccountId) {
        withContext(dispatchersProvider.io) {
            writeTransactionDao.deleteAllByAccountId(accountId.value)
        }
    }

    suspend fun deletedByRecurringRuleIdAndNoDateTime(recurringRuleId: UUID) {
        withContext(dispatchersProvider.io) {
            writeTransactionDao.deletedByRecurringRuleIdAndNoDateTime(recurringRuleId)
        }
    }

    suspend fun deleteAll() {
        withContext(dispatchersProvider.io) {
            writeTransactionDao.deleteAll()
        }
    }

    suspend fun countHappenedTransactions(): NonNegativeLong = withContext(dispatchersProvider.io) {
        transactionDao.countHappenedTransactions().toNonNegative()
    }

    suspend fun findLoanTransaction(loanId: UUID): Transaction? =
        withContext(dispatchersProvider.io) {
            transactionDao.findLoanTransaction(loanId)?.let {
                with(mapper) { it.toDomain() }.getOrNull()
            }
        }

    suspend fun findLoanRecordTransaction(loanRecordId: UUID): Transaction? =
        withContext(dispatchersProvider.io) {
            transactionDao.findLoanRecordTransaction(loanRecordId)?.let {
                with(mapper) { it.toDomain() }.getOrNull()
            }
        }

    suspend fun findAllByLoanId(loanId: UUID): List<Transaction> = retrieveTrns(
        dbCall = {
            transactionDao.findAllByLoanId(loanId)
        }
    )

    private suspend fun retrieveTrns(
        dbCall: suspend () -> List<TransactionEntity>,
        retrieveTags: suspend (TransactionEntity) -> List<TagId> = { emptyList() },
    ): List<Transaction> = withContext(dispatchersProvider.io) {
        dbCall().mapNotNull {
            with(mapper) { it.toDomain(tags = retrieveTags(it)) }.getOrNull()
        }
    }

    private suspend fun getTagsForTransactionIds(
        transactions: List<TransactionEntity>
    ): Map<UUID, List<TagId>> {
        return findTagsForTransactionIds(transactions.map { TransactionId(it.id) })
    }

    private suspend fun findTagsForTransactionIds(
        transactionIds: List<TransactionId>
    ): Map<UUID, List<TagId>> {
        return tagRepository.findByAssociatedId(transactionIds.map { AssociationId(it.value) })
            .entries.associate {
                it.key.value to it.value.map { ta -> ta.id }
            }
    }

    private suspend fun findAllTagAssociations(): Map<UUID, List<TagId>> {
        return tagRepository.findByAllTagsForAssociations().entries.associate {
            it.key.value to it.value.map { ta -> ta.id }
        }
    }
}