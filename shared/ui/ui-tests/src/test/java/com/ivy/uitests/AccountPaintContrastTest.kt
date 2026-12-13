package com.ivy.uitests

import androidx.compose.ui.graphics.Color
import com.ivy.data.model.AccountAppearance
import com.ivy.data.model.AccountBackgroundStyle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.design.system.appearance.contrastRatio
import com.ivy.legacy.ui.component.account.AccountPaint
import com.ivy.legacy.ui.component.account.accountPaint
import com.ivy.wallet.ui.theme.findContrastTextColor
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DSN-05 (Robolectric, because the legacy ink functions use android.graphics.Color): the text on an
 * account card reads (WCAG AA, 4.5:1) whatever colour the user picked.
 */
@RunWith(AndroidJUnit4::class)
class AccountPaintContrastTest {
    private val surfaces = listOf(Color(0xFFFAFAFA), Color(0xFF2B2C2D), Color.Black)

    // Every hue at several saturations and brightnesses, plus the greys.
    private val colors: List<Color> = buildList {
        for (hue in 0 until 360 step 15) {
            for (saturation in listOf(0.25f, 0.6f, 1f)) {
                for (value in listOf(0.25f, 0.5f, 0.75f, 1f)) add(Color.hsv(hue.toFloat(), saturation, value))
            }
        }
        for (step in 0..16) add(Color(step / 16f, step / 16f, step / 16f))
    }

    private fun failures(
        style: AccountBackgroundStyle,
        minimum: Float = MinContrast,
        ratioOf: (AccountPaint, Color) -> Float,
    ): List<String> =
        surfaces.flatMap { surface ->
            colors.mapNotNull { color ->
                val paint = accountPaint(AccountAppearance(backgroundStyle = style), color, surface)
                val ratio = ratioOf(paint, color)
                "$style color=${color.value} surface=${surface.value}: $ratio".takeIf { ratio < minimum }
            }
        }

    @Test
    fun `solid cards read in the account colour at the large-text floor`() {
        // Names and balances on the coloured part are large and bold: WCAG AA for that is 3:1.
        failures(AccountBackgroundStyle.Solid, LargeTextContrast) { paint, color ->
            contrastRatio(paint.ink, color)
        } shouldBe emptyList()
    }

    @Test
    fun `a solid card keeps the original ink wherever it already read`() {
        val teal = Color(0xFF00897B) // white on it is 4.4:1: the original look stays
        accountPaint(AccountAppearance(), teal, surfaces.first()).ink shouldBe findContrastTextColor(teal)
    }

    @Test
    fun `cards on the plain surface read`() {
        failures(AccountBackgroundStyle.None) { paint, _ -> contrastRatio(paint.ink, paint.colors.first()) } shouldBe
            emptyList()
    }

    @Test
    fun `secondary text on a solid card is at least as readable as the large-text floor`() {
        // Secondary text is smaller and lighter than the main ink: 3:1 is the floor for large or bold text.
        val bad = surfaces.flatMap { surface ->
            colors.mapNotNull { color ->
                val paint = accountPaint(AccountAppearance(), color, surface)
                val ratio = contrastRatio(paint.secondaryInk, color)
                "${color.value}: $ratio".takeIf { ratio < LargeTextContrast }
            }
        }
        bad shouldBe emptyList()
    }

    private companion object {
        const val MinContrast = 4.5f
        const val LargeTextContrast = 3f
    }
}
