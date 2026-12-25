package com.fernwallet.loans.loan

import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.loans.loan.data.DisplayLoan
import com.fernwallet.wallet.ui.theme.modal.LoanModalData
import kotlinx.collections.immutable.ImmutableList
import java.time.Instant

data class LoanScreenState(
    val baseCurrency: String,
    val completedLoans: ImmutableList<DisplayLoan>,
    val pendingLoans: ImmutableList<DisplayLoan>,
    val accounts: ImmutableList<Account>,
    val selectedAccount: Account?,
    val loanModalData: LoanModalData?,
    val reorderModalVisible: Boolean,
    val totalOweAmount: String,
    val totalOwedAmount: String,
    /** Currencies of loans left out of the totals for lack of an exchange rate; the screen says so. */
    val missingRates: ImmutableList<String>,
    /** Currencies of loan records saved without a conversion: left out of every loan's progress, and named. */
    val leftOutCurrencies: ImmutableList<String>,
    val paidOffLoanVisibility: Boolean,
    val dateTime: Instant,
    val selectedTab: LoanTab,
    /** False until the loans were read, so an empty list isn't shown as "no loans" while loading. */
    val loaded: Boolean,

)