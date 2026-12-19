package com.fernwallet.importdata.csv

import android.net.Uri
import arrow.core.Either
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.data.file.FileSystem
import com.fernwallet.importdata.csv.domain.CSVImporterV2
import com.fernwallet.importdata.csv.domain.ImportPlan
import com.fernwallet.importdata.csv.domain.PlannedRow
import com.fernwallet.importdata.csv.domain.RejectedRow
import com.fernwallet.importdata.csv.domain.SAMPLE_SIZE
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class CSVViewModelTest {
    private val importer = mockk<CSVImporterV2>()
    private val fileSystem = mockk<FileSystem>()
    private lateinit var viewModel: CSVViewModel

    private val result = ImportResult(
        rowsFound = 2,
        transactionsImported = 2,
        accountsImported = 0,
        categoriesImported = 0,
        failedRows = persistentListOf(),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        io.mockk.every { fileSystem.read(any(), any()) } returns Either.Right("a,b,c\n1,2,3\n4,5,6\n")
        viewModel = CSVViewModel(fileSystem, importer, mockk(relaxed = true))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun plannedRow(line: Int) = PlannedRow(
        line = line,
        transaction = Transaction(
            accountId = UUID.randomUUID(),
            type = TransactionType.EXPENSE,
            amount = BigDecimal.ONE,
        ),
        date = LocalDateTime.of(2026, 1, 5, 10, 0),
        accountName = "Wallet", currency = "USD", toAccountName = null, toCurrency = null,
        categoryName = null, newAccountIds = emptySet(), newCategory = null, duplicate = null,
    )

    private val plan = ImportPlan(
        rowsFound = 3,
        rows = listOf(plannedRow(2), plannedRow(3)),
        rejected = listOf(RejectedRow(4, "Invalid amount 'x'", listOf("x"))),
        newAccounts = emptyList(),
        newCategories = emptyList(),
    )

    private fun awaitState(check: (UIState) -> Boolean): UIState {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            viewModel.uiState.let { if (check(it)) return it }
            Thread.sleep(10)
        }
        error("Timed out, state is ${viewModel.uiState}")
    }

    private fun review(): UIState.Review {
        viewModel.onEvent(CSVEvent.FilePicked(mockk<Uri>()))
        viewModel.onEvent(CSVEvent.Continue)
        return awaitState { it is UIState.Review } as UIState.Review
    }

    @Test
    fun `Continue shows the review and writes nothing`() {
        coEvery { importer.prepare(any(), any(), any(), any(), any()) } returns plan

        val review = review()

        review.plan shouldBe plan
        coVerify(exactly = 0) { importer.commit(any(), any(), any()) }
    }

    @Test
    fun `double tapping Confirm commits the selection once`() {
        coEvery { importer.prepare(any(), any(), any(), any(), any()) } returns plan
        coEvery { importer.commit(any(), any(), any()) } coAnswers {
            delay(300)
            result
        }
        review()

        viewModel.onEvent(CSVEvent.ConfirmImport)
        viewModel.onEvent(CSVEvent.ConfirmImport)

        awaitState { it is UIState.Result }
        Thread.sleep(500)
        coVerify(exactly = 1) { importer.commit(any(), any(), any()) }
        (viewModel.uiState as UIState.Result).importResult shouldBe result
    }

    @Test
    fun `excluded rows are passed to the commit`() {
        coEvery { importer.prepare(any(), any(), any(), any(), any()) } returns plan
        val excluded = slot<Set<Int>>()
        coEvery { importer.commit(any(), capture(excluded), any()) } returns result
        review()

        viewModel.onEvent(CSVEvent.ToggleRow(3))
        awaitState { (it as? UIState.Review)?.excludedLines == setOf(3) }
        viewModel.onEvent(CSVEvent.ConfirmImport)

        awaitState { it is UIState.Result }
        excluded.captured shouldBe setOf(3)
    }

    @Test
    fun `a failed commit goes back to the review and a retry commits once`() {
        coEvery { importer.prepare(any(), any(), any(), any(), any()) } returns plan
        coEvery { importer.commit(any(), any(), any()) } throws IOException("injected") andThen result
        review()

        viewModel.onEvent(CSVEvent.ConfirmImport)
        val failed = awaitState { it is UIState.Review && it.error != null } as UIState.Review
        failed.plan shouldBe plan

        viewModel.onEvent(CSVEvent.ConfirmImport)
        awaitState { it is UIState.Result }
        coVerify(exactly = 2) { importer.commit(any(), any(), any()) }
        (viewModel.uiState as UIState.Result).importResult shouldBe result
    }

    @Test
    fun `cancelling leaves nothing committed`() {
        coEvery { importer.prepare(any(), any(), any(), any(), any()) } returns plan
        review()

        viewModel.onEvent(CSVEvent.CancelImport)

        awaitState { it is UIState.Idle }
        coVerify(exactly = 0) { importer.commit(any(), any(), any()) }
    }

    @Test
    fun `a semicolon file keeps the decimal commas and the commas in its text`() {
        io.mockk.every { fileSystem.read(any(), any()) } returns
            Either.Right("Date;Title;Amount\n05/01/2026;Bread, milk;12,50\n06/01/2026;Rent;1.234,56\n")
        val rows = slot<List<CSVRow>>()
        coEvery { importer.prepare(capture(rows), any(), any(), any(), any()) } returns plan

        review()

        // Commas used to become spaces here, so "1.234,56" was read as 1.234.
        rows.captured.map { it.values } shouldBe listOf(
            listOf("Date", "Title", "Amount"),
            listOf("05/01/2026", "Bread, milk", "12,50"),
            listOf("06/01/2026", "Rent", "1.234,56"),
        )
    }

    private fun loadFile(rows: List<List<String>>) {
        val text = (listOf(HEADER) + rows).joinToString("\n") { it.joinToString(",") } + "\n"
        io.mockk.every { fileSystem.read(any(), any()) } returns Either.Right(text)
        viewModel.onEvent(CSVEvent.FilePicked(mockk<Uri>()))
        viewModel.onEvent(CSVEvent.MapAmount(important.amount.index, "Amount"))
        viewModel.onEvent(CSVEvent.MapToAmount(transfer.toAmount.index, "To Amount"))
    }

    private fun awaitSeparator(expected: Char?) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline && viewModel.fileDecimalSeparator() != expected) Thread.sleep(10)
        viewModel.fileDecimalSeparator() shouldBe expected
    }

    @Test
    fun `the amount preview reads like the import, decided by the whole file and not the sample`() = runTest {
        // Only row 25, beyond the 20 sampled, shows that a dot groups in this file.
        val rows = List(24) { row(type = "Expense", account = "Wallet", amount = "1.250") } +
            listOf(row(type = "Expense", account = "Wallet", amount = "1.234.567"))
        loadFile(rows)
        awaitSeparator(',')

        val sample = csv(*rows.toTypedArray()).drop(1).take(SAMPLE_SIZE)
        val preview = viewModel.amountStatus(sample, important.amount)
        val fixture = ImportFixture().apply { givenAccount("Wallet", "EUR") }
        val plan = fixture.importer.prepare(csv(*rows.toTypedArray()), important, transfer, optional) {}

        preview.sampleValues shouldBe plan.rows.take(SAMPLE_SIZE).map { it.transaction.amount.toDouble().toString() }
        preview.sampleValues.first() shouldBe "1250.0"
    }

    @Test
    fun `undecidable amounts don't fail the column, so the review can list them with the reason`() {
        // No file loaded: nothing decides the convention, as in a file of whole-euro amounts only.
        val status = viewModel.amountStatus(
            csv(row(type = "Expense", account = "Wallet", amount = "1.250")).drop(1),
            important.amount,
        )

        // Failed before, which disabled Continue with no word on why.
        status.success shouldBe true
        status.sampleValues shouldBe listOf("1.250: is ',' or '.' the decimal separator?")
    }

    @Test
    fun `changing a column mapping rebuilds the preview`() {
        val important = slot<ImportantFields>()
        coEvery { importer.prepare(any(), capture(important), any(), any(), any()) } returns plan
        review()
        important.captured.amount.index shouldBe -1

        viewModel.onEvent(CSVEvent.BackToMapping)
        awaitState { it is UIState.Idle }
        viewModel.onEvent(CSVEvent.MapAmount(2, "c"))
        viewModel.onEvent(CSVEvent.Continue)
        awaitState { it is UIState.Review }

        coVerify(exactly = 2) { importer.prepare(any(), any(), any(), any(), any()) }
        important.captured.amount.index shouldBe 2
    }
}
