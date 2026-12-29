package com.fernwallet.uitests

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.media.AccountMedia
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.account.LocalAccountMediaStore
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * ICO-05: the account editor's one picker for icons, logos, initials and a custom image, through the editor that
 * really opens it, with real touches: choosing replaces the other kinds, the search finds logos too, and a custom
 * image is imported with the existing account media store (shape, colours and transparency kept), previewed,
 * replaced and removed.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UnifiedPickerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var edited: Account? = null
    private val uris = ArrayDeque<Uri>()

    /** Runs imports on [Dispatchers.IO], or keeps them while [hold] is on, until [release] runs them here. */
    private class HeldIo : CoroutineDispatcher() {
        var hold = false
        private val held = ArrayList<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (hold) held += block else Dispatchers.IO.dispatch(context, block)
        }

        /** Runs the held imports, the last started first; each one's result then waits for the main looper. */
        fun release() {
            hold = false
            held.reversed().forEach { it.run() }
            held.clear()
        }
    }

    private val io = HeldIo()

    private val dispatchers = object : DispatchersProvider {
        override val main: CoroutineContext = Dispatchers.Main
        override val io: CoroutineContext = this@UnifiedPickerTest.io
        override val default: CoroutineContext = Dispatchers.Default
    }

    /** A Photo Picker that answers every request with the next prepared image. */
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

    private fun image(name: String, width: Int, height: Int): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // Left half fully transparent, right half one solid colour: transparency, colour and shape can all be told.
        for (x in width / 2 until width) for (y in 0 until height) bitmap.setPixel(x, y, AndroidColor.rgb(255, 51, 102))
        val file = File(rule.activity.cacheDir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    private fun open(appearance: AccountAppearance = AccountAppearance.Default, icon: String? = "account") {
        val account = Account(name = "Main", color = 0xFF3F51B5.toInt(), icon = icon, appearance = appearance)
        val store = AccountMediaStore(rule.activity, dispatchers)
        rule.setContent {
            CompositionLocalProvider(
                LocalAccountMediaStore provides store,
                LocalActivityResultRegistryOwner provides registryOwner,
            ) {
                FernWalletPreview(Theme.LIGHT) {
                    AccountModal(
                        modal = AccountModalData(
                            account = account,
                            baseCurrency = "USD",
                            balance = 10.0,
                            autoFocusKeyboard = false,
                        ),
                        onCreateAccount = {},
                        onEditAccount = { saved, _ -> edited = saved },
                        dismiss = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        tap("modal_item_icon")
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun scrollTo(tag: String) {
        rule.onNodeWithTag("picker_categories", useUnmergedTree = true).performScrollToNode(hasTestTag(tag))
    }

    private fun saveBoth() {
        tap("choose_icon_save")
        rule.onNodeWithText("Save", useUnmergedTree = true).performTouchInput { click() }
        rule.waitForIdle()
    }

    private fun waitForImage() {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithTagCount("picker_replace_image") > 0
        }
        rule.waitForIdle()
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String): Int =
        onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun `the picker offers the custom image, the initials, the icons and the logos in their categories`() {
        open()

        rule.onNodeWithTag("picker_custom_image", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("picker_initials", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Custom image", useUnmergedTree = true).assertIsDisplayed()
        scrollTo("logo_hdfcbank")
        rule.onNodeWithTag("logo_hdfcbank", useUnmergedTree = true).assertIsDisplayed()
        scrollTo("ic_vue_tabler_pizza")
        rule.onNodeWithTag("ic_vue_tabler_pizza", useUnmergedTree = true).assertIsDisplayed()
        // The generic logos are the icons the picker already has: not offered twice.
        rule.onAllNodesWithTagCount("logo_generic_wallet") shouldBe 0
    }

    @Test
    fun `choosing a logo replaces the icon and the other way round`() {
        open(icon = "account")
        scrollTo("logo_hdfcbank")
        tap("logo_hdfcbank")
        rule.onNodeWithTag("logo_hdfcbank", useUnmergedTree = true).assertIsSelected()
        saveBoth()
        edited!!.appearance.logoKey shouldBe "hdfcbank"
        edited!!.appearance.customLogoPath shouldBe null
    }

    @Test
    fun `choosing an icon takes the logo away`() {
        open(AccountAppearance(logoKey = "hdfcbank"))
        scrollTo("logo_hdfcbank")
        rule.onNodeWithTag("logo_hdfcbank", useUnmergedTree = true).assertIsSelected()

        scrollTo("ic_vue_tabler_pizza")
        tap("ic_vue_tabler_pizza")
        saveBoth()

        edited!!.icon shouldBe "ic_vue_tabler_pizza"
        edited!!.appearance.logoKey shouldBe null
    }

    @Test
    fun `the initials are one of the choices`() {
        open()
        tap("picker_initials")
        rule.onNodeWithTag("picker_initials", useUnmergedTree = true).assertIsSelected()
        saveBoth()
        edited!!.appearance.logoKey shouldBe "initials"
    }

    @Test
    fun `the search finds logos and icons together`() {
        open()
        tap("icon_search_pill")
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).performTextInput("hdfc")
        rule.waitForIdle()
        rule.onNodeWithTag("logo_hdfcbank", useUnmergedTree = true).assertIsDisplayed()

        tap("logo_hdfcbank") // picking a result closes the search and shows Save
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).assertDoesNotExist()
        saveBoth()
        edited!!.appearance.logoKey shouldBe "hdfcbank"
    }

    @Test
    fun `a custom image is imported, previewed, kept with its shape and colours, and saved`() {
        uris += image("wide", width = 80, height = 40)
        open()

        tap("picker_custom_image") // opens the Photo Picker; its answer is imported
        waitForImage()
        rule.onNodeWithTag("picker_custom_image", useUnmergedTree = true).assertIsSelected()
        saveBoth()

        val path = edited!!.appearance.customLogoPath
        path shouldNotBe null
        val stored = BitmapFactory.decodeFile(path)
        // Not cropped to a square, not recoloured, transparent where the original was.
        stored.width shouldBe 80
        stored.height shouldBe 40
        stored.getPixel(10, 20) ushr 24 shouldBe 0
        stored.getPixel(70, 20) shouldBe AndroidColor.rgb(255, 51, 102)
    }

    @Test
    fun `a custom image is replaced and removed`() {
        uris += image("first", 64, 64)
        uris += image("second", 120, 30)
        open()
        tap("picker_custom_image")
        waitForImage()

        tap("picker_replace_image") // a second image replaces the first
        // The import runs off the main thread: both files exist once it is done, then the picker shows the new one.
        rule.waitUntil(timeoutMillis = 10_000) { AccountMedia.dir(rule.activity).listFiles()?.size == 2 }
        rule.waitForIdle()
        rule.waitUntil(timeoutMillis = 10_000) { rule.onAllNodesWithTagCount("picker_replace_image") == 1 }
        rule.onNodeWithTag("picker_custom_image", useUnmergedTree = true).assertIsSelected()

        tap("picker_remove_image") // nothing custom is left and the choice falls back to what the account had
        rule.onAllNodesWithTagCount("picker_replace_image") shouldBe 0
        rule.onNodeWithTag("picker_custom_image", useUnmergedTree = true).assertIsNotSelected()
        saveBoth()
        edited!!.appearance.customLogoPath shouldBe null
    }

    @Test
    fun `an image removed while it is still importing does not come back`() {
        uris += image("first", 64, 64)
        uris += image("second", 120, 30)
        open()
        tap("picker_custom_image")
        waitForImage()

        io.hold = true
        tap("picker_replace_image")
        tap("picker_remove_image") // before the second image is imported
        io.release()
        rule.waitForIdle()

        AccountMedia.dir(rule.activity).listFiles()?.size shouldBe 2 // it was imported, and is deleted on close
        rule.onAllNodesWithTagCount("picker_replace_image") shouldBe 0
        saveBoth()
        edited!!.appearance.customLogoPath shouldBe null
    }

    @Test
    fun `the image picked last wins even when an earlier pick finishes importing later`() {
        uris += image("first", 64, 64)
        uris += image("second", 120, 30)
        uris += image("third", 40, 80)
        open()
        tap("picker_custom_image")
        waitForImage()

        io.hold = true
        tap("picker_replace_image") // second
        tap("picker_replace_image") // third
        io.release() // third finishes first, then second
        rule.waitForIdle()

        saveBoth()
        val saved = BitmapFactory.decodeFile(edited!!.appearance.customLogoPath)
        (saved.width to saved.height) shouldBe (40 to 80)
    }

    @Test
    fun `an account's saved image shows in the picker and can be removed`() {
        val saved = AccountMedia.dir(rule.activity).apply { mkdirs() }.resolve("kept.png")
        val source = image("kept_source", 50, 50)
        File(source.path!!).copyTo(saved, overwrite = true)
        open(AccountAppearance(customLogoPath = saved.absolutePath))

        rule.onNodeWithTag("picker_custom_image", useUnmergedTree = true).assertIsSelected()
        tap("picker_remove_image")
        saveBoth()
        edited!!.appearance.customLogoPath shouldBe null
    }

    private fun capture(name: String) {
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        (bitmap.width > 0 && bitmap.height > 0) shouldBe true
        // The screenshots of the PR: written only when asked (FERN_SCREENSHOT_DIR), checked to be real otherwise.
        System.getenv("FERN_SCREENSHOT_DIR")?.let { dir ->
            File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun `the picker's states can be captured`() {
        uris += image("shot", 96, 48)
        open()
        rule.waitForIdle()
        capture("unified-picker")

        scrollTo("logo_hdfcbank")
        capture("unified-picker-logos")

        tap("icon_search_pill")
        rule.onNodeWithTag("icon_search_input", useUnmergedTree = true).performTextInput("bank")
        rule.waitForIdle()
        capture("search-expanded")

        tap("logo_hdfcbank")
        scrollTo("picker_custom_image")
        tap("picker_custom_image")
        waitForImage()
        // Coil decodes off the main thread: wait until the picture (its right half is this colour) is drawn.
        rule.waitUntil(timeoutMillis = 10_000) {
            val shot = rule.onRoot().captureToImage().asAndroidBitmap()
            (0 until shot.width).any { x ->
                (0 until shot.height).any { y -> shot.getPixel(x, y) == AndroidColor.rgb(255, 51, 102) }
            }
        }
        capture("custom-image-selected")
    }
}
