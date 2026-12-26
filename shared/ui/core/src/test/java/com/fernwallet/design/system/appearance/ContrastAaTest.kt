package com.fernwallet.design.system.appearance

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.fernwallet.design.system.DarkPrimaryLift
import io.kotest.matchers.shouldBe
import org.junit.Test

/**
 * WCAG 2 AA for the colours the user reads text and tabs in, spelled out here with the numbers so that nobody can
 * relax the picker's rules without a test saying so: 4.5:1 for secondary text on every surface and for the
 * selected tab (its label is 12 sp text), 3:1 for the unselected tab icon.
 */
class ContrastAaTest {
    private val text = 4.5f
    private val graphic = 3f

    private val modes = listOf(
        Triple("light", false, false),
        Triple("dark", true, false),
        Triple("AMOLED", true, true),
    )
    private val named = AppearancePreset.entries.filter { it != AppearancePreset.System }
    private val surfaces = listOf(ColorToken.Background, ColorToken.Card, ColorToken.Elevated)

    private fun FernPalette.ratio(foreground: ColorToken, background: ColorToken) =
        contrastRatio(this[foreground], this[background])

    @Test
    fun `secondary text reads on every surface in every preset and mode`() {
        val failures = named.flatMap { preset ->
            modes.flatMap { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                surfaces.mapNotNull { surface ->
                    val ratio = palette.ratio(ColorToken.TextSecondary, surface)
                    "$preset $mode on $surface: $ratio".takeIf { ratio < text }
                }
            }
        }
        failures shouldBe emptyList()
    }

    // Income, expense, overdue and accent are fills first; as small text they are moved just enough to read.
    private val statusText = listOf(
        ColorToken.Income,
        ColorToken.Expense,
        ColorToken.Overdue,
        ColorToken.Accent,
        ColorToken.Upcoming,
    )

