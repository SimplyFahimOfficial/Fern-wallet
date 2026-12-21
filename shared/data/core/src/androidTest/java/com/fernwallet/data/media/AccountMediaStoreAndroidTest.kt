package com.fernwallet.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.net.toUri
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
 * A custom account image on the real image decoder (what the JVM tests can only emulate): the Photo Picker's copy
 * keeps its shape, colours and transparency, so does the one restored from a backup, and deleting removes it.
 */
@RunWith(AndroidJUnit4::class)
class AccountMediaStoreAndroidTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = AccountMediaStore(context, TestDispatchersProvider)
    private val pink = Color.rgb(255, 51, 102)

    @Before
    fun setUp() {
        AccountMedia.dir(context).deleteRecursively()
    }

    @After
    fun tearDown() {
        AccountMedia.dir(context).deleteRecursively()
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (x in width / 2 until width) for (y in 0 until height) bitmap.setPixel(x, y, pink)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun assertKept(path: String, width: Int, height: Int) {
        val stored = BitmapFactory.decodeFile(path)
        stored.width shouldBe width
        stored.height shouldBe height
        (stored.getPixel(width / 4, height / 2) ushr 24) shouldBe 0
        stored.getPixel(width * 3 / 4, height / 2) shouldBe pink
    }

    @Test
    fun an_imported_wide_image_keeps_its_shape_colours_and_transparency() = runBlocking<Unit> {
        val source = File(context.cacheDir, "wide.png").apply { writeBytes(png(120, 40)) }

        assertKept(store.importLogo(source.toUri())!!, 120, 40)
    }

    @Test
    fun a_large_image_is_scaled_down_with_its_shape() = runBlocking<Unit> {
        val source = File(context.cacheDir, "large.png").apply { writeBytes(png(1024, 512)) }

        val stored = BitmapFactory.decodeFile(store.importLogo(source.toUri())!!)

        stored.width shouldBe 256
        stored.height shouldBe 128
    }

    @Test
    fun a_backup_restore_keeps_the_same_shape_colours_and_transparency() = runBlocking<Unit> {
        assertKept(store.storeLogo(png(90, 30)), 90, 30)
    }

    @Test
    fun something_that_is_not_an_image_is_refused_and_a_delete_removes_the_file() = runBlocking<Unit> {
        val text = File(context.cacheDir, "text.png").apply { writeText("not an image") }
        store.importLogo(text.toUri()) shouldBe null

        val path = store.storeLogo(png(10, 10))
        store.delete(listOf(path))
        File(path).exists() shouldBe false
    }
}
