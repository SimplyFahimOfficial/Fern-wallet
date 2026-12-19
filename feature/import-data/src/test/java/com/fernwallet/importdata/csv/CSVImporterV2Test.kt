package com.fernwallet.importdata.csv

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.importdata.csv.domain.Duplicate
import com.fernwallet.importdata.csv.domain.ImportPlan
import com.fernwallet.importdata.csv.domain.decimalSeparatorOf
import com.fernwallet.importdata.csv.domain.parseAmount
import com.fernwallet.legacy.domain.pure.transaction.AccountValueFunctions
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

class CSVImporterV2Test {
    private val fixture = ImportFixture()

    private suspend fun balanceOf(accountId: UUID): BigDecimal =
        fixture.transactionDao.findAll()
            .map { with(fixture.transactionMapper) { it.toDomain() }.getOrNull()!! }
            .fold(BigDecimal.ZERO) { sum, trn -> sum + AccountValueFunctions.balance(trn, accountId) }

    // region Transfers
    @Test
    fun `USD 100 to INR 8,300 debits USD 100 and credits INR 8,300`() = runTest {
        val wallet = fixture.givenAccount("Wallet", "USD")
        val bank = fixture.givenAccount("Bank", "INR")

        val plan = fixture.prepare(
            row(type = "Transfer", account = "Wallet", amount = "100", toAccount = "Bank", toAmount = "8,300.00")
        )
        fixture.importer.commit(plan, emptySet()) {}

        val saved = fixture.transactionDao.findAll().single()
        saved.type shouldBe TransactionType.TRANSFER
        saved.accountId shouldBe wallet
        saved.amount shouldBe 100.0
        saved.toAccountId shouldBe bank
        saved.toAmount shouldBe 8300.0
        balanceOf(wallet).compareTo(BigDecimal(-100)) shouldBe 0
        balanceOf(bank).compareTo(BigDecimal(8300)) shouldBe 0
    }

    @Test
    fun `same-currency transfer without a destination amount uses the source amount`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        fixture.givenAccount("Savings", "USD")

        val plan = fixture.prepare(
            row(type = "Transfer", account = "Wallet", amount = "40", toAccount = "Savings")
        )

