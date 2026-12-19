package com.fernwallet.settings.appearance

import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.design.l0_system.UI
import com.fernwallet.base.legacy.Theme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.design.system.appearance.AppearancePreset
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.testScheme
import com.fernwallet.design.system.appearance.withColor
import com.fernwallet.design.system.appearance.withPreset
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DSN-06: System colours drawn from a fixed, synthetic wallpaper scheme (a real one needs a device). The
 * stored overrides include text and an income colour picked for another wallpaper, which must not be
 * applied here, and an accent that reads and must be.
 */
@RunWith(TestParameterInjector::class)
class AppearanceSystemColorsPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @After
    fun resetScheme() {
        testScheme = null
    }

    @Test
    fun `snapshot appearance screen with system colours`() {
        val dark = theme == PaparazziTheme.Dark
        testScheme = if (dark) {
            darkColorScheme(
                primary = Color(0xFF4FD8C4),
                secondary = Color(0xFFB1CCC6),
                surface = Color(0xFF0E1514),
                onSurface = Color(0xFFDDE4E2),
                onSurfaceVariant = Color(0xFFBEC9C6),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF006A60),
                secondary = Color(0xFF4A635F),
                surface = Color(0xFFF4FBF8),
                onSurface = Color(0xFF161D1C),
                onSurfaceVariant = Color(0xFF3F4947),
            )
        }
        val appearance = AppearanceSettings.Default.withPreset(AppearancePreset.System)
            .withColor(dark, ColorToken.TextPrimary, if (dark) Color(0xFF20201F) else Color(0xFFF2F2F2))
            .withColor(dark, ColorToken.Income, if (dark) Color(0xFF181810) else Color(0xFFF8F8F0))
            .withColor(dark, ColorToken.Fab, Color(0xFF7A00C8))
        snapshot(theme) {
            AppearanceScreenUiTest(isDark = dark, appearance = appearance)
        }
    }

    @Test
    fun `snapshot preset row with a saved System choice on a phone before Android 12`() {
        val dark = theme == PaparazziTheme.Dark
        val appearance = AppearanceSettings.Default.withPreset(AppearancePreset.System)
        snapshot(theme) {
            FernWalletPreview(theme = if (dark) Theme.DARK else Theme.LIGHT, appearance = appearance) {
                Column(Modifier.background(UI.colors.pure).padding(vertical = 16.dp)) {
                    // scrolled to the end, where the System card is
                    PresetRow(
                        appearance = appearance,
                        dark = dark,
                        systemSupported = false,
                        scroll = rememberScrollState(initial = Int.MAX_VALUE),
                    ) {}
                }
            }
        }
    }
}
