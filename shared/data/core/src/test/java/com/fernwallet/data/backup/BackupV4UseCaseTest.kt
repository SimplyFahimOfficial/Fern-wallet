package com.fernwallet.data.backup

import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.time.Instant

/** Format 4 through the use case: images, preferences, encryption, and what a failed restore leaves behind. */
class BackupV4UseCaseTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val logoBytes = pngOf(16, 16)
    private val backgroundBytes = jpegOf(64, 32)

    private fun wallet(
        sharedPrefs: SharedPrefs = statefulSharedPrefs(),
        configure: Wallet.() -> Unit = {},
    ) = Wallet(tempFolder.newFolder(), sharedPrefs).apply(configure)

    /** Two accounts: one with both images, one plain; a category, transactions, a rate and settings. */
    private suspend fun Wallet.seed(): AccountEntity {
        val logo = media.add("logo-1.png", logoBytes)
        val background = media.add("bg-1.jpg", backgroundBytes)
        val withImages = AccountEntity(
            name = "Bank",
            currency = "EUR",
            color = 1,
            customLogoPath = logo,
            backgroundImagePath = background,
            backgroundStyle = "Image",
            backgroundDesign = "navy_navy",
            logoKey = "bank",
        )
        val plain = AccountEntity(name = "Cash", currency = "EUR", color = 2)
        accounts.saveMany(listOf(withImages, plain))
        val category = CategoryEntity(name = "Food", color = 3)
        categories.save(category)
        transactions.saveMany(
            listOf(
                TransactionEntity(
                    accountId = withImages.id,
                    type = TransactionType.EXPENSE,
                    amount = 12.5,
                    categoryId = category.id,
                    title = "Lunch ☕",
                    dateTime = Instant.parse("2026-12-01T10:00:00Z")
                ),
                TransactionEntity(
                    accountId = plain.id,
                    type = TransactionType.INCOME,
                    amount = 100.0,
                    dateTime = Instant.parse("2026-12-02T10:00:00Z")
                ),
            )
        )
        rates.saveMany(
            listOf(
                ExchangeRateEntity(
                    "EUR",
                    "USD",
                    1.08,
                    manualOverride = true,
                    updatedAt = Instant.parse("2026-12-01T10:00:00Z")
                )
            )
        )
        settings.save(SettingsEntity(theme = Theme.DARK, currency = "EUR", bufferAmount = 0.0, name = "Me"))
        sharedPrefs.putInt(SharedPrefs.START_DATE_OF_MONTH, 15)
        sharedPrefs.putBoolean(SharedPrefs.HIDE_INCOME, true)
        dataStore.putString("appearance_v1", "v1;preset=Fern")
        dataStore.putBoolean("feature_compact_account_ui", true)
        dataStore.putBoolean("home_support_card_enabled", false)
        return withImages
    }

    private fun json(bytes: ByteArray): String = String(contentsOf(bytes).jsonBytes(), Charsets.UTF_8)

    // region what is written

    @Test
    fun `a format 4 export is UTF-8 JSON first, then the images, with names instead of paths`() = runTest {
        val source = wallet()
        source.seed()

        val bytes = source.export()

        val contents = contentsOf(bytes)
        contents.utf8 shouldBe true
        contents.media.keys shouldBe setOf("media/logo-1.png", "media/bg-1.jpg")
        contents.media["media/logo-1.png"]!!.contentEquals(logoBytes) shouldBe true
        val text = json(bytes)
        text shouldContain "\"formatVersion\":4"
        text shouldContain "\"customLogoPath\":\"media/logo-1.png\""
        text shouldContain "\"backgroundImagePath\":\"media/bg-1.jpg\""
        // No path of this device leaves it.
        text shouldNotContain source.media.dir.path
    }

    @Test
    fun `the previous exporter still writes the old format - UTF-16, one entry, no images, no new keys`() = runTest {
        val source = wallet()
        source.seed()

        val bytes = source.export(BackupExportOptions(format = BackupFormat.PREVIOUS))

        val contents = contentsOf(bytes)
        contents.utf8 shouldBe false
        contents.media shouldBe emptyMap()
        val text = BackupArchive.decode(contents.json, contents.jsonLength)
        text shouldContain "\"formatVersion\":3" // it has a rate
        text shouldNotContain "dataStorePrefs"
        text shouldNotContain SharedPrefs.START_DATE_OF_MONTH
        text shouldNotContain "\"media/" // paths stay the device's own, as they always were
        // The same JSON as always: a reader of the old format can use the file.
        text shouldBe source.useCase.generateJsonBackup()
    }

    @Test
    fun `a previous format file restores here, with the images as the paths it carries`() = runTest {
        val source = wallet()
        val seeded = source.seed()
        val legacy = source.export(BackupExportOptions(format = BackupFormat.PREVIOUS))
        val target = wallet()

        target.import(legacy).failure shouldBe null

        // Format 3 never had images in the file: the paths are kept as they were, as before.
        target.accounts.findAll().first { it.name == "Bank" }.customLogoPath shouldBe seeded.customLogoPath
        target.media.stored shouldBe emptyList()
    }

    @Test
    fun `an image that is gone at export time is dropped from the account, not left dangling`() = runTest {
        val source = wallet()
        val seeded = source.seed()
        File(seeded.customLogoPath!!).delete()

        val bytes = source.export()

        contentsOf(bytes).media.keys shouldBe setOf("media/bg-1.jpg")
        json(bytes) shouldNotContain "customLogoPath"
    }

    @Test
    fun `a path that is not one of the app's images is never read or exported`() = runTest {
        val source = wallet()
        val outside = tempFolder.newFile("secret.png").also { it.writeBytes(logoBytes) }
        source.accounts.save(AccountEntity(name = "Evil", color = 0, customLogoPath = outside.absolutePath))

        val bytes = source.export()

        contentsOf(bytes).media shouldBe emptyMap()
        json(bytes) shouldNotContain "secret.png"
    }

    // endregion

    // region restore

    @Test
    fun `everything comes back on an empty install - rows, rates, preferences and images`() = runTest {
        val source = wallet()
        source.seed()
        val target = wallet()

        val result = target.import(source.export())

        result.failure shouldBe null
        result.accountsImported shouldBe 2
        result.transactionsImported shouldBe 2
        val bank = target.accounts.findAll().first { it.name == "Bank" }

        // Same accounts (the importer fills in the appearance defaults); the image paths are the new device's.
        fun AccountEntity.identity() = listOf(id, name, currency, color, logoKey, backgroundStyle, backgroundDesign)
        target.accounts.findAll().map { it.identity() }.toSet() shouldBe
            source.accounts.findAll().map { it.identity() }.toSet()
        File(bank.customLogoPath!!).readBytes().contentEquals(logoBytes) shouldBe true
        File(bank.backgroundImagePath!!).readBytes().contentEquals(backgroundBytes) shouldBe true
        File(bank.customLogoPath!!).parentFile shouldBe target.media.dir
        target.transactions.findAll().toSet() shouldBe source.transactions.findAll().toSet()
        target.categories.findAll() shouldBe source.categories.findAll()
        target.rates.findAllRates() shouldBe source.rates.findAllRates()
        target.settings.findAll() shouldBe source.settings.findAll()
        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 15
        target.sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false) shouldBe true
        target.dataStore.snapshot() shouldBe mapOf(
            "appearance_v1" to "v1;preset=Fern",
            "feature_compact_account_ui" to true,
            "home_support_card_enabled" to false,
        )
    }

    @Test
    fun `restoring twice gives each account its own image files`() = runTest {
        val source = wallet()
        source.seed()
        val bytes = source.export()
        val target = wallet()

        target.import(bytes)
        val first = target.accounts.findAll().first { it.name == "Bank" }.customLogoPath
        target.import(bytes)

        target.accounts.findAll().first { it.name == "Bank" }.customLogoPath shouldNotBe first
        File(first!!).exists() shouldBe true // the old one stays: Undo's copy still points at it
    }

    @Test
    fun `two accounts that share one image entry get a file each`() = runTest {
        val source = wallet()
        val logo = source.media.add("shared.png", logoBytes)
        source.accounts.saveMany(
            listOf(
                AccountEntity(name = "A", color = 0, customLogoPath = logo),
                AccountEntity(name = "B", color = 0, customLogoPath = logo)
            )
        )
        val target = wallet()

        target.import(source.export()).failure shouldBe null

        target.accounts.findAll().mapNotNull { it.customLogoPath }.toSet().size shouldBe 2
    }

    @Test
    fun `references that don't name an entry of the file become no image`() = runTest {
        val target = wallet()
        val data = FernWalletCompleteDataBuilder.withAccounts(
            AccountEntity(name = "Absolute", color = 0, customLogoPath = "/data/user/0/app/files/account_media/x.png"),
            AccountEntity(name = "Traversal", color = 0, customLogoPath = "media/../../x.png"),
            AccountEntity(
                name = "Missing",
                color = 0,
                customLogoPath = "media/nothere.png",
                backgroundImagePath = "media/alsonot.jpg"
            ),
        )

        target.import(backup4Of(data)).failure shouldBe null

        target.accounts.findAll().forEach {
            it.customLogoPath shouldBe null
            it.backgroundImagePath shouldBe null
        }
        target.media.stored shouldBe emptyList()
    }

    @Test
    fun `an image that can't be decoded refuses the whole restore, with nothing written`() = runTest {
        val source = wallet()
        source.seed()
        val bytes = source.export()
        val target = wallet { sharedPrefs.putInt(SharedPrefs.START_DATE_OF_MONTH, 3) }
        target.accounts.save(AccountEntity(name = "Mine", color = 0))
        target.media.rejects = { it.contentEquals(backgroundBytes) } // the logo is stored first, then this fails

        val result = target.import(bytes)

        result.failure shouldBe ImportFailure.CORRUPTED
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
        target.media.files() shouldBe emptySet() // the logo that was stored is removed again
        target.snapshots.latest() shouldBe null
        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 3
        target.dataStore.snapshot() shouldBe emptyMap()
    }

    @Test
    fun `a failure while saving removes the stored images and the copy, and changes no preference`() = runTest {
        val source = wallet()
        source.seed()
        val bytes = source.export()
        val target = Wallet(
            tempFolder.newFolder(),
            accountWriter = { fake ->
                object : com.fernwallet.data.db.dao.write.WriteAccountDao by fake {
                    override suspend fun saveMany(values: List<AccountEntity>) = error("disk full")
                }
            },
        )
        target.accounts.save(AccountEntity(name = "Mine", color = 0))
        target.sharedPrefs.putInt(SharedPrefs.START_DATE_OF_MONTH, 3)

        val result = target.import(bytes)

        result.failure shouldBe ImportFailure.SAVE_FAILED
        result.canUndo shouldBe false
        target.media.files() shouldBe emptySet()
        target.media.stored.size shouldBe 2
        target.media.discarded.toSet() shouldBe target.media.stored.toSet()
        target.snapshots.latest() shouldBe null
        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 3
        target.dataStore.snapshot() shouldBe emptyMap()
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
    }

    @Test
    fun `a backup from a newer format is refused, also inside a ZIP`() = runTest {
        val target = wallet()

        target.import(backup4Of("""{"formatVersion":5,"accounts":[]}""")).failure shouldBe ImportFailure.NEWER_VERSION
        target.accounts.findAll() shouldBe emptyList()
    }

    @Test
    fun `a file that runs out of memory while it is read is TOO_LARGE, not a crash`() = runTest {
        val target = wallet()
        val oom = object : InputStream() {
            override fun read(): Int = throw OutOfMemoryError()
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw OutOfMemoryError()
        }

        target.useCase.importBackup(oom).failure shouldBe ImportFailure.TOO_LARGE
    }

    @Test
    fun `broken JSON in a valid ZIP is CORRUPTED`() = runTest {
        wallet().import(backup4Of("""{"accounts":[{"name":""")).failure shouldBe ImportFailure.CORRUPTED
    }

    // endregion

    // region undo

    @Test
    fun `undo puts back rows, preferences and the DataStore exactly, also an unset one`() = runTest {
        val source = wallet()
        source.seed()
        val bytes = source.export()
        val target = wallet { sharedPrefs.putInt(SharedPrefs.START_DATE_OF_MONTH, 3) }
        target.accounts.save(AccountEntity(name = "Mine", color = 0))
        target.dataStore.putBoolean("feature_compact_account_ui", false)
        target.dataStore.putString("appearance_v1", "v1;preset=Mono")
        // The wallet has no "support card" setting at all.
        val before = target.dataStore.snapshot()
        val accountsBefore = target.accounts.findAll()

        val result = target.import(bytes)
        result.canUndo shouldBe true
        target.dataStore.snapshot().keys shouldBe before.keys + "home_support_card_enabled"

        target.useCase.undoLastImport() shouldBe true

        target.accounts.findAll() shouldBe accountsBefore
        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 3
        target.dataStore.snapshot() shouldBe before
    }

    @Test
    fun `undo finds the images of the wallet it goes back to, and they are the same files`() = runTest {
        val target = wallet()
        val mine = target.seed()
        val source = wallet()
        source.accounts.save(AccountEntity(name = "Other", color = 0))

        target.import(source.export()).canUndo shouldBe true
        File(mine.customLogoPath!!).exists() shouldBe true // a restore never deletes the files Undo needs
        target.useCase.undoLastImport() shouldBe true

        target.accounts.findAll().first { it.name == "Bank" }.customLogoPath shouldBe mine.customLogoPath
    }

    // endregion

    // region preferences

    @Test
    fun `values that are not valid preferences are ignored`() = runTest {
        val target = wallet()
        val data = FernWalletCompleteDataBuilder.withPrefs(
            shared = hashMapOf(
                SharedPrefs.START_DATE_OF_MONTH to "99",
                SharedPrefs.HIDE_INCOME to "maybe",
                SharedPrefs.CATEGORY_SORT_ORDER to "-4",
            ),
            dataStore = hashMapOf(
                "appearance_v1" to "bad\u0000value",
                "feature_compact_account_ui" to "yes",
                "feature_not_a_feature" to "true",
                "github_backup_pat" to "ghp_secret",
                "disclaimer_accepted" to "true",
            ),
        )

        target.import(backup4Of(data)).failure shouldBe null

        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 1
        target.sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false) shouldBe false
        target.dataStore.snapshot() shouldBe emptyMap()
    }

    @Test
    fun `the export never reads keys outside the allow-list from the DataStore`() = runTest {
        val source = wallet()
        source.dataStore.putString("github_backup_pat", "ghp_secret_token")
        source.dataStore.putBoolean("disclaimer_accepted", true)
        source.dataStore.putString("appearance_v1", "v1;preset=Fern")

        val text = json(source.export())

        text shouldNotContain "ghp_secret_token"
        text shouldNotContain "disclaimer_accepted"
        text shouldContain "appearance_v1"
    }

    @Test
    fun `a backup can turn the app lock on but never off, and restores no other security setting`() = runTest {
        val target = wallet(
            statefulSharedPrefs(SharedPrefs.APP_LOCK_ENABLED to true, SharedPrefs.BLOCK_SCREENSHOTS to true)
        )
        val data = FernWalletCompleteDataBuilder.withPrefs(
            shared = hashMapOf(
                SharedPrefs.APP_LOCK_ENABLED to "false",
                SharedPrefs.BLOCK_SCREENSHOTS to "false",
                SharedPrefs.APP_LOCK_TIMEOUT_SECONDS to "86400",
            ),
            dataStore = null,
        )

        target.import(backup4Of(data)).failure shouldBe null

        target.sharedPrefs.getBoolean(SharedPrefs.APP_LOCK_ENABLED, false) shouldBe true
        target.sharedPrefs.getBoolean(SharedPrefs.BLOCK_SCREENSHOTS, false) shouldBe true
        target.sharedPrefs.getInt(SharedPrefs.APP_LOCK_TIMEOUT_SECONDS, -1) shouldBe -1
    }

    @Test
    fun `a file without preferences leaves the wallet's own alone`() = runTest {
        val target = wallet { sharedPrefs.putInt(SharedPrefs.START_DATE_OF_MONTH, 9) }
        target.dataStore.putBoolean("feature_compact_account_ui", true)

        target.import(backup4Of("""{"formatVersion":4,"accounts":[]}""")).failure shouldBe null

        target.sharedPrefs.getInt(SharedPrefs.START_DATE_OF_MONTH, 1) shouldBe 9
        target.dataStore.snapshot() shouldBe mapOf("feature_compact_account_ui" to true)
    }

    // endregion

    // region encryption

    private val password = "correct horse battery staple".toCharArray()

    @Test
    fun `an encrypted export is not readable without the password and restores with it`() = runTest {
        val source = wallet()
        source.seed()

        val encrypted = source.export(BackupExportOptions(password = password))

        BackupCrypto.isEncrypted(encrypted) shouldBe true
        String(encrypted, Charsets.ISO_8859_1) shouldNotContain "Lunch"
        String(encrypted, Charsets.ISO_8859_1) shouldNotContain "Bank"
        val target = wallet()
        target.import(encrypted, password).failure shouldBe null
        target.transactions.findAll().size shouldBe 2
        File(target.accounts.findAll().first { it.name == "Bank" }.customLogoPath!!).readBytes()
            .contentEquals(logoBytes) shouldBe true
    }

    @Test
    fun `the previous format can be password protected too`() = runTest {
        val source = wallet()
        source.seed()
        val encrypted = source.export(BackupExportOptions(format = BackupFormat.PREVIOUS, password = password))
        val target = wallet()

        target.import(encrypted, password).failure shouldBe null

        target.accounts.findAll().size shouldBe 2
    }

    @Test
    fun `an encrypted file without a password asks for one and reads nothing`() = runTest {
        val source = wallet()
        source.seed()
        val target = wallet()

        target.import(source.export(BackupExportOptions(password = password))).failure shouldBe
            ImportFailure.PASSWORD_REQUIRED

        target.accounts.findAll() shouldBe emptyList()
    }

    @Test
    fun `a wrong password changes nothing`() = runTest {
        val source = wallet()
        source.seed()
        val encrypted = source.export(BackupExportOptions(password = password))
        val target = wallet()
        target.accounts.save(AccountEntity(name = "Mine", color = 0))

        val result = target.import(encrypted, "wrong password".toCharArray())

        result.failure shouldBe ImportFailure.WRONG_PASSWORD_OR_CORRUPTED
        target.accounts.findAll().map { it.name } shouldBe listOf("Mine")
        target.snapshots.latest() shouldBe null
        target.media.stored shouldBe emptyList()
        target.dataStore.snapshot() shouldBe emptyMap()
    }

    @Test
    fun `a tampered encrypted file is rejected before anything is restored`() = runTest {
        val source = wallet()
        source.seed()
        val encrypted = source.export(BackupExportOptions(password = password))
        val target = wallet()

        // Header, middle and last byte (the tag).
        listOf(10, 30, encrypted.size / 2, encrypted.size - 1).forEach { at ->
            val tampered = encrypted.copyOf().also { it[at] = (it[at].toInt() xor 0x40).toByte() }
            target.import(tampered, password).failure shouldNotBe null
        }

        target.accounts.findAll() shouldBe emptyList()
        target.snapshots.latest() shouldBe null
        target.media.stored shouldBe emptyList()
    }

    @Test
    fun `an unencrypted file still restores when a password is given`() = runTest {
        val source = wallet()
        source.seed()
        val target = wallet()

        target.import(source.export(), password).failure shouldBe null
    }

    // endregion
}

/** Small backups written by hand: only what a test is about. */
internal object FernWalletCompleteDataBuilder {
    private val json = com.fernwallet.base.di.KotlinxSerializationModule.provideJson()

    fun withAccounts(vararg accounts: AccountEntity): String =
        json.encodeToString(
            FernWalletCompleteData.serializer(),
            FernWalletCompleteData(formatVersion = 4, accounts = accounts.toList())
        )

    fun withPrefs(shared: HashMap<String, String>, dataStore: HashMap<String, String>?): String =
        json.encodeToString(
            FernWalletCompleteData.serializer(),
            FernWalletCompleteData(formatVersion = 4, sharedPrefs = shared, dataStorePrefs = dataStore),
        )
}
