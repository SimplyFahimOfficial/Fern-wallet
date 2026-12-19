package com.fernwallet.data.backup

import com.fernwallet.data.db.BudgetCategoryLoss
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Suppress("DataClassDefaultValues")
data class ImportResult(
    val rowsFound: Int,
    val transactionsImported: Int,
    val accountsImported: Int,
    val categoriesImported: Int,
    val failedRows: ImmutableList<CSVRow>,
    /** Set when nothing could be imported; explains why. */
    val failure: ImportFailure? = null,
    /** True if a copy of the previous data was saved and the import can be undone. */
    val canUndo: Boolean = false,
    /** Transfers to a missing account imported as the remaining account's expense or income. */
    val orphanTransfersKept: Int = 0,
    /** Transfers to a missing account that were not imported, as the user chose. */
    val orphanTransfersRemoved: Int = 0,
    /**
     * Budgets of the backup that list categories which are in no category of the wallet. They were restored without
     * those categories (or, if none exists, exactly as they were, so they never cover every category) and count no
     * spending until the user picks a category. Empty for a backup whose budgets are all intact.
     */
    val budgetsMissingCategories: ImmutableList<BudgetCategoryLoss> = persistentListOf(),
)

/** What an Undo did beyond putting the previous data back: see [ImportResult.budgetsMissingCategories]. */
data class UndoReport(val budgetsMissingCategories: List<BudgetCategoryLoss>)
