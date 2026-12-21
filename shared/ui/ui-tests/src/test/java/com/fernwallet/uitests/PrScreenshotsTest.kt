package com.fernwallet.uitests

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.creditcards.edit.CardForm
import com.fernwallet.creditcards.edit.EditCardEvent
import com.fernwallet.creditcards.edit.EditCardState
import com.fernwallet.creditcards.edit.EditCreditCardUi
import com.fernwallet.data.creditcard.CatalogueBank
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.data.model.creditcard.CardNetwork
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.main.AddAccountSheet
import com.fernwallet.main.BottomBar
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * The screens of the PR, rendered by the real composables on a phone-sized screen. Images are written only when
 * FERN_SCREENSHOT_DIR is set; otherwise each is just checked to be a real picture.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h900dp-xhdpi")
class PrScreenshotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun capture(name: String, node: SemanticsNodeInteraction = rule.onRoot()) {
        val bitmap = node.captureToImage().asAndroidBitmap()
        (bitmap.width > 0 && bitmap.height > 0) shouldBe true
        System.getenv("FERN_SCREENSHOT_DIR")?.let { dir ->
            File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    private fun account(appearance: AccountAppearance) {
        val account = Account(name = "Everyday", color = 0xFF13876A.toInt(), icon = "account", appearance = appearance)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                AccountModal(
                    modal = AccountModalData(
                        account = account,
                        baseCurrency = "INR",
                        balance = 12480.0,
                        autoFocusKeyboard = false
                    ),
                    onCreateAccount = {},
                    onEditAccount = { _, _ -> },
                    dismiss = {},
                )
            }
        }
        rule.waitForIdle()
    }

    private fun card() {
        val state = EditCardState(
            isEdit = true,
            loading = false,
            form = CardForm(
                bankId = "hdfc-bank",
                nickname = "Travel card",
                currency = "INR",
                network = CardNetwork.VISA,
                lastFour = "4821",
                creditLimit = "250000",
                statementDay = 12,
                openingDate = LocalDate.of(2025, 1, 1),
                art = AccountAppearance(logoKey = "hdfcbank", backgroundDesign = "navy_deep"),
            ),
            bankQuery = "",
            bankResults = persistentListOf(),
            selectedBank = CatalogueBank(
                id = "hdfc-bank",
                name = "HDFC Bank Limited",
                displayName = "HDFC Bank",
                category = "PRIVATE_SECTOR",
            ),
            productQuery = "",
            productResults = persistentListOf(),
            selectedProduct = null,
            bankHasProducts = false,
            errors = emptyMap(),
            hasTransactions = false,
            today = LocalDate.of(2025, 6, 1),
            catalogueVerifiedOn = "2025-06-01",
            saving = false,
            importedImage = null,
            imageImportFailed = false,
        )
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                var shown by remember { mutableStateOf(state) }
                EditCreditCardUi(
                    state = shown,
                    onEvent = { if (it is EditCardEvent.Update) shown = shown.copy(form = it.transform(shown.form)) },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun scrollGroup(group: String) {
        rule.onNodeWithTag("design_groups", useUnmergedTree = true)
            .performScrollToNode(hasTestTag("design_group_$group"))
        tap("design_group_$group")
    }

    @Test
    fun `accounts plus menu`() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                BoxWithConstraints {
                    BottomBar(
                        tab = MainTab.ACCOUNTS,
                        selectTab = {},
                        onAddIncome = {},
                        onAddExpense = {},
                        onAddTransfer = {},
                        onAddPlannedPayment = {},
                        showAddAccountModal = {},
                    )
                    AddAccountSheet(onAddAccount = {}, onAddCreditCard = {}, onDismiss = {})
                }
            }
        }
        rule.waitForIdle()
        capture("01-accounts-plus-menu")
    }

    @Test
    fun `account editor and its pickers`() {
        account(
            AccountAppearance(
                logoKey = "hdfcbank",
                backgroundStyle = AccountBackgroundStyle.Gradient,
                backgroundDesign = "emerald_glade",
                backgroundColors = listOf(0xFF0A5C45.toInt(), 0xFF167A5C.toInt())
            )
        )
        capture("02-account-editor")

        tap("account_modal_icon_background")
        capture("02b-account-icon-background")
    }

    @Test
    fun `credit card editor`() {
        card()
        capture("03-credit-card-editor")
        rule.onNodeWithTag("card_icon_box", useUnmergedTree = true).performScrollTo()
        capture("03b-credit-card-editor-design")
    }

    @Test
    fun `bank selector`() {
        card()
        rule.onNodeWithTag("card_bank_field", useUnmergedTree = true).performScrollTo()
        tap("card_bank_field")
        capture("06-bank-selector", rule.onNodeWithTag("bank_sheet", useUnmergedTree = true))
        tap("bank_browse_all")
        capture("06b-bank-selector-all", rule.onNodeWithTag("bank_sheet", useUnmergedTree = true))
        rule.onNodeWithTag("bank_search", useUnmergedTree = true).performTextInput("brazil")
        rule.waitForIdle()
        capture("06c-bank-search", rule.onNodeWithTag("bank_sheet", useUnmergedTree = true))
    }

    @Test
    fun `card design gallery`() {
        card()
        rule.onNodeWithTag("card_background_box", useUnmergedTree = true).performScrollTo()
        tap("card_background_box")
        capture("08-card-design-gallery", rule.onNodeWithTag("card_background_sheet", useUnmergedTree = true))
        scrollGroup("Contour")
        capture("08b-card-design-contour", rule.onNodeWithTag("card_background_sheet", useUnmergedTree = true))
    }
}
