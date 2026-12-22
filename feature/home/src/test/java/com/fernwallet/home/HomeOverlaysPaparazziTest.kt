package com.fernwallet.home

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class HomeOverlaysPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot period picker`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark, overlay = HomeSampleOverlay.PeriodPicker)
        }
    }

    @Test
    fun `snapshot more menu`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark, overlay = HomeSampleOverlay.MoreMenu)
        }
    }

    @Test
    fun `snapshot more menu with the balance hidden shows no amount left to spend`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark, overlay = HomeSampleOverlay.MoreMenu, hidden = true)
        }
    }

    @Test
    fun `snapshot more menu after the one-time cards are dismissed`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark, overlay = HomeSampleOverlay.MoreMenuCardsDismissed)
        }
    }
}
