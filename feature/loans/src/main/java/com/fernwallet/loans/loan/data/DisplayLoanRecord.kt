package com.fernwallet.loans.loan.data

import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.LoanRecord

data class DisplayLoanRecord(
    val loanRecord: LoanRecord,
    val account: Account? = null,
    val loanRecordCurrencyCode: String = "",
    val loanCurrencyCode: String = "",
    val loanRecordTransaction: Boolean = false,
) {
    /**
     * In another currency than its loan and with no stored conversion (saved before a missing rate was refused).
     * It can't be counted: at face value it would be added 1:1 (FIN-03).
     */
    val unconverted: Boolean
        get() = isUnconverted(loanRecord.convertedAmount, loanRecordCurrencyCode, loanCurrencyCode)
}

/** The rule of [DisplayLoanRecord.unconverted], for callers that have no display record (the loans list). */
internal fun isUnconverted(convertedAmount: Double?, recordCurrency: String, loanCurrency: String): Boolean =
    convertedAmount == null && recordCurrency != loanCurrency

/** The currencies of the records that can't be counted, upper case and sorted, for the missing-rate notice. */
fun List<DisplayLoanRecord>.unconvertedCurrencies(): List<String> =
    filter { it.unconverted }.map { it.loanRecordCurrencyCode.trim().uppercase() }.distinct().sorted()
