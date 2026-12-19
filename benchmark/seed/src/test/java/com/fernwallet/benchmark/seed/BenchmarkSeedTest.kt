package com.fernwallet.benchmark.seed

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.backup.FernWalletCompleteData
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BenchmarkSeedTest {
    private val today = LocalDate.of(2026, 12, 8)
    private val wallet = BenchmarkSeed.generate(today)
    private val data = wallet.data
    private val settled = data.transactions.filter { it.dateTime != null }

    @Test
    fun `has the documented size`() {
        assertEquals(BenchmarkSeed.TRANSACTION_COUNT, settled.size)
        assertEquals(BenchmarkSeed.ACCOUNT_COUNT, data.accounts.size)
        assertEquals(BenchmarkSeed.CATEGORY_COUNT, data.categories.size)
        assertEquals(BenchmarkSeed.RULE_COUNT, data.plannedPaymentRules.size)
        assertEquals(BenchmarkSeed.RULE_COUNT * BenchmarkSeed.UPCOMING_PER_RULE, data.transactions.size - settled.size)
        assertEquals(setOf("USD", "EUR", "INR"), data.accounts.map { it.currency }.toSet())
    }

    @Test
    fun `is the same wallet every time`() {
        assertEquals(data, BenchmarkSeed.generate(today).data)
    }

    @Test
    fun `covers five years up to today and nothing later`() {
        val first = settled.minOf { it.dateTime!! }
        val last = settled.maxOf { it.dateTime!! }
        assertEquals(today.minusYears(5), first.atZone(ZoneOffset.UTC).toLocalDate())
        assertEquals(today, last.atZone(ZoneOffset.UTC).toLocalDate())
        assertTrue(last < today.atStartOfDay().toInstant(ZoneOffset.UTC).plusSeconds(3_600))
    }

    @Test
    fun `every row points at a row that exists`() {
        val accounts = data.accounts.map { it.id }.toSet()
        val categories = data.categories.map { it.id }.toSet()
        val rules = data.plannedPaymentRules.map { it.id }.toSet()
        data.transactions.forEach {
            assertTrue(it.accountId in accounts)
            assertTrue(it.toAccountId == null || it.toAccountId in accounts)
            assertTrue(it.categoryId == null || it.categoryId in categories)
            assertTrue(it.recurringRuleId == null || it.recurringRuleId in rules)
            assertTrue(it.amount > 0.0)
            if (it.type == TransactionType.TRANSFER) {
                assertTrue(it.toAccountId != null && it.toAccountId != it.accountId && (it.toAmount ?: 0.0) > 0.0)
            }
        }
        assertEquals(data.transactions.size, data.transactions.map { it.id }.toSet().size)
    }

    @Test
    fun `uses every transaction type and has titles to search for`() {
        assertEquals(TransactionType.entries.toSet(), settled.map { it.type }.toSet())
        assertTrue(settled.count { it.title == BenchmarkSeed.SEARCH_WORD } > 100)
    }

    // benchmark:macro (Journeys) looks for exactly these strings on screen.
    @Test
    fun `names are the ones the macrobenchmarks look for`() {
        assertEquals("Benchmark Account 01", BenchmarkSeed.accountName(0))
        assertEquals("Benchmark", BenchmarkSeed.WALLET_NAME)
        assertEquals("Coffee", BenchmarkSeed.SEARCH_WORD)
        assertEquals("Benchmark", data.settings.single().name)
        assertEquals("Benchmark Account 01", data.accounts.first().name)
    }

    // The macro APK deliberately doesn't depend on this module (it would carry the app's data layer),
    // so Journeys keeps its own copies of the strings. This fails if they drift apart.
    @Test
    fun `journeys use the same strings as the seed`() {
        val journeys = java.io.File("../macro/src/main/java/com/fernwallet/benchmark/macro/Journeys.kt").readText()
        assertTrue(journeys.contains("HOME_GREETING = \"Hi ${BenchmarkSeed.WALLET_NAME}\""))
        assertTrue(journeys.contains("FIRST_ACCOUNT = \"${BenchmarkSeed.accountName(0)}\""))
        assertTrue(journeys.contains("SEARCH_WORD = \"${BenchmarkSeed.SEARCH_WORD}\""))
    }

    @Test
    fun `survives the backup format`() {
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(data, json.decodeFromString<FernWalletCompleteData>(json.encodeToString(data)))
    }
}
