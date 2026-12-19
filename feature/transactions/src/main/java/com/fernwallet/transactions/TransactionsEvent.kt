@file:Suppress("DataClassTypedIDs")

package com.fernwallet.transactions

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.data.model.Category
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.navigation.TransactionsScreen
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModalData

sealed interface TransactionsEvent {
    data class SetUpcomingExpanded(val expanded: Boolean) : TransactionsEvent
    data class SetOverdueExpanded(val expanded: Boolean) : TransactionsEvent

    data class SetPeriod(
        val screen: TransactionsScreen,
        val period: TimePeriod
    ) : TransactionsEvent

    data class NextMonth(val screen: TransactionsScreen) : TransactionsEvent
    data class PreviousMonth(val screen: TransactionsScreen) : TransactionsEvent

    /**
     * [keepTransfers] answers the transfer question (null when there was none to ask); [session] is
     * [AccountDeletionUi.session] of the preview the user saw, null for categories.
     */
    data class Delete(
        val screen: TransactionsScreen,
        val keepTransfers: Boolean?,
        val session: Long?,
    ) : TransactionsEvent
    data class EditCategory(val updatedCategory: Category) : TransactionsEvent
    data class EditAccount(
        val screen: TransactionsScreen,
        val account: Account,
        val newBalance: Double
    ) : TransactionsEvent

    data class PayOrGet(
        val screen: TransactionsScreen,
        val transaction: Transaction
    ) : TransactionsEvent

    data class SkipTransaction(
        val screen: TransactionsScreen,
        val transaction: Transaction
    ) : TransactionsEvent

    data class SkipTransactions(
        val screen: TransactionsScreen,
        val transactions: List<Transaction>
    ) : TransactionsEvent

    data class UpdateAccountDeletionState(val confirmationText: String) : TransactionsEvent
    data class SetSkipAllModalVisible(val visible: Boolean) : TransactionsEvent
    data class OnDeleteModal1Visible(val delete: Boolean) : TransactionsEvent
    data class OnChoosePeriodModalData(val data: ChoosePeriodModalData?) : TransactionsEvent
    data class ToggleSelect(val id: java.util.UUID) : TransactionsEvent
    data object ClearSelection : TransactionsEvent
    data class Bulk(val change: com.fernwallet.domain.bulk.BulkChange) : TransactionsEvent
}