        plan.rejected.shouldBeEmpty()
        plan.rows.single().transaction.toAmount.compareTo(BigDecimal(40)) shouldBe 0
    }

    @Test
    fun `cross-currency transfer without a destination amount is rejected and creates no account`() = runTest {
        fixture.givenAccount("Wallet", "USD")

        val plan = fixture.prepare(
            row(type = "Transfer", account = "Wallet", amount = "40", toAccount = "Rupees", toCurrency = "INR")
        )

        plan.rows.shouldBeEmpty()
        plan.rejected.single().line shouldBe 2
        plan.rejected.single().reason shouldContain "USD to INR"
        plan.newAccounts.shouldBeEmpty()
    }

    @Test
    fun `a nonblank invalid destination amount is rejected with its line`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        fixture.givenAccount("Bank", "INR")

        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "1"),
            row(type = "Transfer", account = "Wallet", amount = "40", toAccount = "Bank", toAmount = "n/a"),
        )

        plan.rows.map { it.line } shouldBe listOf(2)
        plan.rejected.single().line shouldBe 3
        plan.rejected.single().reason shouldContain "n/a"
    }

    @Test
    fun `a transfer to the same account is rejected`() = runTest {
        fixture.givenAccount("Wallet", "USD")

        val plan = fixture.prepare(
            row(type = "Transfer", account = "Wallet", amount = "5", toAccount = "wallet")
        )

        plan.rows.shouldBeEmpty()
        plan.rejected.single().reason shouldContain "same account"
    }
    // endregion

    @Test
    fun `expenses and income import as before`() = runTest {
        val wallet = fixture.givenAccount("Wallet", "USD")

        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "-12.5", category = "Food", title = "Lunch"),
            row(type = "Income", account = "Wallet", amount = "100"),
        )
        val result = fixture.importer.commit(plan, emptySet()) {}

        result.transactionsImported shouldBe 2
        result.categoriesImported shouldBe 1
        balanceOf(wallet).compareTo(BigDecimal("87.5")) shouldBe 0
        fixture.transactionDao.findAll().first { it.title == "Lunch" }.amount shouldBe 12.5
    }

    @Test
    fun `nine valid rows and one invalid commit exactly nine and report the rejected line`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val rows = (1..10).map {
            row(
                date = "%02d/01/2026 10:00".format(it),
                type = "Expense",
                account = "Wallet",
                amount = if (it == 7) "oops" else "$it",
            )
        }

        val plan = fixture.prepare(*rows.toTypedArray())
        plan.rows shouldHaveSize 9
        plan.rejected.map { it.line } shouldBe listOf(8)

        val result = fixture.importer.commit(plan, emptySet()) {}
        fixture.transactionDao.findAll() shouldHaveSize 9
        result.transactionsImported shouldBe 9
        result.failedRows.map { it.index } shouldBe listOf(8)
    }

    // region Accounts and categories
    @Test
    fun `preparing and cancelling writes nothing`() = runTest {
        fixture.prepare(
            row(type = "Expense", account = "Brand New", currency = "EUR", amount = "3", category = "Fresh")
        )

        fixture.accountNames().shouldBeEmpty()
        fixture.categoryDao.findAll(false).shouldBeEmpty()
        fixture.transactionDao.findAll().shouldBeEmpty()
        fixture.runner.runs shouldBe 0
    }

    @Test
    fun `excluding the only row that needs a new account creates no account`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "3"),
            row(type = "Expense", account = "Brand New", amount = "4", category = "Fresh"),
        )
        plan.newAccounts shouldHaveSize 1

        val result = fixture.importer.commit(plan, excludedLines = setOf(3)) {}

        fixture.accountNames() shouldBe listOf("Wallet")
        fixture.categoryDao.findAll(false).shouldBeEmpty()
        result.accountsImported shouldBe 0
        result.categoriesImported shouldBe 0
        result.transactionsImported shouldBe 1
    }

    @Test
    fun `a new account used by two rows is created once and only while a row needs it`() = runTest {
        val plan = fixture.prepare(
            row(type = "Expense", account = "Brand New", amount = "4"),
            row(type = "Expense", account = "brand new", amount = "5"),
        )
        plan.newAccounts shouldHaveSize 1

        fixture.importer.commit(plan, excludedLines = setOf(2)) {}
        fixture.accountNames() shouldBe listOf("Brand New")
        fixture.transactionDao.findAll() shouldHaveSize 1
    }
    // endregion

    // region Duplicates
    @Test
    fun `identical purchases are flagged but both can be kept`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val coffee = row(type = "Expense", account = "Wallet", amount = "3", title = "Coffee")

        val plan = fixture.prepare(coffee, coffee)

        plan.rows[0].duplicate shouldBe null
        plan.rows[1].duplicate?.inFileLine shouldBe 2
        fixture.importer.commit(plan, emptySet()) {}
        fixture.transactionDao.findAll() shouldHaveSize 2
    }

    @Test
    fun `a row matching a transaction already in the wallet is flagged`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val coffee = row(type = "Expense", account = "Wallet", amount = "3", title = "Coffee")
        fixture.importer.commit(fixture.prepare(coffee), emptySet()) {}

        val plan = fixture.prepare(coffee)

        plan.rows.single().duplicate shouldBe Duplicate(inFileLine = null)
    }

    @Test
    fun `small crypto amounts are not mistaken for duplicates`() = runTest {
        fixture.givenAccount("Coins", "BTC")
        fun buy(amount: String) = row(type = "Expense", account = "Coins", amount = amount, title = "Buy")

        val plan = fixture.prepare(buy("0.001"), buy("0.004"), buy("0.0010"))

        plan.rows.map { it.duplicate } shouldBe listOf(null, null, Duplicate(inFileLine = 2))
    }

    @Test
    fun `a stored transfer without a destination amount matches the same transfer in the file`() = runTest {
        val wallet = fixture.givenAccount("Wallet", "USD")
        val savings = fixture.givenAccount("Savings", "USD")
        fixture.transactionDao.save(
            TransactionEntity(
                accountId = wallet,
                type = TransactionType.TRANSFER,
                amount = 100.0,
                toAccountId = savings,
                toAmount = null,
                dateTime = Instant.parse("2026-01-05T10:00:00Z"),
            )
        )

        val plan = fixture.prepare(
            row(type = "Transfer", account = "Wallet", amount = "100", toAccount = "Savings", toAmount = "100")
        )

        plan.rows.single().duplicate shouldBe Duplicate(inFileLine = null)
    }

    @Test
    fun `only the wallet around the file's dates is looked at, and matches in every range are found`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val old = row(date = "05/01/2020 10:00", type = "Expense", account = "Wallet", amount = "3", title = "Old")
        val recent = row(date = "05/01/2026 10:00", type = "Expense", account = "Wallet", amount = "4", title = "New")
        fixture.importer.commit(fixture.prepare(old, recent), emptySet()) {}
        fixture.clearQueriedRanges()

        val plan = fixture.prepare(old, recent)

        fixture.queriedRanges shouldHaveSize 2
        plan.rows.map { it.duplicate } shouldBe listOf(Duplicate(inFileLine = null), Duplicate(inFileLine = null))
    }
    // endregion

    // region Failure and retry
    @Test
    fun `a failure halfway leaves the wallet unchanged and a retry imports once`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val plan = fixture.prepare(
            *(1..4).map {
                row(
                    date = "0$it/01/2026 10:00",
                    type = "Expense",
                    account = "Wallet",
                    amount = "$it",
                    category = "Food",
                )
            }.toTypedArray(),
            row(type = "Expense", account = "Brand New", amount = "9"),
        )

        fixture.failNextTransactionSave()
        shouldThrow<IOException> { fixture.importer.commit(plan, emptySet()) {} }

        fixture.accountNames() shouldBe listOf("Wallet")
        fixture.categoryDao.findAll(false).shouldBeEmpty()
        fixture.transactionDao.findAll().shouldBeEmpty()

        fixture.failNextTransactionSave(false)
        val result = fixture.importer.commit(plan, emptySet()) {}

        fixture.transactionDao.findAll() shouldHaveSize 5
        fixture.accountNames() shouldBe listOf("Wallet", "Brand New")
        fixture.categoryDao.findAll(false) shouldHaveSize 1
        result.transactionsImported shouldBe 5
        result.accountsImported shouldBe 1
        result.categoriesImported shouldBe 1
    }
    // endregion

    // region Number and date formats
    private fun amounts(plan: ImportPlan) = plan.rows.map { it.transaction.amount.toDouble() }

    @Test
    fun `decimal-comma and space-grouped amounts keep their value`() = runTest {
        fixture.givenAccount("Wallet", "EUR")

        val plan = fixture.prepare(
            // Read as 1250, 1.23456 and 1.23456 before.
            row(type = "Expense", account = "Wallet", amount = "12,50"),
            row(type = "Expense", account = "Wallet", amount = "1 234,56"),
            row(type = "Expense", account = "Wallet", amount = "1.234,56"),
            // Ambiguous alone; the file's other amounts use a decimal comma, so it is 1.25.
            row(type = "Expense", account = "Wallet", amount = "1,250"),
        )

        plan.rejected.shouldBeEmpty()
        amounts(plan) shouldBe listOf(12.5, 1234.56, 1234.56, 1.25)
    }

    @Test
    fun `decimal-point files read as before`() = runTest {
        fixture.givenAccount("Wallet", "USD")

        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "1,250"),
            row(type = "Expense", account = "Wallet", amount = "$1,234.56"),
            row(type = "Expense", account = "Wallet", amount = "-45.00"),
            // Read as 1.234 before.
            row(type = "Expense", account = "Wallet", amount = "1 234.56"),
        )

        amounts(plan) shouldBe listOf(1250.0, 1234.56, 45.0, 1234.56)
    }

    @Test
    fun `repeated grouping tells the convention, so a lone dot before three digits groups`() = runTest {
        fixture.givenAccount("Wallet", "EUR")

        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "1.234.567"),
            // Read as 1.25 before: the row above shows that a dot groups in this file.
            row(type = "Expense", account = "Wallet", amount = "1.250"),
        )

        plan.rejected.shouldBeEmpty()
        amounts(plan) shouldBe listOf(1234567.0, 1250.0)
    }

    @Test
    fun `an amount no row of the file can decide is refused, with the reason, never guessed`() = runTest {
        fixture.givenAccount("Wallet", "EUR")

        // 1250 in a German export, 1.25 in a file with three decimals: nothing in the file says which.
        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "1.250"),
            row(type = "Expense", account = "Wallet", amount = "45"),
        )

        amounts(plan) shouldBe listOf(45.0)
        plan.rejected.single().line shouldBe 2
        plan.rejected.single().reason shouldContain "decimal separator"
    }

    @Test
    fun `a file whose amounts disagree refuses only the ones it can't decide`() = runTest {
        fixture.givenAccount("Wallet", "EUR")

        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "12,50"),
            row(type = "Expense", account = "Wallet", amount = "3.75"),
            row(type = "Expense", account = "Wallet", amount = "2,300"),
        )

        amounts(plan) shouldBe listOf(12.5, 3.75)
        plan.rejected.single().line shouldBe 4
    }

    @Test
    fun `malformed amounts are refused, not read as other numbers`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        val malformed = listOf("1.500.50", "1e5", "1.5E3", "12a34", "1,2,3.4", "12 34", "1..5")

        val plan = fixture.prepare(
            *malformed.map { row(type = "Expense", account = "Wallet", amount = it) }.toTypedArray(),
            row(type = "Expense", account = "Wallet", amount = "USD 1,234.56"),
            row(type = "Expense", account = "Wallet", amount = "(9.99)"),
        )

        // Before, "1.500.50" was 1.5, "1e5" 15, "12a34" 1234 and "1.5E3" 1.53.
        plan.rejected.map { it.line } shouldBe (2..malformed.size + 1).toList()
        plan.rejected.forEach { it.reason shouldContain "Invalid amount" }
        amounts(plan) shouldBe listOf(1234.56, 9.99)
    }

    @Test
    fun `a malformed or undecidable receiving amount refuses the transfer`() = runTest {
        fixture.givenAccount("Wallet", "USD")
        fixture.givenAccount("Bank", "INR")

        val plan = fixture.prepare(
            row(type = "Transfer", account = "Wallet", amount = "100", toAccount = "Bank", toAmount = "8.300.5"),
            row(type = "Transfer", account = "Wallet", amount = "100", toAccount = "Bank", toAmount = "8,300"),
        )

        plan.rows.shouldBeEmpty()
        plan.rejected.map { it.line } shouldBe listOf(2, 3)
        plan.rejected.forEach { it.reason shouldContain "Invalid destination amount" }
        plan.rejected[1].reason shouldContain "decimal separator"
    }

    @Test
    fun `Arabic digits and decimal separator, also before the first digit`() = runTest {
        fixture.givenAccount("Wallet", "EGP")

        val plan = fixture.prepare(
            row(type = "Expense", account = "Wallet", amount = "١٢٫٥"),
            // Read as 50 in the first version of this fix: the leading '٫' was dropped.
            row(type = "Expense", account = "Wallet", amount = "٫٥٠"),
        )

        plan.rejected.shouldBeEmpty()
        amounts(plan) shouldBe listOf(12.5, 0.5)
    }

    @Test
    fun `the multiplier moves the decimal point exactly`() = runTest {
        fixture.givenAccount("Wallet", "USD")

        val plan = fixture.importer.prepare(
            csv(
                row(type = "Expense", account = "Wallet", amount = "115"),
                row(type = "Expense", account = "Wallet", amount = "1005"),
            ),
            important.copy(amount = important.amount.copy(metadata = -100)),
            transfer,
            optional,
        ) {}

        // 115 * 0.01 is 1.1500000000000001 in Double.
        amounts(plan) shouldBe listOf(1.15, 10.05)
    }

    @Test
    fun `the mapping preview reads every amount as the import does`() = runTest {
        fixture.givenAccount("Wallet", "EUR")
        val amountsInFile = listOf("12,50", "1,250", "1.234.567", "7")
        val file = csv(*amountsInFile.map { row(type = "Expense", account = "Wallet", amount = it) }.toTypedArray())

        val plan = fixture.importer.prepare(file, important, transfer, optional) {}
        // What CSVViewModel shows for the amount column.
        val separator = file.drop(1).decimalSeparatorOf(important.amount, transfer.toAmount)
        val preview = amountsInFile.map { parseAmount(it, important.amount.metadata, separator) }

        preview shouldBe amounts(plan)
        preview shouldBe listOf(12.5, 1.25, 1234567.0, 7.0)
    }

    @Test
    fun `a year-first date is read year, month, day with the default day-first setting`() = runTest {
        fixture.givenAccount("Wallet", "USD")

        val plan = fixture.prepare(row(date = "2026-05-01", type = "Expense", account = "Wallet", amount = "1"))

        // Read as 5 January before (yyyy-dd-MM).
        plan.rows.single().date shouldBe LocalDateTime.of(2026, 5, 1, 0, 0)
    }
    // endregion
}
