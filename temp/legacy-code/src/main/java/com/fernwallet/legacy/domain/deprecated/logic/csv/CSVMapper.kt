package com.fernwallet.wallet.domain.deprecated.logic.csv

import com.fernwallet.base.model.TransactionType
import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import com.fernwallet.legacy.utils.toLowerCaseLocal
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.CsvDraft
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.CsvSlot
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.JoinResult
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.RowMapping
import javax.inject.Inject

class CSVMapper @Inject constructor() {

    @ExperimentalStdlibApi
    fun mapping(type: ImportType, headerRow: String?) = when (type) {
        ImportType.FERN -> {
            if (headerRow?.contains("Tags") == true) {
                // Fern's export: column 15 is Tags, not the colors old Ivy exports had there. Older
                // exports (no Tags) keep the old parser and never had the spreadsheet prefix.
                fernMappingV2().copy(
                    fernExport = true,
                    accountColor = null, accountOrderNum = null, accountIcon = null,
                    categoryColor = null, categoryOrderNum = null, categoryIcon = null,
                    toAccountColor = null, toAccountOrderNum = null, toAccountIcon = null,
                )
            } else if (headerRow?.contains("Currency") == true) {
                fernMappingV2()
            } else {
                fernMappingV1()
            }
        }

        ImportType.MONEY_MANAGER -> moneyManager()
        ImportType.WALLET_BY_BUDGET_BAKERS -> walletByBudgetBakers()
        ImportType.SPENDEE -> spendee()
        ImportType.MONEFY -> monefy()
        ImportType.ONE_MONEY -> oneMoney()
        ImportType.BLUE_COINS -> blueCoins()
        ImportType.KTW_MONEY_MANAGER -> ktwMoneyManager()
        ImportType.FORTUNE_CITY -> fortuneCity()
        ImportType.FINANCISTO -> financisto()
    }

    private fun fernMappingV1() = RowMapping(
        date = 0,
        title = 1,
        category = 2,
        account = 3,
        amount = 4,
        type = 5,
        transferAmount = 6,
        toAccount = 7,
        description = 8,
        dueDate = 9,

        id = null // Don't map because it fcks up the sync with Insufficient Permission error
    )

    private fun fernMappingV2() = RowMapping(
        date = 0,
        title = 1,
        category = 2,
        account = 3,
        amount = 4,
        accountCurrency = 5,
        type = 6,
        transferAmount = 7,
        // Transfer Currency - 8
        toAccount = 9,
        toAmount = 10,
        toAccountCurrency = 11,
        // skip "Receive Currency"
        description = 12,
        dueDate = 13,

        id = null, // 14 - Don't map because it fcks up the sync with Insufficient Permission error

        accountColor = 15,
        accountOrderNum = 16,
        accountIcon = 21,
        categoryColor = 17,
        categoryOrderNum = 18,
        categoryIcon = 22,
        toAccountColor = 19,
        toAccountOrderNum = 20,
        toAccountIcon = 23
    )

    // Praseto - https://play.google.com/store/apps/details?id=com.realbyteapps.moneymanagerfree&hl=en&gl=US
    private fun moneyManager() = RowMapping(
        type = 6,
        amount = 8,
        account = 1,

        date = 0,
        dueDate = null,

        category = 2,
        title = 4,
        description = 7,
        accountCurrency = 9,

        transferAmount = null,
        toAccount = null,

        id = null
    )

    // Wallet By BudgetBakers - https://play.google.com/store/apps/details?id=com.droid4you.application.wallet&hl=en&gl=US
    private fun walletByBudgetBakers() = RowMapping(
        type = 5,
        amount = 3,
        account = 0,
        accountCurrency = 2,

        date = 9,
        dueDate = null,

        category = 1,
        title = 8,
        description = null,

        transferAmount = null,
        toAccount = null,

        id = null
    )

    private fun spendee() = RowMapping(
        date = 0,
        account = 1,
        type = 2,
        category = 3,
        amount = 4,
        accountCurrency = 5,
        title = 6
    )

