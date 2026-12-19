package com.fernwallet.data.db.dao.read

/** Stored transactions the app can't read into lists and totals, by reason (see [TransactionDao.countInvalid]). */
data class InvalidTransactionCounts(
    val nonPositiveAmount: Int,
    val missingDate: Int,
    val missingAccount: Int,
    val selfTransfer: Int,
) {
    val isEmpty: Boolean get() = nonPositiveAmount + missingDate + missingAccount + selfTransfer == 0
}
