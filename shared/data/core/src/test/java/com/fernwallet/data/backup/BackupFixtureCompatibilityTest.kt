package com.fernwallet.data.backup

import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.testResource
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

/**
 * Backups on disk, as older Fern versions wrote them. The files in `backups/fern-*` are committed by
 * `generate_fixtures.py` (UTF-16 for formats 2 and 3, UTF-8 and an image for 4, and the encrypted container), so
 * a change to the writer or the reader cannot quietly stop old files from opening: the files do not change with
 * the writer, and a fixture changes only with a format bump (docs/BACKUP_FORMAT.md).
 */
class BackupFixtureCompatibilityTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun wallet() = Wallet(tempFolder.newFolder(), statefulSharedPrefs())

    private fun fixture(name: String): ByteArray = testResource("backups/$name").readBytes()

    private val password = "fixture password 1".toCharArray()

    /** What the legacy file holds, as the app stores it: the reference every fixture must reproduce. */
    private suspend fun reference(): Wallet = wallet().also {
        it.useCase.importJson(testResource("backups/450-150.json").readText(Charsets.UTF_16), onProgress = {})
    }

    private suspend fun Wallet.sameRowsAs(reference: Wallet) {
        categories.findAll().toSet() shouldBe reference.categories.findAll().toSet()
        transactions.findAll().toSet() shouldBe reference.transactions.findAll().toSet()
        accounts.findAll().map { it.id }.toSet() shouldBe reference.accounts.findAll().map { it.id }.toSet()
        accounts.findAll().size shouldBe 3
        transactions.findAll().size shouldBe 117
    }

    @Test
    fun `the bare legacy file opens, with every row and no rates`() = runTest {
        val target = wallet()

        target.import(fixture("450-150.json")).failure shouldBe null

        target.sameRowsAs(reference())
        target.rates.findAllRates() shouldBe emptyList()
    }

    @Test
    fun `format 2 opens, with every row and no rates`() = runTest {
        val target = wallet()

        target.import(fixture("fern-v2.zip")).failure shouldBe null

        target.sameRowsAs(reference())
        target.rates.findAllRates() shouldBe emptyList()
    }

    @Test
    fun `format 3 opens, and its exchange rates keep their override and their date`() = runTest {
        val target = wallet()

        target.import(fixture("fern-v3.zip")).failure shouldBe null

        target.sameRowsAs(reference())
        val rates = target.rates.findAllRates().associateBy { it.currency }
        rates.keys shouldBe setOf("EUR", "INR")
        rates.getValue("EUR").rate shouldBe 0.9
        rates.getValue("EUR").manualOverride shouldBe true
        rates.getValue("EUR").updatedAt shouldBe Instant.ofEpochMilli(1764547200000)
        rates.getValue("INR").manualOverride shouldBe false
        rates.getValue("INR").updatedAt shouldBe null
    }

    @Test
    fun `format 4 opens, with its image, its preferences and its rates`() = runTest {
        val target = wallet()

        val result = target.import(fixture("fern-v4.zip"))

        result.failure shouldBe null
        target.sameRowsAs(reference())
        target.rates.findAllRates().size shouldBe 2
        val cash = target.accounts.findAll().first { it.name == "Cash" }
        File(cash.customLogoPath!!).isFile shouldBe true
        target.media.stored.size shouldBe 1
        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 15
        target.dataStore.snapshot()["appearance_v1"] shouldBe "v1;preset=Fern"
        target.dataStore.snapshot()["home_support_card_enabled"] shouldBe false
    }

    @Test
    fun `a password protected format 4 opens with its password only`() = runTest {
        val bytes = fixture("fern-v4-encrypted.fern")

        wallet().import(bytes).failure shouldBe ImportFailure.PASSWORD_REQUIRED
        wallet().import(bytes, "another password".toCharArray()).failure shouldBe
            ImportFailure.WRONG_PASSWORD_OR_CORRUPTED

        val target = wallet()
        target.import(bytes, password).failure shouldBe null
        target.sameRowsAs(reference())
        target.accounts.findAll().first { it.name == "Cash" }.customLogoPath shouldNotBe null
    }
}
