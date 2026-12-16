@file:Suppress("DataClassDefaultValues")

package com.ivy.transactions

import androidx.compose.runtime.Immutable
import com.ivy.base.legacy.Transaction
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.data.model.Category
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.datamodel.Account
import com.ivy.ui.transfers.OrphanTransfersSummary
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModalData
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class TransactionsState(
    val period: TimePeriod,
    val baseCurrency: String,
    val currency: String,
    val categories: ImmutableList<Category>,
    val accounts: ImmutableList<Account>,
    val account: Account?,
    val category: Category?,
    val balance: Double,
    val balanceBaseCurrency: Double?,
    val income: Double,
    val expenses: Double,
    val initWithTransactions: Boolean,
    val treatTransfersAsIncomeExpense: Boolean,
    val history: ImmutableList<TransactionHistoryItem>,
    val upcoming: ImmutableList<Transaction>,
    val upcomingExpanded: Boolean,
    val upcomingIncome: Double,
    val upcomingExpenses: Double,
    val overdue: ImmutableList<Transaction>,
    val overdueExpanded: Boolean,
    val overdueIncome: Double,
    val overdueExpenses: Double,
    val enableDeletionButton: Boolean,
    val skipAllModalVisible: Boolean,
    val deleteModal1Visible: Boolean,
    val choosePeriodModal: ChoosePeriodModalData?,
    /** What deleting this account removes; null for categories and until it's loaded. */
    val accountDeletion: AccountDeletionUi?,
    /** Currencies without a usable rate, left out of the converted totals here (FIN-03). */
    val missingRates: ImmutableList<String>,
    /** Ticked transactions (INT-08), what they add up to, and the tags the bar can add. */
    val selectedIds: Set<java.util.UUID> = emptySet(),
    val selectionTotal: com.ivy.domain.bulk.SelectionTotal? = null,
    val selectionBusy: Boolean = false,
    val tags: ImmutableList<com.ivy.data.model.Tag> = kotlinx.collections.immutable.persistentListOf(),
)

@Immutable
data class AccountDeletionUi(
    /** The opening of the delete dialog this belongs to; sent back with the answer. */
    val session: Long,
    /** Null while the numbers aren't known: a credit card (own rule) or a failed load. */
    val counts: DeletionCounts?,
    /** Null when the account has no transfers with other accounts, so there is nothing to ask. */
    val transfers: OrphanTransfersSummary?,
    val loadFailed: Boolean,
)

@Immutable
data class DeletionCounts(val transactions: Int, val plannedPayments: Int)

/** Where the account delete dialog is: what the confirm button does next. */
internal enum class DeleteStep { LOADING, FAILED, ASK_TRANSFERS, CONFIRM_NAME }

internal fun deleteStep(isAccount: Boolean, deletion: AccountDeletionUi?): DeleteStep = when {
    !isAccount -> DeleteStep.CONFIRM_NAME // categories have nothing to preview
    deletion == null -> DeleteStep.LOADING
    deletion.loadFailed -> DeleteStep.FAILED
    deletion.transfers != null -> DeleteStep.ASK_TRANSFERS
    else -> DeleteStep.CONFIRM_NAME
}
