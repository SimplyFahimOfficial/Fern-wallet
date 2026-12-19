package com.fernwallet.wallet.domain.deprecated.logic.csv.model

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import java.time.LocalDateTime

data class RowMapping(
    val type: Int? = null,
    val defaultTypeToExpense: Boolean = false,
    val amount: Int,

    val account: Int,
    val accountCurrency: Int? = null,
    val accountOrderNum: Int? = null,
    val accountColor: Int? = null,
    val accountIcon: Int? = null,

    val date: Int,
    val dateOnlyFormat: String? = null,
    val dateTimeFormat: String? = null,
    val timeOnly: Int? = null,
    val dueDate: Int? = null,

    val transferAmount: Int? = null,
    val toAccount: Int? = null,
    val toAmount: Int? = null,
    val toAccountCurrency: Int? = null,
    val toAccountColor: Int? = null,
    val toAccountOrderNum: Int? = null,
    val toAccountIcon: Int? = null,

    val category: Int?,
    val categoryOrderNum: Int? = null,
    val categoryColor: Int? = null,
    val categoryIcon: Int? = null,

    val title: Int?,
    val description: Int? = null,
    val id: Int? = null,

    /**
     * A Fern export (in the v2 column layout, the one Ivy Wallet introduced): RFC 4180 quoting and
     * spreadsheet-safe cells, see ExportCsvUseCase.
     */
    @Suppress("DataClassDefaultValues")
    val fernExport: Boolean = false,

    /**
     * @param transaction - the final mapped transaction
     * @param category - category object because Transaction#categoryId but no Category
     * @param csvAmount - the original amount from the CSV file (can be negative, too)
     */
    val transformTransaction: (Transaction, Category?, csvAmount: Double) -> Transaction =
        { transaction, _, _ ->
            transaction
        },

    /**
     * Pairs rows that belong together (Financisto writes a transfer as two rows). It sees every data row in the file's
     * order, rejected ones included, so it can never mistake an unrelated row for a partner.
     */
    @Suppress("DataClassDefaultValues")
    val joinRows: (List<CsvSlot>) -> JoinResult = { slots ->
        JoinResult(drafts = slots.mapNotNull { it.draft }, mergedCount = 0, rejected = emptyList())
    }
)

/** An account as a CSV row names it. Nothing is created from it until the whole import is known to be valid. */
data class AccountSpec(
    val name: String,
    val currency: String?,
    val color: Int?,
    val icon: String?,
    val orderNum: Double?,
)

/** A CSV row that passed every check that needs no account or category. [rows] are its source row indices (0-based). */
data class CsvDraft(
    val rows: List<Int>,
    /** The cells of the first source row: category, title, description and id are read from it. */
    val cells: List<String>,
    val type: TransactionType,
    /** The amount as the file has it (Financisto's sign says income or expense). */
    val csvAmount: Double,
    /** Finite and above zero. */
    val amount: Double,
    val toAmount: Double?,
    val dateTime: LocalDateTime?,
    val dueDate: LocalDateTime?,
    val account: AccountSpec,
    val toAccount: AccountSpec?,
)

/**
 * One data row in the file's order. [draft] is null when the row was rejected; [isTransfer] still says whether it
 * was a transfer. [signedAmount] and [accountName] are what could be read of the row even when it was rejected (null:
 * not readable): they let the join tell the other half of a broken transfer from an unrelated row.
 */
data class CsvSlot(
    val row: Int,
    val draft: CsvDraft?,
    val isTransfer: Boolean,
    val signedAmount: Double?,
    val accountName: String?,
)

/** [rejected] are source rows that had a draft and that the join refused (half a transfer, a transfer to itself). */
data class JoinResult(
    val drafts: List<CsvDraft>,
    val mergedCount: Int,
    val rejected: List<Int>,
)
