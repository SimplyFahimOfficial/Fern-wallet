package com.fernwallet.loans.loan.data

import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.LoanRecord

data class DisplayLoanRecord(
    val loanRecord: LoanRecord,
    val account: Account? = null,
    val loanRecordCurrencyCode: String = "",
    val loanCurrencyCode: String = "",
    val loanRecordTransaction: Boolean = false,
) {
    // An account that is gone has no known currency: its record is not called "another currency".
    private val accountIsGone: Boolean
        get() = account == null && loanRecord.accountId != null

    /**
     * In another currency than its loan and with no stored conversion (saved before a missing rate was refused).
     * It can't be counted: at face value it would be added 1:1 (FIN-03).
     */
    val unconverted: Boolean
        get() = !accountIsGone &&
            isUnconverted(loanRecord.convertedAmount, loanRecordCurrencyCode, loanCurrencyCode)
}

/** The rule of [DisplayLoanRecord.unconverted], for callers that have no display record (the loans list). */
internal fun isUnconverted(convertedAmount: Double?, recordCurrency: String, loanCurrency: String): Boolean =
    convertedAmount == null && recordCurrency != loanCurrency

/** The currencies of the records that can't be counted, upper case and sorted, for the missing-rate notice. */
fun List<DisplayLoanRecord>.unconvertedCurrencies(): List<String> =
    filter { it.unconverted }.map { it.loanRecordCurrencyCode.trim().uppercase() }.distinct().sorted()

/** What the loan's screen shows besides the loan's own amount, in the loan's currency. */
internal data class LoanFigures(val paid: Double, val interestPaid: Double, val total: Double)

/**
 * Paid, interest paid and total of a loan of [loanAmount]: an increase adds to the total, interest is counted apart
 * from what is paid. A record that [DisplayLoanRecord.unconverted] is in none of them (FIN-03).
 */
internal fun List<DisplayLoanRecord>.figures(loanAmount: Double): LoanFigures {
    var paid = 0.0
    var interestPaid = 0.0
    var total = loanAmount
    for (record in this) {
        if (record.unconverted) continue
        val amount = record.loanRecord.convertedAmount ?: record.loanRecord.amount
        when {
            record.loanRecord.loanRecordType == LoanRecordType.INCREASE -> total += amount
            record.loanRecord.interest -> interestPaid += amount
            else -> paid += amount
        }
    }
    return LoanFigures(paid, interestPaid, total)
}
