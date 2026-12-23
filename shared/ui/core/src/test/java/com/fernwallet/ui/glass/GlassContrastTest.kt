package com.fernwallet.ui.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.fernwallet.design.system.appearance.AppearancePreset
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.appearance.contrastRatio
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.resolve
import com.fernwallet.design.system.appearance.withPreset
import io.kotest.matchers.shouldBe
import org.junit.Test

/**
 * The floating bar's icons must read on any content that scrolls under it. Worst cases for the blurred tiers are
 * a backdrop that is pure white and one that is pure black (a blur can't be more extreme than its source), under
 * the bar colour at [GlassTintAlpha]. The opaque tier is the bar colour alone, which ContrastAaTest already holds.
 */
class GlassContrastTest {
    private val modes = listOf(Triple("light", false, false), Triple("dark", true, false), Triple("AMOLED", true, true))
    private val presets = AppearancePreset.entries.filter { it != AppearancePreset.System }

    private fun lens(palette: FernPalette) =
        barLensFill(palette[ColorToken.NavBar], palette[ColorToken.Elevated])

    @Test
    fun `the unselected icon reads on the glass over white and over black, the selected label on its lens`() {
        val failures = presets.flatMap { preset ->
            modes.flatMap { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                val tint = palette[ColorToken.NavBar].copy(alpha = GlassTintAlpha)
                listOf(Color.White, Color.Black).flatMap { behind ->
                    val glass = tint.compositeOver(behind)
                    listOfNotNull(
                        contrastRatio(palette[ColorToken.NavUnselected], glass).takeIf { it < 3f }
                            ?.let { "$preset $mode unselected over $behind: $it" },
                    )
                } + listOfNotNull(
                    // The selected label sits on the lens (an opaque palette fill), never directly on the glass.
                    contrastRatio(palette[ColorToken.NavSelected], lens(palette)).takeIf { it < 4.5f }
                        ?.let { "$preset $mode selected on the lens: $it" },
                )
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `lens controls read, primary text on the lens and on the track`() {
        val failures = presets.flatMap { preset ->
            modes.flatMap { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                listOf(ColorToken.Card, ColorToken.Elevated).mapNotNull { surface ->
                    val ratio = contrastRatio(palette[ColorToken.TextPrimary], palette[surface])
                    "$preset $mode text on $surface: $ratio".takeIf { ratio < 4.5f }
                }
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `the lens is told apart from its track by tone in every preset and mode`() {
        // The rim and shadow add to this; the fill alone should already differ so the lens reads on AMOLED too.
        val failures = presets.flatMap { preset ->
            modes.mapNotNull { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                val ratio = contrastRatio(palette[ColorToken.Elevated], palette[ColorToken.Card])
                "$preset $mode lens vs track: $ratio".takeIf { ratio < 1.03f }
            }
        }
        failures shouldBe emptyList()
    }
}
