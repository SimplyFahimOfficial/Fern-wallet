package com.fernwallet.uitests

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.logo.LogoArt
import com.fernwallet.ui.logo.LogoCategory
import com.fernwallet.ui.logo.LogoSpec
import com.fernwallet.ui.logo.SpecLogo
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Original-colour artwork is drawn as the owner made it; a glyph is recoloured to read on its badge. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OriginalLogoTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun pixels(art: LogoArt, brandColor: Long?): Set<Int> {
        val spec = LogoSpec("test", "Test", emptyList(), LogoCategory.Banks, art, brandColor)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                SpecLogo(spec, null, "Test", Color.Gray, 96.dp, Modifier.testTag("logo"))
            }
        }
        rule.waitForIdle()
        val bitmap = rule.onNodeWithTag("logo").captureToImage().asAndroidBitmap()
        return buildSet {
            for (x in 0 until bitmap.width step 2) for (y in 0 until bitmap.height step 2) add(bitmap.getPixel(x, y))
        }
    }

    @Test
    fun `original artwork keeps its own colours on a white ground`() {
        val seen = pixels(LogoArt.Original(com.fernwallet.uitests.R.drawable.test_two_colour_mark), brandColor = null)
        seen.contains(AndroidColor.rgb(0xE5, 0x39, 0x35)) shouldBe true
        seen.contains(AndroidColor.rgb(0x1E, 0x88, 0xE5)) shouldBe true
        seen.contains(AndroidColor.WHITE) shouldBe true
    }

    @Test
    fun `a glyph is recoloured to one colour on the brand colour`() {
        val mark = com.fernwallet.uitests.R.drawable.test_two_colour_mark
        val seen = pixels(LogoArt.Glyph(mark), brandColor = 0xFF004B8D)
        seen.contains(AndroidColor.rgb(0xE5, 0x39, 0x35)) shouldBe false
        seen.contains(AndroidColor.rgb(0x1E, 0x88, 0xE5)) shouldBe false
        seen.contains(AndroidColor.rgb(0x00, 0x4B, 0x8D)) shouldBe true
    }
}
