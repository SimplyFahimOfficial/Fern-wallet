package com.fernwallet.data

import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.Tag
import com.fernwallet.data.model.TagId
import com.fernwallet.data.model.sync.UniqueId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataObserver @Inject constructor() {
    private val _writeEvents = MutableSharedFlow<DataWriteEvent>()
    val writeEvents: Flow<DataWriteEvent> = _writeEvents

    /**
     * Incremented on every [DataWriteEvent.AllDataChange] (backup import, undo, data wipe).
     * In-memory caches compare it to drop data written behind their back.
     */
    @Volatile
    var allDataChangeGeneration: Int = 0
        private set

    /**
     * Counts the replacements of the whole wallet: a backup restore, Undo of one, "Delete all data". Unlike
     * [allDataChangeGeneration], which also moves when rows are only added (CSV import) or a failed delete is rolled
     * back, it says "the rows you knew may now belong to another wallet". It is raised inside the replacing database
     * transaction, before it can commit, so a write that checks it inside its own transaction cannot interleave.
     */
    @Volatile
    var walletReplacements: Int = 0
        private set

    fun markWalletReplaced() {
        synchronized(this) { walletReplacements++ }
    }

    /** Takes back one [markWalletReplaced] whose database transaction failed and rolled back. */
    fun cancelWalletReplacement() {
        synchronized(this) { walletReplacements-- }
    }

    suspend fun post(event: DataWriteEvent) {
        if (event == DataWriteEvent.AllDataChange) {
            synchronized(this) { allDataChangeGeneration++ }
        }
        _writeEvents.emit(event)
    }
}

sealed interface DataWriteEvent {
    data object AllDataChange : AccountChange, CategoryChange

    sealed interface AccountChange : DataWriteEvent
    data class SaveAccounts(val accounts: List<Account>) : AccountChange
    data class DeleteAccounts(val operation: DeleteOperation<AccountId>) : AccountChange

    /** Card details or statement overrides changed (affects how card accounts are shown). */
    data class CreditCardsChanged(val accountIds: List<AccountId>) : AccountChange

    sealed interface CategoryChange : DataWriteEvent
    data class SaveCategories(val categories: List<Category>) : CategoryChange
    data class DeleteCategories(val operation: DeleteOperation<CategoryId>) : CategoryChange

    /**
     * Transactions were written outside the screen that shows them (e.g. a deleted transaction
     * restored by Undo after its edit screen closed). Lists and balances should reload.
     */
    data object TransactionsChanged : DataWriteEvent

    sealed interface TagChange : DataWriteEvent
    data class SaveTags(val tags: List<Tag>) : TagChange
    data class DeleteTags(val operation: DeleteOperation<TagId>) : TagChange
}

sealed interface DeleteOperation<out Id : UniqueId> {
    data object All : DeleteOperation<Nothing>
    data class Just<Id : UniqueId>(val ids: List<Id>) : DeleteOperation<Id>
}
