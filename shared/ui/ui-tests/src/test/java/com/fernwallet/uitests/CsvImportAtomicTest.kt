package com.fernwallet.uitests

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.data.DataObserver
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.legacy.domain.deprecated.logic.csv.CSVImporter
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.spyk
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/**
 * FIN-05: the legacy CSV importer (the ten app presets and Fern's own file) writes everything in one database
 * transaction. It used to save row by row, so an error, a cancellation or a killed process left a part of the file in
 * the wallet, with the accounts and categories created for it.
 */
@RunWith(AndroidJUnit4::class)
class CsvImportAtomicTest : CsvImportFixture() {

    private fun importer(transactions: TransactionRepository = transactionRepository) = CSVImporter(
        settingsDao = db.settingsDao,
        accountDao = db.accountDao,
        categoryRepository = categoryRepository,
        transactionRepository = transactions,
        transactionMapper = transactionMapper,
        accountRepository = accountRepository,
        currencyRepository = currencies,
        timeConverter = TestTimeConverter(),
        transactionRunner = RoomDbTransactionRunner(db),
        dataObserver = DataObserver(),
    )

    // Every row brings its own account and category, so a partial import would leave all of them behind.
    private val csv = file(
        row(account = "Bank A", category = "Food", title = "one"),
        row(account = "Bank B", category = "Travel", title = "two"),
        row(account = "Bank C", category = "Fun", title = "three"),
        row(account = "Bank D", category = "Rent", title = "four"),
    )

    @Test
    fun anErrorAtTheThirdRow_leavesTheWalletAsItWas() {
        val before = storedState()
        var saves = 0
        val failing = spyk(transactionRepository)
        coEvery { failing.save(any()) } coAnswers {
            if (++saves == 3) throw IOException("disk full") else callOriginal()
        }

        runBlocking { shouldThrow<IOException> { importer(failing).import(csv, mapping) {} } }

        saves shouldBe 3
        storedState() shouldBe before
        accountNames() shouldBe listOf("Wallet")
        categoryNames() shouldBe emptyList()
        transactions() shouldBe emptyList()
    }

    @Test
    fun aCancellationWhileSaving_leavesTheWalletAsItWas() {
        val before = storedState()
        var reachedTheSaves = false

        runBlocking {
            val job = launch {
                // Progress is reported before each row: the import is cancelled once it is saving, half way through.
                importer().import(csv, mapping) { progress ->
                    if (progress > 0.7) {
                        reachedTheSaves = true
                        cancel()
                    }
                }
            }
            job.join()
            job.isCancelled shouldBe true
        }

        reachedTheSaves shouldBe true
        storedState() shouldBe before
    }

    @Test
    fun aFileThatImportsCompletely_isCommittedWithEverythingItCreated() {
        val result = runBlocking { importer().import(csv, mapping) {} }

        result.transactionsImported shouldBe 4
        result.accountsImported shouldBe 4
        result.categoriesImported shouldBe 4
        accountNames() shouldBe listOf("Bank A", "Bank B", "Bank C", "Bank D", "Wallet")
        transactions().size shouldBe 4
    }
}
