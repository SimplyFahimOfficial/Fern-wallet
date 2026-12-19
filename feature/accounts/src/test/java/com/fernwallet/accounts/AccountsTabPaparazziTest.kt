package com.fernwallet.accounts

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class AccountsTabPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot accountTab nonCompact composable`() {
        snapshot(theme) {
            AccountsTabNonCompactUITest(theme == PaparazziTheme.Dark)
        }
    }

    @Test
    fun `snapshot accountTab compact composable`() {
        snapshot(theme) {
            AccountsTabCompactUITest(theme == PaparazziTheme.Dark)
        }
    }
}