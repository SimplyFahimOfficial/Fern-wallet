package com.fernwallet.loans.loandetails

import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.Loan
import com.fernwallet.loans.loan.data.DisplayLoanRecord
import com.fernwallet.wallet.ui.theme.modal.LoanModalData
import com.fernwallet.wallet.ui.theme.modal.LoanRecordModalData
import kotlinx.collections.immutable.ImmutableList
import java.time.Instant

data class LoanDetailsScreenState(
    val baseCurrency: String,
    val loan: Loan?,
    val displayLoanRecords: ImmutableList<DisplayLoanRecord>,
    val loanTotalAmount: Double,
    val amountPaid: Double,
    val loanAmountPaid: Double,
    // Currencies of records saved without a conversion: left out of the totals, and named (FIN-03).
    val leftOutCurrencies: ImmutableList<String>,
    val accounts: ImmutableList<Account>,
    val selectedLoanAccount: Account?,
    val createLoanTransaction: Boolean,
    val loanModalData: LoanModalData?,
    val loanRecordModalData: LoanRecordModalData?,
    val waitModalVisible: Boolean,
    val isDeleteModalVisible: Boolean,
    val dateTime: Instant
)
