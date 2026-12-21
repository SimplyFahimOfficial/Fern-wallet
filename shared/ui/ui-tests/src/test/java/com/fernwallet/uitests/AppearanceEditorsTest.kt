package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.creditcards.edit.CardForm
import com.fernwallet.creditcards.edit.EditCardEvent
import com.fernwallet.creditcards.edit.EditCardState
import com.fernwallet.creditcards.edit.EditCreditCardUi
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.design.FERN_COLOR_PICKER_COLORS_FREE
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.main.AddAccountSheet
import com.fernwallet.main.BottomBar
import com.fernwallet.ui.design.CardDesigns
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * The account and credit card editors' icon / icon background / card background choices, the bank selector, the
 * currency field and the Accounts + menu, through the real composables with real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceEditorsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var edited: Account? = null
    private val events = mutableListOf<EditCardEvent>()

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun exists(tag: String) =
        rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun openAccount(appearance: AccountAppearance = AccountAppearance.Default) {
        val account = Account(name = "Main", color = 0xFF3F51B5.toInt(), icon = "account", appearance = appearance)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                AccountModal(
                    modal = AccountModalData(
                        account = account,
                        baseCurrency = "USD",
                        balance = 10.0,
                        autoFocusKeyboard = false
                    ),
                    onCreateAccount = {},
                    onEditAccount = { saved, _ -> edited = saved },
                    dismiss = {},
                )
            }
        }
        rule.waitForIdle()
    }

    private fun saveAccount() {
        rule.onNodeWithText("Save", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    @Test
    fun `the account editor has three boxes and no colour strip`() {
        openAccount()
        listOf("account_modal_icon", "account_modal_icon_background", "account_modal_background").forEach {
            rule.onNodeWithTag(it, useUnmergedTree = true).assertIsDisplayed()
        }
        rule.onNodeWithText("Icon", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Icon background", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Card background", useUnmergedTree = true).assertIsDisplayed()
        // The permanently visible colour strip and its heading are gone, and so is the old Background row.
        rule.onAllNodes(androidx.compose.ui.test.hasText("Select a color"), useUnmergedTree = true)
            .fetchSemanticsNodes().size shouldBe 0
        exists("color_item_${FERN_COLOR_PICKER_COLORS_FREE[1].value}") shouldBe false
    }

    @Test
    fun `the icon box opens the unified picker`() {
        openAccount()
        tap("account_modal_icon")
        rule.onNodeWithText("Select an icon", useUnmergedTree = true).assertIsDisplayed()
        exists("icon_search_pill") shouldBe true
    }

    @Test
    fun `a bank of the worldwide catalogue is found in the picker by its abbreviation or country`() {
        openAccount()
        tap("account_modal_icon")
        tap("icon_search_pill")
        val input = rule.onNodeWithTag("icon_search_input", useUnmergedTree = true)
        // By country: Indian banks the picker does not list in its categories are found too.
        input.performTextInput("india")
        rule.waitForIdle()
        rule.onAllNodes(hasTestTagStartingWith("logo_"), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty() shouldBe true
        input.performTextClearance()
        input.performTextInput("rbl")
        rule.waitForIdle()
        rule.onNodeWithTag("logo_rblbank", useUnmergedTree = true).assertIsDisplayed()
        tap("logo_rblbank")
        tap("choose_icon_save")
        saveAccount()
        edited!!.appearance.logoKey shouldBe "rblbank"
        edited!!.appearance.customLogoPath shouldBe null
    }

    @Test
    fun `the icon background changes only the icon container`() {
        openAccount(AccountAppearance(logoKey = "hdfcbank"))
        val picked = FERN_COLOR_PICKER_COLORS_FREE[1]
        tap("account_modal_icon_background")
        tap("color_item_${picked.value}")
        saveAccount()

        val saved = edited!!
        saved.color shouldBe picked.toArgb()
        saved.appearance.logoKey shouldBe "hdfcbank" // the icon is untouched
        // The card kept the colour it had: the account's old colour, now as a card background of its own.
        saved.appearance.backgroundColors shouldBe listOf(0xFF3F51B5.toInt(), 0xFF3F51B5.toInt())
        saved.appearance.backgroundDesign shouldBe null
    }

    @Test
    fun `the card background changes only the card`() {
        openAccount(AccountAppearance(logoKey = "hdfcbank"))
        tap("account_modal_background")
        tapGroup("Navy")
        tap("design_navy_deep")
        saveAccount()

        val saved = edited!!
        saved.color shouldBe 0xFF3F51B5.toInt() // the icon background is untouched
        saved.appearance.logoKey shouldBe "hdfcbank" // and so is the icon
        saved.appearance.backgroundDesign shouldBe "navy_deep"
        saved.appearance.backgroundStyle shouldBe AccountBackgroundStyle.Gradient
        saved.appearance.backgroundColors shouldBe CardDesigns.argbOf("navy_deep")
    }

    @Test
    fun `a saved design is shown selected and a custom background replaces it`() {
        openAccount(
            AccountAppearance(backgroundStyle = AccountBackgroundStyle.Gradient, backgroundDesign = "violet_dusk")
        )
        tap("account_modal_background")
        // Opens on the design's own category, with it selected.
        exists("design_violet_dusk") shouldBe true
        rule.onNodeWithText("Gradient", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
        rule.onNodeWithText("Gradient", useUnmergedTree = true).assertIsDisplayed()
        saveAccount()
        edited!!.appearance.backgroundDesign shouldBe null
    }

    // ---- the credit card editor

    private fun cardState(
        form: CardForm = CardForm(currency = "INR"),
        isEdit: Boolean = false,
        locked: Boolean = false,
    ) =
        EditCardState(
            isEdit = isEdit,
            loading = false,
            form = form,
            bankQuery = "",
            bankResults = persistentListOf(),
            selectedBank = null,
            productQuery = "",
            productResults = persistentListOf(),
            selectedProduct = null,
            bankHasProducts = false,
            errors = emptyMap(),
            hasTransactions = locked,
            today = LocalDate.of(2025, 6, 1),
            catalogueVerifiedOn = "2025-06-01",
            saving = false,
            importedImage = null,
            imageImportFailed = false,
        )

    private fun openCard(state: EditCardState) {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                var shown by remember { mutableStateOf(state) }
                EditCreditCardUi(
                    state = shown,
                    onEvent = { event ->
                        events += event
                        if (event is EditCardEvent.Update) shown = shown.copy(form = event.transform(shown.form))
                    },
                )
            }
        }
        rule.waitForIdle()
    }

    /** A category chip of the gallery, which is a scrolling row. */
    private fun tapGroup(group: String) {
        rule.onNodeWithTag(
            "design_groups",
            useUnmergedTree = true
        ).performScrollToNode(hasTestTag("design_group_$group"))
        tap("design_group_$group")
    }

    /** A tap on something of the card editor, scrolling its one column to it first. */
    private fun tapInCard(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()
        tap(tag)
    }

    @Test
    fun `the credit limit is just Credit limit and can stay empty`() {
        openCard(cardState())
        rule.onNodeWithText("Credit limit", useUnmergedTree = true).assertExists()
        rule.onAllNodes(hasText("Credit limit (optional)", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().size shouldBe 0
        rule.onNodeWithTag("card_save", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("card_cancel", useUnmergedTree = true).assertIsDisplayed()
        tap("card_save")
        events.last() shouldBe EditCardEvent.Save
    }

    @Test
    fun `the currency is chosen from the list and shown with its name, never typed`() {
        openCard(cardState())
        rule.onNodeWithText("INR", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Indian Rupee", useUnmergedTree = true).assertExists()
        tapInCard("card_currency_field")
        rule.onNodeWithText("Select currency", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the currency of a card with transactions stays locked`() {
        openCard(cardState(isEdit = true, locked = true))
        rule.onNodeWithTag("card_currency_field", useUnmergedTree = true).assertIsNotEnabled()
    }

    @Test
    fun `the bank is one compact field that opens a search over every bank`() {
        openCard(cardState())
        rule.onNodeWithText("Choose a bank", useUnmergedTree = true).assertExists()
        tapInCard("card_bank_field")
        rule.onNodeWithTag("bank_search", useUnmergedTree = true).assertIsDisplayed()
        // The first view is short; the rest of the catalogue is not composed.
        val first = rule.onAllNodes(hasTestTag("bank_list"), useUnmergedTree = true).fetchSemanticsNodes().size
        first shouldBe 1

        rule.onNodeWithTag("bank_search", useUnmergedTree = true).performTextInput("dbs")
        rule.waitForIdle()
        tap("bank_dbsbank")
        (events.last() as EditCardEvent.SelectListedBank).bank.id shouldBe "dbsbank"
    }

    @Test
    fun `the bank list is searched by country and browsed lazily`() {
        openCard(cardState())
        tapInCard("card_bank_field")
        tap("bank_browse_all")
        val composed = rule.onAllNodes(
            hasTestTagStartingWith("bank_"),
            useUnmergedTree = true
        ).fetchSemanticsNodes().size
        // The whole catalogue is far larger than what a lazy list composes at once.
        (composed < 60) shouldBe true
        rule.onNodeWithTag("bank_search", useUnmergedTree = true).performTextInput("brazil")
        rule.waitForIdle()
        exists("bank_nubank") shouldBe true
    }

    @Test
    fun `a bank that is not listed becomes a custom bank`() {
        openCard(cardState())
        tapInCard("card_bank_field")
        rule.onNodeWithTag("bank_search", useUnmergedTree = true).performTextInput("Village Credit")
        rule.waitForIdle()
        tap("bank_not_listed")
        events.last() shouldBe EditCardEvent.UseCustomBank("Village Credit")
    }

    @Test
    fun `the card has an icon box and a card background box, side by side`() {
        openCard(cardState())
        rule.onNodeWithTag("card_icon_box", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("card_background_box", useUnmergedTree = true).assertExists()
        tapInCard("card_background_box")
        rule.onNodeWithTag("design_groups", useUnmergedTree = true).assertIsDisplayed()
        tapGroup("Amoled")
        tap("design_amoled_black")
        // The icon is not touched by the background.
        (events.last() as EditCardEvent.Update).transform(CardForm()).let {
            it.art.backgroundDesign shouldBe "amoled_black"
            it.art.logoKey shouldBe null
        }
    }

    // ---- the + of the Accounts tab

    @Test
    fun `the plus on Accounts offers an account and a credit card, each going to its flow`() {
        var added = 0
        var addedCard = 0
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                BoxWithConstraints {
                    var menu by remember { mutableStateOf(false) }
                    BottomBar(
                        tab = MainTab.ACCOUNTS,
                        selectTab = {},
                        onAddIncome = {},
                        onAddExpense = {},
                        onAddTransfer = {},
                        onAddPlannedPayment = {},
                        showAddAccountModal = { menu = true },
                    )
                    if (menu) {
                        AddAccountSheet(
                            onAddAccount = { added++ },
                            onAddCreditCard = { addedCard++ },
                            onDismiss = { menu = false }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        exists("add_account_sheet") shouldBe false

        tap("fab_add")
        rule.onNodeWithTag("add_account_option", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("add_credit_card_option", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Add account", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Add credit card", useUnmergedTree = true).assertIsDisplayed()

        tap("add_account_option")
        added shouldBe 1
        addedCard shouldBe 0
        exists("add_credit_card_option") shouldBe false // the sheet closed itself

        tap("fab_add")
        tap("add_credit_card_option")
        added shouldBe 1
        addedCard shouldBe 1
    }
}

private fun hasTestTagStartingWith(prefix: String): androidx.compose.ui.test.SemanticsMatcher =
    androidx.compose.ui.test.SemanticsMatcher("tag starts with $prefix") {
        (it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) ?: "").startsWith(prefix)
    }
