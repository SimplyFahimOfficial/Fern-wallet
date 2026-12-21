package com.fernwallet.uitests

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.media.AccountMedia
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.ui.logo.AccountLogo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * ICO-05: a custom account image keeps its shape, colours and transparency from the picker through storage, a
 * backup restore and a restart; deleting removes the file and nothing outside the app's own folder.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccountMediaStoreTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val dispatchers = object : DispatchersProvider {
        override val main: CoroutineContext = Dispatchers.Main
        override val io: CoroutineContext = Dispatchers.IO
        override val default: CoroutineContext = Dispatchers.Default
    }
    private val red = Color.rgb(255, 51, 102)

    // A JUnit test returns nothing; runBlocking would return what its last line does.
    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { block() }

    private fun store() = AccountMediaStore(rule.activity, dispatchers)

    private fun bitmap(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        for (x in width / 2 until width) for (y in 0 until height) it.setPixel(x, y, red)
    }

    private fun png(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        it.toByteArray()
    }

    private fun assertKept(path: String, width: Int, height: Int) {
        val stored = BitmapFactory.decodeFile(path)
        stored.width shouldBe width
        stored.height shouldBe height
        stored.getPixel(width / 4, height / 2) ushr 24 shouldBe 0 // transparent where it was
        stored.getPixel(width * 3 / 4, height / 2) shouldBe red // the same colour, not re-tinted
    }

    @Test
    fun `an imported wide image keeps its shape, colours and transparency`() = test {
        val file = File(rule.activity.cacheDir, "wide.png").apply { writeBytes(png(bitmap(120, 40))) }

        val path = store().importLogo(Uri.fromFile(file))!!

        assertKept(path, 120, 40)
        File(path).extension shouldBe "png"
    }

    @Test
    fun `a large image is scaled down to the size limit with its shape`() = test {
        val file = File(rule.activity.cacheDir, "large.png").apply { writeBytes(png(bitmap(1024, 512))) }

        val path = store().importLogo(Uri.fromFile(file))!!

        val stored = BitmapFactory.decodeFile(path)
        maxOf(stored.width, stored.height) shouldBe 256
        (stored.width / stored.height.toFloat()) shouldBe 2f
    }

    @Test
    fun `a backup restore keeps the same shape, colours and transparency`() = test {
        val path = store().storeLogo(png(bitmap(90, 30)))

        assertKept(path, 90, 30)
    }

    @Test
    fun `something that is not an image is refused`() = test {
        val file = File(rule.activity.cacheDir, "text.png").apply { writeText("not an image") }

        store().importLogo(Uri.fromFile(file)) shouldBe null
    }

    @Test
    fun `deleting removes the imported file and only files of the app's own folder`() = test {
        val store = store()
        val file = File(rule.activity.cacheDir, "wide.png").apply { writeBytes(png(bitmap(40, 40))) }
        val path = store.importLogo(Uri.fromFile(file))!!
        val outside = File(rule.activity.cacheDir, "keep.txt").apply { writeText("keep") }

        store.delete(listOf(path, outside.absolutePath))

        File(path).exists() shouldBe false
        outside.exists() shouldBe true
        AccountMedia.ownedFile(rule.activity, outside.absolutePath) shouldBe null
    }

    @Test
    fun `an imported image is still drawn after a restart, whole and with its transparency`() = test {
        val file = File(rule.activity.cacheDir, "wide.png").apply { writeBytes(png(bitmap(80, 80))) }
        val path = store().importLogo(Uri.fromFile(file))!!

        // A new composition reading only the stored path, as after the app is started again.
        rule.setContent {
            Box(Modifier.size(80.dp).testTag("logo")) {
                AccountLogo(
                    logoKey = null,
                    customLogoPath = path,
                    name = "Main",
                    color = androidx.compose.ui.graphics.Color(0xFF3F51B5),
                    size = 80.dp,
                )
            }
        }
        rule.waitUntil(timeoutMillis = 10_000) {
            val image = rule.onNodeWithTag("logo").captureToImage()
            image.width > 0 && Color.red(image.asAndroidBitmap().getPixel(image.width * 7 / 8, image.height / 2)) == 255
        }
        val shown = rule.onNodeWithTag("logo").captureToImage().asAndroidBitmap()
        // The right half of the image is its colour, the left half shows the account's own colour behind it.
        shown.getPixel(shown.width * 7 / 8, shown.height / 2) shouldBe red
        shown.getPixel(shown.width / 8, shown.height / 2) shouldNotBe red
    }
}
