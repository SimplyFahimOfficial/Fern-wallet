package com.fernwallet.home

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class HomePaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot Home Screen`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark)
        }
    }

    @Test
    fun `snapshot Home Screen with the balance and the income hidden`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark, hidden = true)
        }
    }

    @Test
    fun `snapshot Home Screen with compact rows`() {
        snapshot(theme) {
            HomeUiTest(theme == PaparazziTheme.Dark, compactRows = true)
        }
    }
}
