package com.fernwallet.uitests

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.model.TransactionType
import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import com.fernwallet.wallet.domain.deprecated.logic.csv.CSVMapper
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Financisto writes a transfer as two rows (PR-13 review). The row after a transfer is its other half only when the
 * file says so; a transfer whose counterpart is missing or unreadable is refused without taking a neighbouring valid
 * pair, and no false income or expense is booked. Everything is checked on stored state.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalStdlibApi::class)
class CsvImportFinancistoTest : CsvImportFixture() {
    // ---- Financisto: a transfer is two consecutive rows ----

    private val financisto = CSVMapper().mapping(ImportType.FINANCISTO, "date,time,account")

    /** Columns: date, time, account, amount, currency, -, -, category, -, title, type, -, description. */

    private fun fin(
        date: String,
        account: String,
        amount: String,
        title: String,
        type: String = "",
        currency: String = "USD",
        time: String = "10:00:00",
        category: String = "",
    ) = listOf(date, time, account, amount, currency, "", "", category, "", title, type, "", "").joinToString(",")

    private fun financistoFile(vararg rows: String) = "date,time,account,amount\n" + rows.joinToString("\n")

    @Test
    fun aTransferWhoseSecondRowHasAnImpossibleDate_isRejectedWholeAndTheNextRowIsNotConsumed() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-02-30", "Savings", "100", "Move in"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        // The coffee is its own expense of 15; it did not become the destination of a transfer of 100.
        transactions().map { Triple(it.type, it.title, it.amount) } shouldBe
            listOf(Triple(TransactionType.EXPENSE, "Coffee", 15.0))
        result.failedLines() shouldBe listOf(2, 3)
        result.transactionsImported shouldBe 1
        result.rowsFound shouldBe 3
        // Neither half left an account behind.
        accountNames() shouldBe listOf("Card", "Wallet")
        result.accountsImported shouldBe 1
    }

    @Test
    fun aTransferWhoseFirstRowIsRejected_takesItsSecondRowWithIt() {
        val result = import(
            financistoFile(
                fin("2026-02-30", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "Savings", "100", "Move in"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        // Importing the second half alone would have booked 100 of income that never happened.
        transactions().map { it.title } shouldBe listOf("Coffee")
        result.failedLines() shouldBe listOf(2, 3)
        accountNames() shouldBe listOf("Card", "Wallet")
    }

    @Test
    fun aTransferAtTheEndOfTheFileWithoutASecondRow_isRejectedNotImportedWithoutDestination() {
        val result = import(
            financistoFile(
                fin("2026-01-06", "Card", "-15", "Coffee"),
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
            ),
            financisto,
        )

        transactions().map { it.title } shouldBe listOf("Coffee")
        result.failedLines() shouldBe listOf(3)
        accountNames() shouldBe listOf("Card", "Wallet")
    }

    @Test
    fun aTransferWhoseTwoRowsNameTheSameAccount_isRejected() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "cash", "100", "Move in"),
            ),
            financisto,
        )

        transactions() shouldBe emptyList()
        result.failedLines() shouldBe listOf(2, 3)
        accountNames() shouldBe listOf("Wallet")
    }

    @Test
    fun aWellFormedTransfer_keepsItsAccountsAmountsAndTheRowsAroundIt() {
        val result = import(
            financistoFile(
                fin("2026-01-04", "Card", "-7", "Tea", category = "Food"),
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "Savings", "90", "Move in", currency = "EUR"),
                fin("2026-01-06", "Card", "-15", "Coffee", category = "Food"),
            ),
            financisto,
        )

        result.failedLines() shouldBe emptyList()
        result.transactionsImported shouldBe 3
        result.rowsFound shouldBe 3 // four rows, one pair
        val byTitle = transactions().associateBy { it.title }
        val transfer = byTitle.getValue("Move")
        transfer.type shouldBe TransactionType.TRANSFER
        transfer.amount shouldBe 100.0
        transfer.toAmount shouldBe 90.0
        val accounts = runBlocking { db.accountDao.findAll() }.associateBy { it.name }
        transfer.accountId shouldBe accounts.getValue("Cash").id
        transfer.toAccountId shouldBe accounts.getValue("Savings").id
        accounts.getValue("Savings").currency shouldBe "EUR" // the second row's account, as before
        byTitle.getValue("Tea").type shouldBe TransactionType.EXPENSE
        byTitle.getValue("Coffee").amount shouldBe 15.0
        categoryNames() shouldBe listOf("Food")
        result.categoriesImported shouldBe 1
    }

    // ---- Financisto: the counterpart of a transfer is missing ----

    @Test
    fun aTransferWhoseCounterpartIsMissing_neverConsumesTheExpenseThatFollows() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
                fin("2026-01-07", "Card", "-3", "Tea"),
            ),
            financisto,
        )

        // Both stay expenses; nothing became the destination of a transfer of 100.
        transactions().associate { it.title to it.type } shouldBe
            mapOf("Coffee" to TransactionType.EXPENSE, "Tea" to TransactionType.EXPENSE)
        transactions().map { it.amount }.sorted() shouldBe listOf(3.0, 15.0)
        result.failedLines() shouldBe listOf(2)
        result.transactionsImported shouldBe 2
        accountNames() shouldBe listOf("Card", "Wallet") // "Cash" was refused with its row
    }

    @Test
    fun aPositiveRowAtAnotherMoment_isNotTheCounterpartEither() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-06", "Card", "15", "Refund"),
            ),
            financisto,
        )

        transactions().map { it.title to it.type } shouldBe listOf("Refund" to TransactionType.INCOME)
        result.failedLines() shouldBe listOf(2)
    }

    @Test
    fun aMissingCounterpart_doesNotHideTheTransferThatFollowsIt() {
        val result = import(
            financistoFile(
                fin("2026-01-04", "Cash", "-100", "Orphan", type = "transfer"),
                fin("2026-01-05", "Bank", "-50", "Move", type = "transfer"),
                fin("2026-01-05", "Savings", "50", "Move in"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        result.failedLines() shouldBe listOf(2)
        transactions().map { it.title }.sortedBy { it ?: "" } shouldBe listOf("Coffee", "Move")
        accountNames() shouldBe listOf("Bank", "Card", "Savings", "Wallet")
    }

    @Test
    fun aTransferListedWithItsPositiveRowFirst_stillGoesFromTheNegativeAccount() {
        import(
            financistoFile(
                fin("2026-01-05", "Savings", "100", "Move", type = "transfer"),
                fin("2026-01-05", "Cash", "-100", "Move out"),
            ),
            financisto,
        )

        val accounts = runBlocking { db.accountDao.findAll() }.associateBy { it.name }
        transactions().single().let {
            it.type shouldBe TransactionType.TRANSFER
            it.accountId shouldBe accounts.getValue("Cash").id
            it.toAccountId shouldBe accounts.getValue("Savings").id
        }
    }

    @Test
    fun aCounterpartWhoseAmountCannotBeRead_refusesBothRowsAndLeavesTheNextOne() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "Savings", "not a number", "Move in"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        result.failedLines() shouldBe listOf(2, 3)
        transactions().map { it.title } shouldBe listOf("Coffee")
    }

    // ---- Financisto: a malformed transfer followed by valid ones ----

    /** A transfer row that cannot be imported: its amount is not a number. */

    private fun brokenTransfer(date: String = "2026-01-04", account: String = "Broken") =
        fin(date, account, "not a number", "orphan", type = "transfer", category = "OrphanCat")

    /** A valid cross-currency pair: 100 USD leaves, 90 EUR arrives. */

    private fun validPair(date: String, from: String, to: String) = arrayOf(
        fin(date, from, "-100", "Move $from", type = "transfer"),
        fin(date, to, "90", "Move in $to", currency = "EUR"),
    )

    @Test
    fun aMalformedTransferDoesNotConsumeTheFirstRowOfTheValidTransferAfterIt() {
        val before = storedState()
        val result = import(
            financistoFile(brokenTransfer(), *validPair("2026-01-05", "Cash", "Savings")),
            financisto,
        )

        // The pair is one transfer of 100 to 90, and nothing was booked as income (the false income of 90).
        result.failedLines() shouldBe listOf(2)
        transactions().single().let {
            it.type shouldBe TransactionType.TRANSFER
            it.amount shouldBe 100.0
            it.toAmount shouldBe 90.0
        }
        transactions().count { it.type == TransactionType.INCOME } shouldBe 0
        result.transactionsImported shouldBe 1
        result.rowsFound shouldBe 2 // three rows, one pair
        accountNames() shouldBe listOf("Cash", "Savings", "Wallet")
        categoryNames() shouldBe emptyList()
        // The broken row left nothing of its own: only the pair's two accounts and the transfer are new.
        (storedState() - before.toSet()).size shouldBe 3
    }

    @Test
    fun aMalformedTransferWithoutAnAccountDoesNotConsumeTheValidTransferAfterIt() {
        val result = import(
            financistoFile(
                fin("2026-01-04", "", "-50", "orphan", type = "transfer"),
                *validPair("2026-01-05", "Cash", "Savings"),
                fin("2026-01-06", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        result.failedLines() shouldBe listOf(2)
        transactions().associate { it.title to it.type } shouldBe mapOf(
            "Move Cash" to TransactionType.TRANSFER,
            "Coffee" to TransactionType.EXPENSE,
        )
        accountNames() shouldBe listOf("Card", "Cash", "Savings", "Wallet")
    }

    @Test
    fun aMalformedTransferFollowedByAnUnrelatedRowRefusesBothAndWritesNothingForThem() {
        val before = storedState()
        val result = import(
            financistoFile(
                brokenTransfer(),
                fin("2026-01-04", "Card", "15", "Refund", category = "RefundCat"),
            ),
            financisto,
        )

        // The refund may be the orphan's other half: booking it would be a false income, so it is refused with it.
        result.failedLines() shouldBe listOf(2, 3)
        result.transactionsImported shouldBe 0
        storedState() shouldBe before
    }

    @Test
    fun severalMalformedTransfersInARowStillLeaveTheValidPairsAfterThem() {
        val result = import(
            financistoFile(
                brokenTransfer("2026-01-02", "A"),
                brokenTransfer("2026-01-03", "B"),
                *validPair("2026-01-05", "Cash", "Savings"),
                brokenTransfer("2026-01-06", "C"),
                *validPair("2026-01-07", "Bank", "Vault"),
                fin("2026-01-08", "Card", "-15", "Coffee"),
            ),
            financisto,
        )

        result.failedLines() shouldBe listOf(2, 3, 6)
        transactions().filter { it.type == TransactionType.TRANSFER }.map { it.title }.sortedBy { it ?: "" } shouldBe
            listOf("Move Bank", "Move Cash")
        transactions().filter { it.type != TransactionType.TRANSFER }.map { it.title } shouldBe listOf("Coffee")
        accountNames() shouldBe listOf("Bank", "Card", "Cash", "Savings", "Vault", "Wallet")
        result.transactionsImported shouldBe 3
    }

    @Test
    fun aMalformedTransferBeforeAReversedPairKeepsThePairAndItsDirection() {
        val result = import(
            financistoFile(
                brokenTransfer(),
                fin("2026-01-05", "Savings", "90", "Move", type = "transfer", currency = "EUR"),
                fin("2026-01-05", "Cash", "-100", "Move out"),
            ),
            financisto,
        )

        result.failedLines() shouldBe listOf(2)
        val accounts = runBlocking { db.accountDao.findAll() }.associateBy { it.name }
        transactions().single().let {
            it.type shouldBe TransactionType.TRANSFER
            it.accountId shouldBe accounts.getValue("Cash").id // the negative row is where the money left
            it.toAccountId shouldBe accounts.getValue("Savings").id
            it.amount shouldBe 100.0
            it.toAmount shouldBe 90.0
        }
    }

    @Test
    fun aFinancistoTransferBetweenOneAccountWrittenTwoWays_isRefused() {
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash ", "-100", "Move", type = "transfer"),
                fin("2026-01-05", "cash", "100", "Move in"),
            ),
            financisto,
        )

        result.failedLines() shouldBe listOf(2, 3)
        accountNames() shouldBe listOf("Wallet")
    }

    @Test
    fun aFinancistoFileOfOnlyRefusedTransfers_changesNothingInTheDatabase() {
        val before = storedState()
        val result = import(
            financistoFile(
                fin("2026-01-05", "Cash", "-100", "a", type = "transfer", category = "X"),
                fin("2026-01-06", "Savings", "100", "a in", category = "Y"),
                fin("2026-01-07", "Bank", "-100", "b", type = "transfer"),
            ),
            financisto,
        )

        // Row 2 is not a pair with row 3 (another moment) and is refused alone; row 4 has no row after it. Row 3 is a
        // plain income and the only thing written; "Cash", "Bank" and the category "X" were never created.
        result.failedLines() shouldBe listOf(2, 4)
        transactions().map { it.title to it.type } shouldBe listOf("a in" to TransactionType.INCOME)
        accountNames() shouldBe listOf("Savings", "Wallet")
        categoryNames() shouldBe listOf("Y")
        (storedState() - before.toSet()).size shouldBe 3 // the income, "Savings" and "Y": nothing else
    }
}
