package com.fernwallet.design.system.appearance

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.Test

class AppearanceTest {

    private val custom = AppearanceSettings(
        preset = AppearancePreset.Ivy,
        lightOverrides = mapOf(ColorToken.Income to Color(0xFF0A7A50)),
        darkOverrides = mapOf(ColorToken.Expense to Color(0xFFFF8899), ColorToken.Card to Color(0xFF223344)),
    )

    @Test
    fun `encode then decode keeps preset and both sets of custom colours`() {
        decodeAppearance(custom.encode()) shouldBe custom
    }

    @Test
    fun `missing or corrupt stored value falls back to the defaults`() {
        decodeAppearance(null) shouldBe AppearanceSettings.Default
        decodeAppearance("") shouldBe AppearanceSettings.Default
        decodeAppearance("not a setting") shouldBe AppearanceSettings.Default
        decodeAppearance("v9;preset=Ivy") shouldBe AppearanceSettings.Default
    }

    @Test
    fun `unknown tokens, bad hex and unknown presets are skipped, the rest is kept`() {
        val decoded = decodeAppearance("v1;preset=Gone;D.Nope=FF000000;D.Income=XYZ;D.Card=FF223344;Q.Card=1")
        decoded.preset shouldBe AppearancePreset.Fern
        decoded.darkOverrides shouldContainExactly mapOf(ColorToken.Card to Color(0xFF223344))
        decoded.lightOverrides.shouldBeEmpty()
    }

    @Test
    fun `a custom colour changes only that colour, only in its theme`() {
        val settings = AppearanceSettings.Default.withColor(dark = true, ColorToken.Income, Color.Magenta)
        val dark = settings.resolve(dark = true, trueBlack = false)
        val defaultDark = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)

