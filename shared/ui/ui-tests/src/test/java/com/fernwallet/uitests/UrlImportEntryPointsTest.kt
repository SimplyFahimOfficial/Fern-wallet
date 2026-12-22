package com.fernwallet.uitests

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.media.AccountMedia
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.account.LocalAccountMediaStore
import com.fernwallet.ui.logo.LocalLogoImporterFactory
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.CoroutineContext

/**
 * The one-time import from a website, through the account editor that opens it, with real touches and a website
 * that is a fake (no network): from the picker's Custom image and from the card background sheet, saved with the
 * account, offered nowhere without an image store, and leaving nothing behind when it is dismissed.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UrlImportEntryPointsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var edited: Account? = null
    private val importers = mutableListOf<FakeLogoImporter>()
    private val dispatchers = object : DispatchersProvider {
        override val main: CoroutineContext = Dispatchers.Main
        override val io: CoroutineContext = Dispatchers.IO
        override val default: CoroutineContext = Dispatchers.Default
    }

    private fun open(withStore: Boolean = true, appearance: AccountAppearance = AccountAppearance.Default) {
        AccountMedia.dir(rule.activity).deleteRecursively()
        val account = Account(name = "Main", color = 0xFF3F51B5.toInt(), icon = "account", appearance = appearance)
        val store = if (withStore) AccountMediaStore(rule.activity, dispatchers) else null
        rule.setContent {
            CompositionLocalProvider(
                LocalAccountMediaStore provides store,
                LocalLogoImporterFactory provides { FakeLogoImporter().also(importers::add) },
            ) {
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
        }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun fetchFromWebsite() {
        rule.onNodeWithTag("logo_url_input", useUnmergedTree = true).performTextInput("bank.example")
        tap("logo_url_fetch")
        rule.waitUntil(timeoutMillis = 10_000) { count("logo_url_use") > 0 }
    }

    private fun saveBoth() {
        tap("choose_icon_save")
        rule.onNodeWithText("Save", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    @Test
    fun `the picker's custom image offers import from a website, and the image is chosen and saved`() {
        open()
        tap("modal_item_icon")
        rule.onNodeWithTag("picker_import_url", useUnmergedTree = true).assertIsDisplayed()

        tap("picker_import_url")
        rule.onNodeWithTag("logo_url_input", useUnmergedTree = true).assertIsDisplayed()
        count("logo_url_use") shouldBe 0 // nothing was fetched yet
        importers.size shouldBe 0
        fetchFromWebsite()
        importers.single().asked shouldBe listOf("bank.example")
        tap("logo_url_use")

        importers.single().closed shouldBe true // the sheet is gone with everything it downloaded
        rule.waitUntil(timeoutMillis = 10_000) { count("picker_replace_image") > 0 }
        tap("picker_custom_image")
        saveBoth()

        val path = edited!!.appearance.customLogoPath
        path shouldNotBe null
        val stored = BitmapFactory.decodeFile(path)
        (stored.width to stored.height) shouldBe (90 to 30) // the shape is kept, as for a picked image
        stored.getPixel(10, 15) ushr 24 shouldBe 0
        AccountMedia.dir(rule.activity).listFiles()!!.size shouldBe 1
    }

    @Test
    fun `dismissing the import saves nothing and an imported image can be removed again`() {
        open()
        tap("modal_item_icon")
        tap("picker_import_url")
        fetchFromWebsite()
        // The scrim answers a tap outside the sheet; its action is what a tap, a swipe down or Back all end in.
        rule.onNodeWithContentDescription("Close sheet", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(timeoutMillis = 10_000) { importers.single().closed } // the sheet left and dropped its importer

        (AccountMedia.dir(rule.activity).listFiles()?.size ?: 0) shouldBe 0
        count("picker_replace_image") shouldBe 0

        tap("picker_import_url")
        fetchFromWebsite()
        tap("logo_url_use")
        rule.waitUntil(timeoutMillis = 10_000) { count("picker_remove_image") > 0 }
        tap("picker_remove_image")
        count("picker_replace_image") shouldBe 0 // removed: the picker offers the import and the device again
        count("picker_import_url") shouldBe 1
    }

    @Test
    fun `without an image store the picker does not offer the import`() {
        open(withStore = false)
        tap("modal_item_icon")

        count("picker_import_url") shouldBe 0
    }

    @Test
    fun `the card background imports from a website, and the sheet comes back`() {
        open(appearance = AccountAppearance(backgroundStyle = AccountBackgroundStyle.Image))
        tap("account_modal_background")
        rule.onNodeWithText("Import from URL", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()

        count("card_background_sheet") shouldBe 0 // one sheet at a time
        fetchFromWebsite()
        tap("logo_url_use")
        rule.waitUntil(timeoutMillis = 10_000) { count("card_background_sheet") > 0 } // back where the user was

        rule.onNodeWithText("Save", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
        edited!!.appearance.backgroundStyle shouldBe AccountBackgroundStyle.Image
        edited!!.appearance.backgroundImagePath shouldNotBe null
        BitmapFactory.decodeFile(edited!!.appearance.backgroundImagePath).width shouldBe 90
    }
}
