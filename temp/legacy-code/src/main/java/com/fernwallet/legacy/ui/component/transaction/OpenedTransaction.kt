package com.fernwallet.legacy.ui.component.transaction

import com.fernwallet.base.legacy.Transaction
import java.util.UUID

/** The row that was just tapped, so its editor can show it in the first frame instead of empty. */
object OpenedTransaction {
    private var tapped: Transaction? = null

    fun remember(transaction: Transaction) {
        tapped = transaction
    }

    fun clear() {
        tapped = null
    }

    /** Once: a later opening of the same id from elsewhere must not see old values. */
    fun take(id: UUID): Transaction? = tapped?.takeIf { it.id == id }.also { tapped = null }
}