    @Test
    fun `status colours used as small text read on every surface in every preset and mode`() {
        val failures = named.flatMap { preset ->
            modes.flatMap { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                statusText.flatMap { token ->
                    surfaces.mapNotNull { surface ->
                        val ratio = contrastRatio(palette.smallText(token), palette[surface])
                        "$preset $mode $token on $surface: $ratio".takeIf { ratio < text }
                    }
                }
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `small status text keeps the shipped colour where it already reads`() {
        val dark = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)
        dark.smallText(ColorToken.Income) shouldBe dark[ColorToken.Income]
        val light = AppearanceSettings.Default.resolve(dark = false, trueBlack = false)
        // On the light theme the fill colour fails as text (2.07:1 on white) and is darkened, not replaced.
        (contrastRatio(light[ColorToken.Income], light[ColorToken.Background]) < text) shouldBe true
        (light.smallText(ColorToken.Income).luminance() < light[ColorToken.Income].luminance()) shouldBe true
    }

    @Test
    fun `a label on the accent fill and a control border read in every preset and mode`() {
        val failures = named.flatMap { preset ->
            modes.flatMap { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                val accent = palette[ColorToken.Accent]
                val fill = if (palette.isLight) accent else lerp(accent, Color.White, DarkPrimaryLift)
                val label = contrastRatio(fill, fill.contentColor())
                val borders = listOf(ColorToken.Background, ColorToken.Card)
                    .map { contrastRatio(palette.controlBorder(), palette[it]) }
                listOfNotNull(
                    "$preset $mode label: $label".takeIf { label < text },
                    "$preset $mode border: $borders".takeIf { borders.any { it < graphic } },
                )
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `the selected tab reads as text and the unselected one as an icon`() {
        val failures = named.flatMap { preset ->
            modes.flatMap { (mode, dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                listOfNotNull(
                    palette.ratio(ColorToken.NavSelected, ColorToken.NavBar).takeIf { it < text }
                        ?.let { "$preset $mode selected: $it" },
                    palette.ratio(ColorToken.NavUnselected, ColorToken.NavBar).takeIf { it < graphic }
                        ?.let { "$preset $mode unselected: $it" },
                )
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `only the colours that failed contrast moved, nothing else of the shipped palettes`() {
        val fernLight = AppearanceSettings.Default.resolve(dark = false, trueBlack = false)
        // Was 13876A: 4.28:1 under a button label.
        fernLight[ColorToken.Accent] shouldBe Color(0xFF128266)
        fernLight[ColorToken.Income] shouldBe Color(0xFF14CC9E)
        fernLight[ColorToken.Overdue] shouldBe Color(0xFFFF4060)
        fernLight[ColorToken.Card] shouldBe Color(0xFFEFEEF0)
        fernLight[ColorToken.NavUnselected] shouldBe Color(0xFF111114)

        val fernDark = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)
        fernDark[ColorToken.Accent] shouldBe Color(0xFF13876A)
        fernDark[ColorToken.Fab] shouldBe Color(0xFF13876A)
        // A hair lighter than the shipped 939199: it was 4.4976:1 on a card, now above 4.5.
        fernDark[ColorToken.TextSecondary] shouldBe Color(0xFF94929A)
    }

    @Test
    fun `cards and sheets stay apart from pure black in every preset`() {
        val failures = named.flatMap { preset ->
            val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark = true, trueBlack = true)
            listOf(ColorToken.Card, ColorToken.Elevated).mapNotNull { token ->
                val ratio = contrastRatio(palette[token], Color.Black)
                "$preset $token on black: $ratio".takeIf { ratio < DistinctFromBlack }
            }
        }
        failures shouldBe emptyList()
    }

    private val system = AppearanceSettings.Default.withPreset(AppearancePreset.System)

    @Test
    fun `a wallpaper whose secondary text or selected tab is too faint falls back to the Fern colour`() {
        val fern = AppearanceSettings.Default.resolve(dark = false, trueBlack = false)
        // Secondary text at about 3:1 on the surface and a primary that is barely darker than the nav bar.
        val faint = lightColorScheme(
            surface = Color(0xFFF4FBF8),
            onSurfaceVariant = Color(0xFF8A9490),
            primary = Color(0xFF7FA79B),
        )
        val palette = system.resolve(dark = false, trueBlack = false, systemScheme = faint)

        palette[ColorToken.TextSecondary] shouldBe fern[ColorToken.TextSecondary]
        palette[ColorToken.NavSelected] shouldBe fern[ColorToken.NavSelected]
        // ...while the readable parts of the same wallpaper are used.
        palette[ColorToken.Background] shouldBe Color(0xFFF4FBF8)
    }

    @Test
    fun `a wallpaper that reads is used for secondary text and the selected tab`() {
        val scheme = lightColorScheme(
            surface = Color(0xFFF4FBF8),
            onSurfaceVariant = Color(0xFF3F4947),
            primary = Color(0xFF006A60),
        )
        val palette = system.resolve(dark = false, trueBlack = false, systemScheme = scheme)

        palette[ColorToken.TextSecondary] shouldBe Color(0xFF3F4947)
        palette[ColorToken.NavSelected] shouldBe Color(0xFF006A60)
    }

    @Test
    fun `System colours on AMOLED keep black, and a stored override applies only while it reads on black`() {
        val unreadable = Color(0xFF1A1A1A)
        val readable = Color(0xFFFFE082)
        val custom = system
            .withColor(dark = true, ColorToken.TextPrimary, unreadable)
            .withColor(dark = true, ColorToken.Income, readable)
        val palette = custom.resolve(dark = true, trueBlack = true, systemScheme = darkColorScheme())

        palette[ColorToken.Background] shouldBe Color.Black
        palette[ColorToken.NavBar] shouldBe Color.Black
        palette[ColorToken.TextPrimary] shouldBe system.resolve(true, true, darkColorScheme())[ColorToken.TextPrimary]
        palette[ColorToken.Income] shouldBe readable
        // The settings still hold both, so a lighter wallpaper or theme brings the first one back.
        custom.darkOverrides[ColorToken.TextPrimary] shouldBe unreadable
    }

    @Test
    fun `without a wallpaper scheme (before Android 12) System is Fern in every mode`() {
        modes.forEach { (_, dark, amoled) ->
            system.resolve(dark, amoled) shouldBe AppearanceSettings.Default.resolve(dark, amoled)
        }
    }

    // Colours saved before the rules were tightened (or for another theme) are kept, but never make a screen
    // unreadable.

    @Test
    fun `a saved custom colour that does not read is not applied on any preset, and is not deleted`() {
        val faintText = Color(0xFFCCCCCC) // secondary text at about 1.6:1 on a light card
        val faintTab = Color(0xFFDDDDDD)
        named.forEach { preset ->
            val custom = AppearanceSettings.Default.withPreset(preset)
                .withColor(dark = false, ColorToken.TextSecondary, faintText)
                .withColor(dark = false, ColorToken.NavSelected, faintTab)
            val base = AppearanceSettings.Default.withPreset(preset).resolve(dark = false, trueBlack = false)
            val palette = custom.resolve(dark = false, trueBlack = false)

            palette[ColorToken.TextSecondary] shouldBe base[ColorToken.TextSecondary]
            palette[ColorToken.NavSelected] shouldBe base[ColorToken.NavSelected]
            palette.ignoredOverrides(custom.lightOverrides) shouldBe
                setOf(ColorToken.TextSecondary, ColorToken.NavSelected)
            // Nothing is lost: the stored text is as saved, and survives a round trip through storage.
            custom.lightOverrides[ColorToken.TextSecondary] shouldBe faintText
            decodeAppearance(custom.encode()) shouldBe custom
        }
    }

    @Test
    fun `a saved custom colour that reads is applied on every preset in every mode`() {
        val readable = Color(0xFF3A3A3A)
        named.forEach { preset ->
            modes.forEach { (_, dark, amoled) ->
                // Dark ink on a dark theme would not read, so use what reads on that theme's own surfaces.
                val color = if (dark) Color(0xFFE0E0E0) else readable
                val custom = AppearanceSettings.Default.withPreset(preset)
                    .withColor(dark, ColorToken.TextSecondary, color)
                val palette = custom.resolve(dark, amoled)
                palette[ColorToken.TextSecondary] shouldBe color
                palette.ignoredOverrides(custom.overrides(dark)) shouldBe emptySet()
            }
        }
    }

    @Test
    fun `an old save that mixes readable and unreadable colours keeps the readable ones`() {
        val custom = AppearanceSettings.Default
            .withColor(dark = false, ColorToken.Accent, Color(0xFF7A00C8))
            .withColor(dark = false, ColorToken.TextSecondary, Color(0xFFCCCCCC))
        val palette = custom.resolve(dark = false, trueBlack = false)

        palette[ColorToken.Accent] shouldBe Color(0xFF7A00C8)
        palette.ignoredOverrides(custom.lightOverrides) shouldBe setOf(ColorToken.TextSecondary)
    }

    private companion object {
        const val DistinctFromBlack = 1.1f
    }

    @Test
    fun `System colours map the wallpaper roles the way the theme publishes them back`() {
        val system = AppearanceSettings.Default.withPreset(AppearancePreset.System)
        val light = lightColorScheme(
            surface = Color(0xFFFBF8FD),
            surfaceContainerHigh = Color(0xFFF5F2F7),
            surfaceContainerHighest = Color(0xFFF0EDF2),
            outline = Color(0xFF6F6A74),
        )
        val dark = darkColorScheme(
            surface = Color(0xFF141218),
            surfaceContainerHigh = Color(0xFF26242A),
            surfaceContainerHighest = Color(0xFF2B292F),
            outline = Color(0xFF938F99),
        )
        listOf(light to false, dark to true).forEach { (scheme, dark) ->
            val palette = system.resolve(dark = dark, trueBlack = false, systemScheme = scheme)
            // FernMaterial3Theme: surfaceContainerHighest = Card, surfaceContainerHigh = Elevated.
            palette[ColorToken.Card] shouldBe scheme.surfaceContainerHighest
            palette[ColorToken.Elevated] shouldBe scheme.surfaceContainerHigh
            // The border colour of fields, checkboxes and switches is `outline`, not the faint divider.
            palette[ColorToken.Outline] shouldBe scheme.outline
            (palette.ratio(ColorToken.Outline, ColorToken.Background) >= 3f) shouldBe true
        }
    }

    @Test
    fun `two saved colours that cannot read together leave a palette that reads, and both stay saved`() {
        // A light Card and light primary text: each alone could be fine, together they cannot be read.
        val custom = AppearanceSettings.Default
            .withColor(false, ColorToken.Card, Color(0xFFF2F2F2))
            .withColor(false, ColorToken.TextPrimary, Color(0xFFEDEDED))
        val palette = custom.resolve(dark = false, trueBlack = false)

        (palette.ratio(ColorToken.TextPrimary, ColorToken.Card) >= text) shouldBe true
        (palette.ratio(ColorToken.TextPrimary, ColorToken.Background) >= text) shouldBe true
        // Resolving never edits what the user saved; the label in the editor says which were not applied.
        custom.lightOverrides[ColorToken.Card] shouldBe Color(0xFFF2F2F2)
        custom.lightOverrides[ColorToken.TextPrimary] shouldBe Color(0xFFEDEDED)
    }
}