    private fun monefy() = RowMapping(
        date = 0,
        dateOnlyFormat = "dd/MM/yyyy",
        account = 1,
        category = 2,
        amount = 3,
        accountCurrency = 4,
        // converted amount = 5
        // currency = 6
        title = 7,
        defaultTypeToExpense = true, // Monefy doesn't have transaction type, it uses amount +/- sign,

        transformTransaction = { transaction, _, csvAmount ->
            // Monefy doesn't have transaction type, it uses amount +/- sign
            transaction.copy(
                type = if (csvAmount > 0) TransactionType.INCOME else TransactionType.EXPENSE
            )
        }
    )

    private fun oneMoney() = RowMapping(
        date = 0,
        type = 1,
        account = 2,
        category = 3,
        amount = 4,
        accountCurrency = 5,
        title = 9
    )

    private fun ktwMoneyManager() = RowMapping(
        date = 0,
        type = 1,
        category = 2,
        amount = 3,
        accountCurrency = 4,
        title = 5,
        account = 6
    )

    private fun fortuneCity() = RowMapping(
        account = 0,
        category = 1,
        amount = 2,
        accountCurrency = 3,
        date = 4,
        title = 5,

        transformTransaction = { transaction, category, _ ->
            transaction.copy(
                type = if (category?.name?.value?.toLowerCaseLocal() == "income") {
                    TransactionType.INCOME
                } else {
                    TransactionType.EXPENSE
                }
            )
        }
    )

    private fun blueCoins() = RowMapping(
        type = 0,
        date = 1,
        // set time = 2
        title = 3,
        amount = 4,
        accountCurrency = 5,
        // exchangeRate = 6
        // category group = 7
        category = 8,
        account = 9,
        description = 10
    )

    @ExperimentalStdlibApi
    private fun financisto() = RowMapping(
        date = 0,
        timeOnly = 1,
        account = 2,
        amount = 3,
        transferAmount = 3,
        accountCurrency = 4,
        // original currency amount = 5
        // original currency = 6
        category = 7,
        // parent transaction = 8
        title = 9,
        type = 10,
        defaultTypeToExpense = true,
        // project = 11
        description = 12,

        transformTransaction = { transaction, _, csvAmount ->
            transaction.copy(
                // Financisto exports expenses with a negative sign and incoming as positive values
                type = if (csvAmount > 0 && transaction.type == TransactionType.EXPENSE) {
                    TransactionType.INCOME
                } else {
                    transaction.type
                }
            )
        },

        joinRows = ::joinTransferLegs
    )
}

/**
 * Financisto writes a transfer as two consecutive rows: the money leaves one account (a negative amount) and arrives in
 * another (a positive one), at the same moment. The row after a transfer is taken as its other half only when the file
 * says so:
 *  - **a pair** (opposite signs, the same moment when both rows could be read, two different accounts): one transfer,
 *    from the account with the negative amount to the other. If either row was rejected, both are refused, so half a
 *    transfer is never booked as income or expense.
 *  - **unrelated** (the same sign, or another moment): the transfer has no counterpart in the file. It is refused on
 *    its own and the next row is not touched, so an unrelated expense is never consumed as its destination.
 *  - **broken** (an amount or account could not be read, or both rows name one account), or a row that was rejected and
 *    only seems to fit the next one (its moment is unknown): the next row is probably its other half, so both are
 *    refused and reported, never booked alone as an income or an expense. **Except** when the next row is itself the
 *    first row of a clean, fully verified pair with the row after it: it has its counterpart already, so it cannot be
 *    this one's, and that pair is kept. Only the transfer that cannot be booked is refused then.
 * A transfer in the last row has no counterpart either. Rows that are not transfers pass through in order.
 */
