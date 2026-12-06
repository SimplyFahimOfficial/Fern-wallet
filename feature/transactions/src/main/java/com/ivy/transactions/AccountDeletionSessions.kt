package com.ivy.transactions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ivy.domain.account.AccountDeletionPreview
import java.util.UUID

/**
 * Ties a deletion preview, and the answer the user gives to it, to one opening of the delete dialog
 * for one account. [TransactionsViewModel] is shared by every account screen, so a late preview or an
 * answer from another opening or account must never be used. Main thread only.
 */
internal class AccountDeletionSessions {
    @Suppress("DataClassTypedIDs") // a session counter and the raw id navigation uses
    data class Session(val id: Long, val account: UUID, val preview: AccountDeletionPreview?)

    var current: Session? by mutableStateOf(null)
        private set
    private var lastId = 0L
    private var deleting = false

    /** Starts a session for [account] (none when null), ending any earlier one. */
    fun open(account: UUID?): Session? = account?.let { Session(++lastId, it, preview = null) }.also { current = it }

    /** Ignored unless [session] is still the current one. */
    fun loaded(session: Session, preview: AccountDeletionPreview) {
        if (current?.id == session.id) current = session.copy(preview = preview)
    }

    /**
     * The preview to delete with, given once: only for the session [id] the user answered, for
     * [account], after its preview loaded, and not while another deletion runs. Call [finished] after.
     */
    fun take(id: Long?, account: UUID): AccountDeletionPreview? {
        val session = current
            ?.takeIf { !deleting && it.id == id && it.account == account && it.preview != null }
            ?: return null
        current = null
        deleting = true
        return session.preview
    }

    fun finished() {
        deleting = false
    }
}