        dark[ColorToken.Income] shouldBe Color.Magenta
        ColorToken.entries.filter { it != ColorToken.Income }.forEach { dark[it] shouldBe defaultDark[it] }
        settings.resolve(dark = false, trueBlack = false) shouldBe
            AppearanceSettings.Default.resolve(dark = false, trueBlack = false)
    }

    @Test
    fun `AMOLED makes the background black unless the user picked one`() {
        AppearanceSettings.Default.resolve(dark = true, trueBlack = true)[ColorToken.Background] shouldBe Color.Black
        AppearanceSettings.Default.resolve(dark = true, trueBlack = true)[ColorToken.NavBar] shouldBe Color.Black

        val picked = AppearanceSettings.Default.withColor(dark = true, ColorToken.Background, Color(0xFF101820))
        picked.resolve(dark = true, trueBlack = true)[ColorToken.Background] shouldBe Color(0xFF101820)
    }

    @Test
    fun `reset group clears only that group, null colour clears one token, preset clears all`() {
        val reset = custom.resetGroup(dark = true, ColorGroup.Money)
        reset.darkOverrides shouldContainExactly mapOf(ColorToken.Card to Color(0xFF223344))
        reset.lightOverrides shouldContainExactly custom.lightOverrides

        custom.withColor(dark = true, ColorToken.Card, null).darkOverrides.keys shouldBe setOf(ColorToken.Expense)

        val preset = custom.withPreset(AppearancePreset.Midnight)
        preset.preset shouldBe AppearancePreset.Midnight
        preset.lightOverrides.shouldBeEmpty()
        preset.darkOverrides.shouldBeEmpty()
    }

    @Test
    fun `Fern preset keeps the colours the app shipped with`() {
        val dark = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)
        dark[ColorToken.Background] shouldBe Color(0xFF111114)
        dark[ColorToken.Card] shouldBe Color(0xFF2B2C2D)
        dark[ColorToken.Income] shouldBe Color(0xFF14CC9E)
        dark[ColorToken.Accent] shouldBe Color(0xFF13876A)
        dark[ColorToken.Expense] shouldBe Color(0xFFF85149)

        val light = AppearanceSettings.Default.resolve(dark = false, trueBlack = false)
        light[ColorToken.Background] shouldBe Color(0xFFFAFAFA)
        light[ColorToken.Card] shouldBe Color(0xFFEFEEF0)
        light[ColorToken.Expense] shouldBe Color(0xFFC62828)
    }

    @Test
    fun `every named preset palette maps every color token in both themes`() {
        AppearancePreset.entries.forEach { preset ->
            listOf(false, true).forEach { dark ->
                preset.colors(dark).keys shouldBe ColorToken.entries.toSet()
            }
        }
    }

    private val systemSettings = AppearanceSettings.Default.withPreset(AppearancePreset.System)
    private val moneyTokens = ColorToken.entries.filter {
        it.group == ColorGroup.Money || it.group == ColorGroup.Progress
    }

    @Test
    fun `system colours follow the scheme and keep the money colours`() {
        val scheme = lightColorScheme(
            primary = Color(0xFF006A60),
            surface = Color(0xFFF4FBF8),
            onSurface = Color(0xFF161D1C),
        )
        val palette = systemSettings.resolve(dark = false, trueBlack = false, systemScheme = scheme)
        val fern = AppearanceSettings.Default.resolve(dark = false, trueBlack = false)

        palette[ColorToken.Accent] shouldBe Color(0xFF006A60)
        palette[ColorToken.Fab] shouldBe Color(0xFF006A60)
        palette[ColorToken.Background] shouldBe Color(0xFFF4FBF8)
        moneyTokens.forEach { palette[it] shouldBe fern[it] }
    }

    @Test
    fun `a scheme token that would be unreadable keeps the Fern colour`() {
        // Text the same colour as the surface: the text must stay Fern's, the surface may follow.
        val scheme = darkColorScheme(surface = Color(0xFF202020), onSurface = Color(0xFF202020))
        val palette = systemSettings.resolve(dark = true, trueBlack = false, systemScheme = scheme)
        val fern = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)

        palette[ColorToken.Background] shouldBe Color(0xFF202020)
        palette[ColorToken.TextPrimary] shouldBe fern[ColorToken.TextPrimary]
    }

    @Test
    fun `system colours pass the readability rules in light, dark and AMOLED`() {
        val schemes = listOf(
            lightColorScheme(primary = Color(0xFFFFEB3B), surface = Color(0xFFFFFFFF), onSurface = Color(0xFFFFFFE0)),
            darkColorScheme(primary = Color(0xFF101010), surface = Color(0xFF101010), onSurface = Color(0xFF181818)),
            darkColorScheme(),
            lightColorScheme(),
        )
        val failures = schemes.flatMap { scheme ->
            listOf(false to false, true to false, true to true).flatMap { (dark, amoled) ->
                val palette = systemSettings.resolve(dark, amoled, scheme)
                ColorToken.entries.flatMap { token ->
                    palette.contrastChecks(token, palette[token]).filterNot { it.passes }
                        .map { "dark=$dark amoled=$amoled $token vs ${it.against}: ${it.ratio}" }
                }
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `true black wins over the wallpaper and without a scheme System is Fern`() {
        val amoled = systemSettings.resolve(dark = true, trueBlack = true, systemScheme = darkColorScheme())
        amoled[ColorToken.Background] shouldBe Color.Black
        amoled[ColorToken.NavBar] shouldBe Color.Black

        systemSettings.resolve(dark = true, trueBlack = false) shouldBe
            AppearanceSettings.Default.resolve(dark = true, trueBlack = false)
    }

    @Test
    fun `the System preset survives persistence and a user colour still wins`() {
        val custom = systemSettings.withColor(dark = false, ColorToken.Income, Color(0xFF00AA00))
        decodeAppearance(custom.encode()) shouldBe custom
        val palette = custom.resolve(dark = false, trueBlack = false, systemScheme = lightColorScheme())
        palette[ColorToken.Income] shouldBe Color(0xFF00AA00)
    }

    @Test
    fun `a custom colour that no longer reads on a new wallpaper is not applied but stays stored`() {
        // Light text picked for a dark wallpaper, then the wallpaper turns light.
        val custom = systemSettings
            .withColor(dark = false, ColorToken.TextPrimary, Color(0xFFF2F2F2))
            .withColor(dark = false, ColorToken.Income, Color(0xFFF8F8F0))
            .withColor(dark = false, ColorToken.Accent, Color(0xFF7A00C8))
        val lightWallpaper = lightColorScheme(surface = Color(0xFFF4FBF8), onSurface = Color(0xFF161D1C))
        val fern = AppearanceSettings.Default.resolve(dark = false, trueBlack = false)

        val palette = custom.resolve(dark = false, trueBlack = false, systemScheme = lightWallpaper)

        palette[ColorToken.TextPrimary] shouldBe Color(0xFF161D1C) // the wallpaper's text, not the stale override
        palette[ColorToken.Income] shouldBe fern[ColorToken.Income] // Fern's money colour, not unreadable
        palette[ColorToken.Accent] shouldBe Color(0xFF7A00C8) // readable overrides are kept
        custom.lightOverrides[ColorToken.TextPrimary] shouldBe Color(0xFFF2F2F2) // settings untouched
        decodeAppearance(custom.encode()) shouldBe custom

        // And it applies again when it reads: the same light text on a dark wallpaper in dark mode.
        val dark = systemSettings.withColor(dark = true, ColorToken.TextPrimary, Color(0xFFF2F2F2))
        val darkWallpaper = darkColorScheme(surface = Color(0xFF101414), onSurface = Color(0xFFDDE4E2))
        dark.resolve(dark = true, trueBlack = false, systemScheme = darkWallpaper)[ColorToken.TextPrimary] shouldBe
            Color(0xFFF2F2F2)
    }

    @Test
    fun `whatever overrides are stored, System colours pass the readability rules after any wallpaper change`() {
        val overrides = ColorToken.entries.associateWith { Color(0xFF808080) }
        val settings = AppearanceSettings(AppearancePreset.System, overrides, overrides)
        val wallpapers = listOf(lightColorScheme(), darkColorScheme(), lightColorScheme(surface = Color(0xFF808080)))
        val failures = wallpapers.flatMap { scheme ->
            listOf(false to false, true to false, true to true).flatMap { (dark, amoled) ->
                val palette = settings.resolve(dark, amoled, scheme)
                ColorToken.entries.flatMap { token ->
                    palette.contrastChecks(token, palette[token]).filterNot { it.passes }
                        .map { "dark=$dark amoled=$amoled $token vs ${it.against}: ${it.ratio}" }
                }
            }
        }
        failures shouldBe emptyList()
    }

    private val namedPresets = AppearancePreset.entries.filter { it != AppearancePreset.System }
    private val modes = listOf(false to false, true to false, true to true) // light, dark, AMOLED

    @Test
    fun `the default expense red reads as bold text and carries a white arrow, in every preset and mode`() {
        val failures = namedPresets.flatMap { preset ->
            modes.flatMap { (dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                val expense = palette[ColorToken.Expense]
                listOfNotNull(
                    "$preset dark=$dark arrow".takeIf { contrastRatio(expense, Color.White) < 3f },
                    "$preset dark=$dark card".takeIf { contrastRatio(expense, palette[ColorToken.Card]) < 3f },
                    "$preset dark=$dark page".takeIf { contrastRatio(expense, palette[ColorToken.Background]) < 3f },
                    "$preset dark=$dark not red".takeIf {
                        expense.red < 2 * expense.green || expense.red < 2 * expense.blue
                    },
                )
            }
        }
        failures shouldBe emptyList()
    }

    @Test
    fun `buttons and charts keep the text colour unless the user picked an expense colour`() {
        namedPresets.forEach { preset ->
            modes.forEach { (dark, amoled) ->
                val palette = AppearanceSettings.Default.withPreset(preset).resolve(dark, amoled)
                palette.expenseInk() shouldBe ColorToken.TextPrimary
            }
        }

        val picked = Color(0xFF8A3FFC)
        val own = AppearanceSettings.Default.withColor(dark = true, ColorToken.Expense, picked).resolve(true, false)
        own.expenseInk() shouldBe ColorToken.Expense
        own[own.expenseInk()] shouldBe picked
        // Only for the theme it was picked for.
        AppearanceSettings.Default.withColor(dark = true, ColorToken.Expense, picked).resolve(false, false)
            .expenseInk() shouldBe ColorToken.TextPrimary
    }

    @Test
    fun `an expense colour that does not read is not applied, so buttons and charts stay on the text colour`() {
        // Same as the card: it would vanish.
        val invisible = AppearanceSettings.Default.withColor(dark = true, ColorToken.Expense, Color(0xFF2B2C2D))
            .resolve(true, false)
        invisible.expenseInk() shouldBe ColorToken.TextPrimary
        invisible[ColorToken.Expense] shouldBe AppearanceSettings.Default.resolve(true, false)[ColorToken.Expense]
    }

    @Test
    fun `a badge gets a white arrow where white reads and a dark one on the default income green`() {
        Color(0xFFF85149).onBadge() shouldBe Color.White
        Color(0xFFC62828).onBadge() shouldBe Color.White
        Color(0xFF3D6FE0).onBadge() shouldBe Color.White
        val green = Color(0xFF14CC9E)
        green.onBadge() shouldBe green.contentColor()
        (contrastRatio(green.onBadge(), green) >= 4.5f) shouldBe true
    }
}
