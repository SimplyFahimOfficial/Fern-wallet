package com.fernwallet.search

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class SearchPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot Search Screen`() {
        snapshot(theme) {
            SearchUiTest(theme == PaparazziTheme.Dark)
        }
    }

    @Test
    fun `snapshot Search Screen with filter chips and recent searches`() {
        snapshot(theme) {
            SearchFiltersUiTest(theme == PaparazziTheme.Dark)
        }
    }

    @Test
    fun `snapshot Search Screen with two transactions selected`() {
        snapshot(theme) {
            SearchSelectionUiTest(theme == PaparazziTheme.Dark)
        }
    }
}
