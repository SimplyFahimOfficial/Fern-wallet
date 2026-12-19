package com.fernwallet.legacy

import com.fernwallet.base.legacy.stringRes
import com.fernwallet.data.model.LoanType
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.ui.R

fun Loan.humanReadableType(): String {
    return if (type == LoanType.BORROW) {
        stringRes(R.string.borrowed_uppercase)
    } else {
        stringRes(R.string.lent_uppercase)
    }
}
