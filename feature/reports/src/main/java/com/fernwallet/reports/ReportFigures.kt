package com.fernwallet.reports

import com.fernwallet.legacy.utils.format
import com.fernwallet.data.model.Expense
import com.fernwallet.data.temp.migration.getAccountId
import com.fernwallet.data.temp.migration.getValue
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.wallet.domain.pure.account.accountCurrency
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.Transfer
import com.fernwallet.wallet.domain.pure.data.IncomeExpenseTransferPair
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Income and expense by their account; a transfer when either side is one of [accountIds]. */
fun Transaction.isInAccounts(accountIds: Collection<UUID>): Boolean = when (this) {
    is Transfer -> fromAccount.value in accountIds || toAccount.value in accountIds
    is Expense -> account.value in accountIds
    is Income -> account.value in accountIds
}

/**
 * [balance] as Reports shows it: the currency-aware formatter every balance uses (two decimals for fiat, the crypto
 * precision for crypto, the locale's separators and minus), with a plus sign in front of a gain.
 */
fun signedAmount(balance: Double, currency: String): String =
    (if (balance > 0) "+" else "") + balance.format(currency)

/**
 * The amount a Reports amount filter compares, and the currency it is in. Same side as the figures: a transfer into a
 * selected account from one outside the selection counts what arrived (`toValue`, the receiving account's currency,
 * as `transferIncome` does); everything else counts the amount that left or was spent, in its account's currency.
 * Without this, 100 EUR sent into the selected USD account as 110 USD was compared as 100 USD.
 */
fun Transaction.amountForFilter(
    selectedAccountIds: Collection<UUID>,
    accounts: List<Account>,
    baseCurrency: String,
): Pair<BigDecimal, String> {
    val (amount, accountId) = if (this is Transfer &&
        toAccount.value in selectedAccountIds && fromAccount.value !in selectedAccountIds
    ) {
        toValue.amount.value.toBigDecimal() to toAccount.value
    } else {
        getValue() to getAccountId()
    }
    val account = accounts.find { it.id == accountId }
    return amount to (account?.let { accountCurrency(it, baseCurrency) } ?: baseCurrency)
}

/** Income + transfers in - expenses - transfers out. */
fun IncomeExpenseTransferPair.net(): BigDecimal = income + transferIncome - expense - transferExpense

/**
 * What Reports shows for the transactions that passed its filter, kept apart the way the ledger keeps them:
 * - [settled]: transactions that happened. The headline balance, income and expenses, the history and the pie chart
 *   use only these, so they match Home and Accounts for the same accounts.
 * - [upcoming] and [overdue]: planned transactions not yet paid, due after or before [now]. Never part of the
 *   headline figures; they have their own sections.
 * - [projectedBalance]: the settled balance with every planned transaction applied.
 */
class ReportFigures(
    val settledTransactions: List<Transaction>,
    val upcomingTransactions: List<Transaction>,
    val overdueTransactions: List<Transaction>,
    val settled: IncomeExpenseTransferPair,
    val upcoming: IncomeExpenseTransferPair,
    val overdue: IncomeExpenseTransferPair,
) {
    val balance: BigDecimal get() = settled.net()
    val projectedBalance: BigDecimal get() = balance + upcoming.net() + overdue.net()
    val hasPlanned: Boolean get() = upcomingTransactions.isNotEmpty() || overdueTransactions.isNotEmpty()
}

/** [sum] is the one calculation (CalcTrnsIncomeExpenseAct) applied to each group, so no figure has its own rules. */
suspend fun reportFigures(
    transactions: List<Transaction>,
    now: Instant,
    sum: suspend (List<Transaction>) -> IncomeExpenseTransferPair,
): ReportFigures {
    val settled = transactions.filter { it.settled }.sortedByDescending { it.time }
    // A planned transaction due exactly now is overdue: it is due, and it has not been paid.
    val (upcoming, overdue) = transactions.filter { !it.settled }.partition { it.time.isAfter(now) }
    return ReportFigures(
        settledTransactions = settled,
        upcomingTransactions = upcoming.sortedBy { it.time },
        overdueTransactions = overdue.sortedByDescending { it.time },
        settled = sum(settled),
        upcoming = sum(upcoming),
        overdue = sum(overdue),
    )
}
