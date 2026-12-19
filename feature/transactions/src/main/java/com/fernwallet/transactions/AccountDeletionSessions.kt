package com.fernwallet.transactions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.domain.account.AccountDeletionPreview
import java.util.UUID

/**
 * Ties a deletion preview, and the answer the user gives to it, to one opening of the delete dialog
 * for one account. [TransactionsViewModel] is shared by every account screen, so a late preview or an
 * answer from another opening or account must never be used. Main thread only.
 */
internal class AccountDeletionSessions {
    sealed interface Load {
        data object Loading : Load

        /** Loading the preview failed; nothing can be deleted until a new opening loads it. */
        data object Failed : Load

        /** [preview] is null for a credit card: its deletion has its own rule and asks nothing. */
        data class Ready(val preview: AccountDeletionPreview?) : Load
    }

    @Suppress("DataClassTypedIDs") // a session counter and the raw id navigation uses
    data class Session(val id: Long, val account: UUID, val load: Load)

    var current: Session? by mutableStateOf(null)
        private set
    private var lastId = 0L
    private var deleting = false

    /** Starts a session for [account] (none when null), ending any earlier one. */
    fun open(account: UUID?): Session? = account?.let { Session(++lastId, it, Load.Loading) }.also { current = it }

    /** Ignored unless [session] is still the current one. */
    fun loaded(session: Session, load: Load) {
        if (current?.id == session.id) current = session.copy(load = load)
    }

    /**
     * What to delete with, given once: only for the session [id] the user answered, for [account],
     * after it loaded, and not while another deletion runs. Call [finished] after.
     */
    fun take(id: Long?, account: UUID): Load.Ready? {
        val ready = current
            ?.takeIf { !deleting && it.id == id && it.account == account }
            ?.load as? Load.Ready ?: return null
        current = null
        deleting = true
        return ready
    }

    fun finished() {
        deleting = false
    }
}

/**
 * False if the account or category a screen shows is gone. A write event that deleted it arrives before
 * the screen is left, and reloading a missing account fails; accountless screens always exist.
 */
internal suspend fun screenExists(
    accountId: UUID?,
    categoryId: UUID?,
    accountExists: suspend (UUID) -> Boolean,
    categoryExists: suspend (UUID) -> Boolean,
): Boolean = accountId?.let { accountExists(it) } ?: categoryId?.let { categoryExists(it) } ?: true

/**
 * [screenExists], but a failing lookup counts as "exists"; cancellation is rethrown. Safe because the
 * account and category loaders return quietly when their record is gone.
 */
internal suspend fun screenExistsOrAssume(
    accountId: UUID?,
    categoryId: UUID?,
    accountExists: suspend (UUID) -> Boolean,
    categoryExists: suspend (UUID) -> Boolean,
): Boolean = try {
    screenExists(accountId, categoryId, accountExists, categoryExists)
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    timber.log.Timber.e(e, "Couldn't check that the screen's account still exists")
    true
}