internal fun joinTransferLegs(slots: List<CsvSlot>): JoinResult {
    val drafts = mutableListOf<CsvDraft>()
    val rejected = mutableListOf<Int>()
    var merged = 0
    var i = 0
    while (i < slots.size) {
        val step = slots[i].joinStep(slots, i)
        step.book?.let(drafts::add)
        rejected += step.refused
        if (step.book?.rows?.size == 2) merged++
        i += step.consumed
    }
    return JoinResult(drafts = drafts, mergedCount = merged, rejected = rejected)
}

/** What the join does with the row at some position: what it books, what it refuses, how many rows it used. */
private class JoinStep(val book: CsvDraft?, val refused: List<Int>, val consumed: Int)

/**
 * Decides about the row at [index] (this slot). Rows without a draft were rejected already and are counted by the
 * importer, so they appear in no list here.
 */
private fun CsvSlot.joinStep(slots: List<CsvSlot>, index: Int): JoinStep {
    val partner = slots.getOrNull(index + 1)
    val out = draft
    val into = partner?.draft
    val alone = JoinStep(out, emptyList(), 1)
    val refusedAlone = JoinStep(null, out?.rows.orEmpty(), 1)
    val refusedWithNext = JoinStep(null, listOfNotNull(out, into).flatMap { it.rows }, 2)
    // The next row is probably the other half of a transfer that cannot be booked, unless it has its own counterpart.
    val nextHasItsOwnPair = partner?.startsCleanPair(slots, index + 1) == true
    val counterpart = if (isTransfer && partner != null) counterpartOf(partner) else null
    return when {
        !isTransfer -> alone
        partner == null || counterpart == Counterpart.Unrelated -> refusedAlone
        counterpart == Counterpart.Pair && out != null && into != null ->
            JoinStep(mergePair(out, into), emptyList(), 2)
        // A rejected first row only seems to fit the next row (its moment is unknown); a verified pair is stronger.
        counterpart == Counterpart.Pair && out == null && nextHasItsOwnPair -> refusedAlone
        counterpart == Counterpart.Broken && nextHasItsOwnPair -> refusedAlone
        // Rows that cannot be told apart, or a pair of which one row was rejected: neither is booked alone.
        else -> refusedWithNext
    }
}

/** True when this row is a transfer that forms a clean, fully verified pair with the row after it. */
private fun CsvSlot.startsCleanPair(slots: List<CsvSlot>, index: Int): Boolean {
    val next = slots.getOrNull(index + 1) ?: return false
    return isTransfer && draft != null && next.draft != null && counterpartOf(next) == Counterpart.Pair
}

/** One transfer from the row with the negative amount to the other, whichever comes first. */
private fun mergePair(first: CsvDraft, second: CsvDraft): CsvDraft {
    val (from, to) = if (first.csvAmount > 0) second to first else first to second
    return first.copy(
        account = from.account,
        amount = from.amount,
        csvAmount = from.csvAmount,
        toAccount = to.account,
        toAmount = to.amount,
        rows = first.rows + second.rows,
    )
}

private enum class Counterpart { Pair, Unrelated, Broken }

private fun CsvSlot.counterpartOf(other: CsvSlot): Counterpart {
    val mine = signedAmount
    val theirs = other.signedAmount
    val myAccount = accountName
    val theirAccount = other.accountName
    return when {
        mine == null || theirs == null || myAccount == null || theirAccount == null -> Counterpart.Broken
        !((mine < 0 && theirs > 0) || (mine > 0 && theirs < 0)) -> Counterpart.Unrelated
        // The moment can be compared only when both rows were read in full.
        draft != null && other.draft != null && !draft.sameMoment(other.draft) -> Counterpart.Unrelated
        myAccount.sameName(theirAccount) -> Counterpart.Broken
        else -> Counterpart.Pair
    }
}

private fun CsvDraft.sameMoment(other: CsvDraft): Boolean = dateTime == other.dateTime && dueDate == other.dueDate

/**
 * The importer's rule for "the same account or category": the names match ignoring case and the spaces around them,
 * which is what is stored (`NotBlankTrimmedString`).
 */
internal fun String.sameName(other: String): Boolean = trim().toLowerCaseLocal() == other.trim().toLowerCaseLocal()
