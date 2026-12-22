package com.fernwallet.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.media.AccountMedia
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The one-time URL import ends in [AccountMediaStore.importLogo] / [AccountMediaStore.importBackground]: the
 * real decoder, the real private folder. Runs on a device or emulator (not on the JVM).
 */
@RunWith(AndroidJUnit4::class)
class ImportedLogoAndroidTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = AccountMediaStore(context, TestDispatchersProvider)

    @Before
    @After
    fun clean() {
        AccountMedia.dir(context).deleteRecursively()
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) // fully transparent
        bitmap.setPixel(width / 2, height / 2, Color.MAGENTA)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Test
    fun aWideLogoKeepsItsShapeAndItsTransparency() = runBlocking<Unit> {
        val path = store.importLogo(png(200, 100))!!

        val saved = BitmapFactory.decodeFile(path)
        (saved.width to saved.height) shouldBe (200 to 100) // like a picked image: not cropped, not padded
        Color.alpha(saved.getPixel(0, 0)) shouldBe 0
        saved.getPixel(100, 50) shouldBe Color.MAGENTA
        File(path).parentFile shouldBe AccountMedia.dir(context)
        File(path).extension shouldBe "png"
    }

    @Test
    fun theSavedImageSurvivesARestartAndIsReplacedAndRemovedLikeAnyOther() = runBlocking<Unit> {
        val first = store.importLogo(png(64, 64))!!

        val afterRestart = AccountMediaStore(context, TestDispatchersProvider) // a new process, same files
        afterRestart.fileFor(first)?.isFile shouldBe true

        val second = afterRestart.importLogo(png(48, 48))!!
        afterRestart.delete(listOf(first)) // what the repository does for a replaced image
        afterRestart.fileFor(first) shouldBe null
        afterRestart.fileFor(second)?.isFile shouldBe true

        afterRestart.delete(listOf(second)) // "None" / "Use initials"
        AccountMedia.dir(context).listFiles().orEmpty().size shouldBe 0
    }

    @Test
    fun malformedOrOversizedBytesAreRefusedAndLeaveNothingBehind() = runBlocking<Unit> {
        store.importLogo("<html>not an image</html>".toByteArray()) shouldBe null
        store.importLogo(png(64, 64).copyOf(40)) shouldBe null
        store.importLogo(png(4200, 4)) shouldBe null // wider than the 4096 px limit
        store.importLogo(byteArrayOf(0, 0, 1, 0)) shouldBe null // an ICO cut inside its header
        store.importBackground(ByteArray(0)) shouldBe null
        AccountMedia.dir(context).listFiles().orEmpty().size shouldBe 0
    }

    @Test
    fun aBackgroundKeepsItsShapeAndIsScaledDown() = runBlocking<Unit> {
        val path = store.importBackground(png(2000, 1000))!!

        val saved = BitmapFactory.decodeFile(path)
        (saved.width to saved.height) shouldBe (1080 to 540)
        File(path).extension shouldBe "jpg"
    }
}
