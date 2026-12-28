package com.fernwallet.uitests

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.creditcards.edit.EditCreditCardUi
import com.fernwallet.creditcards.edit.EditCreditCardViewModel
import com.fernwallet.data.DataObserver
import com.fernwallet.data.creditcard.CardCatalogue
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.repository.mapper.CreditCardMapper
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.navigation.EditCreditCardScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.ui.logo.LocalLogoImporterFactory
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderScheduler
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.coroutines.CoroutineContext

/**
 * The credit card editor from first touch to the database and back: the real screen, the real view model, real Room
 * (in memory) and the real media store; a Photo Picker that answers with a prepared image. Searching for a bank,
 * choosing it, adding a custom image, Save and opening the saved card again, all with real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h900dp-xhdpi")
class CreditCardEditorFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: FernRoomDatabase
    private lateinit var media: AccountMediaStore
    private val uris = ArrayDeque<Uri>()
    private val navigation = mockk<Navigation>(relaxed = true)
    private val clock = object : TimeProvider {
        private val now = Instant.parse("2026-12-01T10:00:00Z")
        override fun getZoneId(): ZoneId = ZoneOffset.UTC
        override fun utcNow(): Instant = now
        override fun localNow(): LocalDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)
        override fun localDateNow(): LocalDate = localNow().toLocalDate()
        override fun localTimeNow(): LocalTime = localNow().toLocalTime()
    }
    private val dispatchers = object : com.fernwallet.base.threading.DispatchersProvider {
        override val main: CoroutineContext = Dispatchers.Main
        override val io: CoroutineContext = Dispatchers.IO
        override val default: CoroutineContext = Dispatchers.Default
    }

    private val registryOwner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, uris.removeFirst() as O)
            }
        }
    }

    private val catalogue = CardCatalogue()
    private val currencies by lazy { CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider) }
    private val accounts by lazy {
        AccountRepository(
            mapper = AccountMapper(currencies),
            accountDao = db.accountDao,
            writeAccountDao = db.writeAccountDao,
            dispatchersProvider = TestDispatchersProvider,
            memoFactory = fakeRepositoryMemoFactory(),
            mediaFiles = media,
        )
    }
    private val cards by lazy {
        CreditCardRepository(
            dao = db.creditCardDao,
            writeDao = db.writeCreditCardDao,
            mapper = CreditCardMapper(),
            dataObserver = DataObserver(),
            dispatchersProvider = TestDispatchersProvider,
            transactionRunner = RoomDbTransactionRunner(db),
        )
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        media = AccountMediaStore(rule.activity, dispatchers)
        runBlocking {
            db.writeSettingsDao.save(
                SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = "")
            )
        }
    }

    @After
    fun tearDown() = db.close()

    private fun image(name: String): Uri {
        val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366FF.toInt()) }
        val file = File(rule.activity.cacheDir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    private fun viewModel() = EditCreditCardViewModel(
        catalogue = catalogue,
        accountRepository = accounts,
        creditCardRepository = cards,
        currencyRepository = currencies,
        transactionRepository = mockk<TransactionRepository>(relaxed = true).also {
            coEvery { it.findAllByAccountAndBetween(any(), any(), any()) } returns emptyList()
            coEvery { it.findAllToAccountAndBetween(any(), any(), any()) } returns emptyList()
        },
        timeProvider = clock,
        navigation = navigation,
        reminderScheduler = mockk<CreditCardReminderScheduler>(relaxed = true),
        transactionRunner = RoomDbTransactionRunner(db),
        mediaStore = media,
        savedState = androidx.lifecycle.SavedStateHandle(),
    )

    // The editor shows whichever view model is current: a new one is the screen opened again, from the database.
    private var current by mutableStateOf<EditCreditCardViewModel?>(null)
    private var hosted = false

    /** Opens the editor on a new card, or on the saved card [id], and waits until the form is there. */
    private fun open(id: AccountId? = null) {
        val model = viewModel()
        model.start(EditCreditCardScreen(accountId = id?.value))
        current = model
        if (!hosted) {
            hosted = true
            rule.setContent {
                CompositionLocalProvider(
                    LocalActivityResultRegistryOwner provides registryOwner,
                    LocalLogoImporterFactory provides { FakeLogoImporter() },
                ) {
                    FernWalletPreview(Theme.LIGHT) {
                        current?.let { shown ->
                            key(shown) { EditCreditCardUi(state = shown.uiState(), onEvent = shown::onEvent) }
                        }
                    }
                }
            }
        }
        waitUntil { count("card_bank_field") > 0 }
        rule.waitForIdle()
    }

    /**
     * The view model resumes on Android's main looper after each database call, and Compose's own waitUntil never
     * runs that looper: a query that finished a moment late was then never delivered, and the save hung.
     */
    private fun waitUntil(condition: () -> Boolean) = rule.waitUntil(timeoutMillis = 10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun tap(tag: String) {
        val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
        // Only the form's own column scrolls; the sheets, the picker and the bottom bar do not need it.
        runCatching { node.performScrollTo() }
        node.performTouchInput { click() }
        rule.waitForIdle()
    }

    /** The bank field itself, not the card above it or the sheet, reads [name]. */
    private fun bankFieldShows(name: String) {
        rule.onNode(hasTestTag("card_bank_field") and hasAnyDescendant(hasText(name)), useUnmergedTree = true)
            .assertExists()
    }

    private fun count(tag: String) =
        rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun searchBank(query: String) {
        tap("card_bank_field")
        rule.onNodeWithTag("bank_search", useUnmergedTree = true).performTextInput(query)
        rule.waitForIdle()
    }

    private fun chooseImageInPicker() {
        tap("card_icon_box")
        tap("picker_custom_image") // the Photo Picker answers with the next prepared image
        waitUntil { count("picker_replace_image") > 0 }
        rule.waitForIdle()
        tap("choose_icon_save")
    }

    private fun saveCard(): AccountId {
        tap("card_save")
        waitUntil {
            runBlocking { accounts.findAll().any { it.type == AccountType.CREDIT_CARD } }
        }
        return runBlocking { accounts.findAll().first { it.type == AccountType.CREDIT_CARD }.id }
    }

    @Test
    fun `Thailand's SCB is saved as its own bank and keeps its name, and Standard Chartered is not it`() {
        open()
        searchBank("scb")
        // Both banks that are called SCB are offered, each with its country.
        count("bank_scb") shouldBe 1
        count("bank_standardchartered") shouldBe 1
        tap("bank_scb")
        bankFieldShows("SCB")
        rule.onNodeWithTag("card_nickname", useUnmergedTree = true).performTextInput("Siam card")
        rule.waitForIdle()

        val id = saveCard()
        val card = runBlocking { cards.findByAccountId(id)!! }
        card.bankId shouldBe null // not Standard Chartered's catalogue bank, whose abbreviation is also SCB
        card.customBankName shouldBe "SCB"
        runBlocking { accounts.findById(id)!!.appearance.logoKey } shouldBe "scb"
    }

    @Test
    fun `Standard Chartered India is the catalogue bank, with its products, and survives reopening`() {
        open()
        searchBank("standard chartered")
        tap("bank_scbindia")
        rule.onNodeWithTag("card_nickname", useUnmergedTree = true).performTextInput("Travel")
        rule.waitForIdle()

        val id = saveCard()
        runBlocking { cards.findByAccountId(id)!!.bankId } shouldBe "standard-chartered-bank"
        runBlocking { accounts.findById(id)!!.appearance.logoKey } shouldBe "scbindia"
    }

    @Test
    fun `a logo imported from a website is saved with the card like a picked image`() {
        open()
        searchBank("rbl")
        tap("bank_rblbank")
        rule.onNodeWithTag("card_nickname", useUnmergedTree = true).performTextInput("From the web")
        tap("card_icon_box")
        tap("picker_import_url")
        rule.onNodeWithTag("logo_url_input", useUnmergedTree = true).performTextInput("bank.example")
        tap("logo_url_fetch")
        waitUntil { count("logo_url_use") > 0 }
        tap("logo_url_use")
        waitUntil { count("picker_replace_image") > 0 }
        tap("picker_custom_image")
        tap("choose_icon_save")

        val id = saveCard()

        val path = runBlocking { accounts.findById(id)!!.appearance.customLogoPath }
        path shouldNotBe null
        File(path!!).isFile shouldBe true
        File(path).parentFile shouldBe com.fernwallet.base.media.AccountMedia.dir(rule.activity)
    }

    @Test
    fun `a bank, a custom image and Save, then the saved card opens as it was left`() {
        uris += image("card_logo")
        open()
        searchBank("rbl")
        tap("bank_rblbank")
        rule.onNodeWithTag("card_nickname", useUnmergedTree = true).performTextInput("Everyday")
        chooseImageInPicker()

        // A bank chosen after the image does not replace it.
        searchBank("hdfc")
        tap("bank_hdfcbank")

        val id = saveCard()
        val saved = runBlocking { cards.findByAccountId(id)!! }
        saved.bankId shouldBe "hdfc-bank"
        saved.appearance.name shouldBe "FERN"
        val account = runBlocking { accounts.findById(id)!! }
        val path = account.appearance.customLogoPath
        path shouldNotBe null
        File(path!!).isFile shouldBe true
        account.appearance.logoKey shouldBe "rblbank" // the bank's logo is behind the image, which wins

        // Reopen it: the same bank, the same image, and saving again changes nothing.
        open(id)
        bankFieldShows("HDFC Bank")
        rule.onNodeWithTag("card_icon_box", useUnmergedTree = true).assertExists()
        saveCard()
        val again = runBlocking { accounts.findById(id)!! }
        again.appearance.customLogoPath shouldBe path
        runBlocking { cards.findByAccountId(id)!!.bankId } shouldBe "hdfc-bank"
        runBlocking { accounts.findAll().count { it.type == AccountType.CREDIT_CARD } } shouldBe 1
    }

    @Test
    fun `a custom bank typed after a search keeps its name through Save and reopening`() {
        open()
        searchBank("Village Credit Union")
        tap("bank_not_listed")
        rule.onNodeWithTag("card_nickname", useUnmergedTree = true).performTextInput("Local")
        rule.waitForIdle()

        val id = saveCard()
        runBlocking { cards.findByAccountId(id)!!.customBankName } shouldBe "Village Credit Union"
        runBlocking { cards.findByAccountId(id)!!.bankId } shouldBe null

        open(id)
        bankFieldShows("Village Credit Union")
    }

    @Test
    fun `the editor can be cancelled without saving anything`() {
        open()
        searchBank("sbi")
        tap("bank_sbi")
        tap("card_cancel")
        runBlocking { accounts.findAll().none { it.type == AccountType.CREDIT_CARD } } shouldBe true
        rule.onNodeWithTag("card_save", useUnmergedTree = true).assertIsDisplayed()
    }
}
