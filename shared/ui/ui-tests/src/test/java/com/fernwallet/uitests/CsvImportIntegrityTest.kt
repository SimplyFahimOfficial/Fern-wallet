package com.fernwallet.uitests

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import timber.log.Timber
import java.time.Instant

/**
 * The legacy CSV importer on a real database (PR-13 review): what a file may do to the wallet. A row is checked in full
 * before anything is created for it, a date is never moved or invented, only what was really saved is counted, and a
 * file of rejected rows writes nothing. Financisto's two-row transfers are in [CsvImportFinancistoTest].
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalStdlibApi::class)
class CsvImportIntegrityTest : CsvImportFixture() {

    // ---- No wallet changes from a row that fails ----

    @Test
    fun aRowThatFails_createsNoAccountAndNoCategory() {
        val result = import(
            file(
                row(type = "Transfer", amount = "50", toAccount = "Brand New", date = "2026-02-30 10:00:00"),
                row(account = "Other New", category = "New Category", date = "31/04/2026 10:00"),
                row(account = "Blank date", category = "Another", date = ""),
                row(title = "ok"),
            ),
            mapping,
        )

        result.failedLines() shouldBe listOf(2, 3, 4)
        transactions().map { it.title } shouldBe listOf("ok")
        accountNames() shouldBe listOf("Wallet")
        categoryNames() shouldBe emptyList()
        result.accountsImported shouldBe 0
        result.categoriesImported shouldBe 0
    }

    @Test
    fun aTransferWithoutADestinationOrToItself_isRejectedAndNeverCounted() {
        val result = import(
            file(
                row(title = "expense"),
                row(type = "Transfer", amount = "5", toAccount = "", title = "no destination"),
                row(type = "Transfer", amount = "5", toAccount = "wallet", title = "to itself"),
                row(type = "Transfer", amount = "5", toAccount = "Savings", title = "fine"),
            ),
            mapping,
        )

        result.transactionsImported shouldBe 2
        result.rowsFound shouldBe 4
        result.failedLines() shouldBe listOf(3, 4)
        transactions().map { it.title }.sortedBy { it ?: "" } shouldBe listOf("expense", "fine")
        // "Savings" exists only because a transfer to it was saved.
        accountNames() shouldBe listOf("Savings", "Wallet")
    }

    @Test
    fun anAmountThatIsNotARealNumber_isRejected() {
        val result = import(
            file(row(amount = "NaN"), row(amount = "Infinity"), row(amount = "1e999"), row(amount = "0"), row()),
            mapping,
        )

        result.transactionsImported shouldBe 1
        result.failedLines() shouldBe listOf(2, 3, 4, 5)
    }

    @Test
    fun theResultCountsOnlyWhatWasSaved() {
        val result = import(
            file(row(title = "a"), row(date = "nope"), row(title = "b"), row(account = "")),
            mapping,
        )

        transactions().size shouldBe 2
        result.transactionsImported shouldBe 2
        result.rowsFound shouldBe 4
        (result.rowsFound - result.transactionsImported) shouldBe result.failedRows.size
    }

    // ---- Dates ----

    @Test
    fun aDueDateWithoutADate_isImportedAlsoWhenTheFileHasASeparateTimeColumn() {
        val result = import(
            file(
                row(date = "", time = "12:30:00", due = "2026-03-01 08:00:00", title = "bill"),
                row(date = "", time = "12:30:00", title = "time only"),
                row(date = "2026-01-05", time = "10:00:00", title = "dated"),
            ),
            mapping,
        )

        result.failedLines() shouldBe listOf(3)
        val byTitle = transactions().associateBy { it.title }
        byTitle.getValue("bill").dateTime shouldBe null
        byTitle.getValue("bill").dueDate shouldBe Instant.parse("2026-03-01T08:00:00Z")
        byTitle.getValue("dated").dateTime shouldBe Instant.parse("2026-01-05T10:00:00Z")
    }

    @Test
    fun aDueDateThatCannotBeRead_rejectsTheRowInsteadOfDroppingTheDueDate() {
        val result = import(file(row(due = "2026-02-30 10:00:00")), mapping)

        result.failedLines() shouldBe listOf(2)
        transactions() shouldBe emptyList()
    }

    @Test
    fun aDateThatDoesNotExist_isRejectedNeverMovedToAnotherDay() {
        val impossible = listOf(
            "2026-02-30 10:00:00", // 30 February
            "31/04/2026 10:00", // 31 April
            "29/02/2026 10:00", // not a leap year
            "2026-01-05 24:00:00", // 24:00 is not a time of day
            "2026-00-10 10:00:00", // month 0
            "2026-01-05 10:61:00", // minute 61
        )
        val valid = mapOf(
            "29/02/2024 10:00" to "2024-02-29T10:00:00Z", // leap day
            "2026-01-31 23:59:59" to "2026-01-31T23:59:59Z",
            "30/04/2026 10:00" to "2026-04-30T10:00:00Z",
        )
        val result = import(
            file(*(impossible + valid.keys).map { row(date = it, title = it) }.toTypedArray()),
            mapping,
        )

        result.failedLines() shouldBe impossible.indices.map { it + 2 }
        transactions().associate { it.title to it.dateTime.toString() } shouldBe valid
    }

    @Test
    fun aPresetsOwnDateFormat_isStrictToo() {
        val result = import(
            file(row(date = "31/04/2026", title = "bad"), row(date = "30/04/2026", title = "good")),
            mapping.copy(dateOnlyFormat = "dd/MM/yyyy"),
        )

        result.failedLines() shouldBe listOf(2)
        transactions().map { it.title } shouldBe listOf("good")
    }

    // ---- The receiving amount of a transfer ----

    private fun transferTo(toAmount: String, title: String = "move") = row(
        type = "Transfer",
        amount = "50",
        toAccount = "Savings",
        toAmount = toAmount,
        title = title,
    )

    @Test
    fun aReceivingAmountThatIsNotARealAmount_rejectsTheRowAndNothingBeforeItIsLost() {
        val badAmounts = listOf("NaN", "Infinity", "-Infinity", "1e999", "0", "0.0", "-5", "abc", "12abc")
        val bad = badAmounts.map { transferTo(it, title = "bad $it") }
        val result = import(file(row(title = "first"), *bad.toTypedArray(), row(title = "last")), mapping)

        // Nothing threw: the rows before and after are saved, every bad transfer is listed.
        transactions().map { it.title }.sortedBy { it ?: "" } shouldBe listOf("first", "last")
        result.failedLines() shouldBe badAmounts.indices.map { it + 3 }
        result.transactionsImported shouldBe 2
        result.rowsFound shouldBe 2 + badAmounts.size
        // Only the supplied-and-wrong amounts are rejected: none of them created the destination either.
        accountNames() shouldBe listOf("Wallet")
    }

    @Test
    fun aMissingReceivingAmount_stillFallsBackToTheSendingAmount() {
        val result = import(
            file(
                transferTo("", title = "blank"),
                transferTo("   ", title = "spaces"),
                // fewer cells than the mapping has columns: the receiving amount column is not there at all
                listOf("Transfer", "50", "Wallet", "2026-01-05 10:00:00", "", "Savings").joinToString(","),
                transferTo("\"1,000.50\"", title = "thousands"), // quoted: the comma is part of the cell
                transferTo("42.5", title = "supplied"),
            ),
            mapping,
        )

        result.failedLines() shouldBe emptyList()
        result.transactionsImported shouldBe 5
        val all = transactions()
        // blank, spaces, and the row that stops before the receiving amount column (it has no title either)
        all.filter { it.title in setOf("blank", "spaces", null) }.map { it.toAmount } shouldBe listOf(50.0, 50.0, 50.0)
        val byTitle = all.associateBy { it.title }
        byTitle.getValue("thousands").toAmount shouldBe 1000.5
        byTitle.getValue("supplied").toAmount shouldBe 42.5
    }

    @Test
    fun aFormatWithoutAReceivingAmountColumn_keepsItsFallback() {
        val result = import(
            file(row(type = "Transfer", amount = "50", toAccount = "Savings", title = "t")),
            mapping.copy(toAmount = null),
        )

        result.failedLines() shouldBe emptyList()
        transactions().single().toAmount shouldBe 50.0
    }

    // ---- Names with spaces ----

    @Test
    fun aTransferToTheSameAccountWithSpacesAround_isRejectedWhicheverSideHasThem() {
        val result = import(
            file(
                row(type = "Transfer", account = "Cash ", toAccount = "Cash", category = "Moves", title = "a"),
                row(type = "Transfer", account = "Cash", toAccount = " Cash", category = "Moves", title = "b"),
                row(type = "Transfer", account = "  Wallet  ", toAccount = "wallet", category = "Moves", title = "c"),
            ),
            mapping,
        )

        result.failedLines() shouldBe listOf(2, 3, 4)
        transactions() shouldBe emptyList()
        accountNames() shouldBe listOf("Wallet")
        categoryNames() shouldBe emptyList()
    }

    @Test
    fun spacesAroundANameNeverCreateASecondAccountOrCategory() {
        import(
            file(
                row(account = " Wallet ", category = " Food ", title = "one"),
                row(account = "wallet", category = "food", title = "two"),
                row(account = "  New  ", category = "Rent", title = "three"),
                row(account = "New", category = " rent ", title = "four"),
            ),
            mapping,
        )

        accountNames() shouldBe listOf("New", "Wallet") // stored without the spaces, and only once
        categoryNames() shouldBe listOf("Food", "Rent")
        transactions().size shouldBe 4
    }

    // ---- Nothing is written that should not be ----

    @Test
    fun aFileOfOnlyRejectedRows_changesNothingInTheDatabase() {
        val before = storedState()
        val result = import(
            file(
                row(account = "New A", category = "New Cat", date = "2026-02-30 10:00:00"),
                transferTo("NaN"),
                transferTo("1e999"),
                row(type = "Transfer", account = "New B ", toAccount = "new b", category = "C2"),
                row(amount = "NaN", account = "New C", category = "C3"),
                row(account = "New D", category = "C4", date = ""),
                row(type = "Transfer", amount = "5", toAccount = "", account = "New E"),
            ),
            mapping,
        )

        result.transactionsImported shouldBe 0
        result.accountsImported shouldBe 0
        result.categoriesImported shouldBe 0
        result.failedLines() shouldBe (2..8).toList()
        storedState() shouldBe before
    }

    // ---- Logs ----

    @Test
    fun nothingTheFileContainsIsLogged() {
        val secrets = listOf("SECRET-TITLE", "SECRET-NOTE", "SECRET-ACCOUNT", "31/04/2099", "77777.77")
        val logged = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                logged += message
                t?.let { logged += it.toString() + it.stackTraceToString() }
            }
        }
        Timber.plant(tree)
        try {
            import(
                file(
                    row(date = "31/04/2099", title = "SECRET-TITLE", description = "SECRET-NOTE", amount = "77777.77"),
                    row(account = "SECRET-ACCOUNT", date = "garbage SECRET-NOTE"),
                    row(amount = "NaN SECRET-TITLE"),
                    row(),
                ),
                mapping.copy(dateOnlyFormat = "dd/MM/yyyy", dateTimeFormat = "dd/MM/yyyy HH:mm"),
            )
        } finally {
            Timber.uproot(tree)
        }

        secrets.forEach { secret -> logged.filter { secret in it } shouldBe emptyList() }
    }
}
