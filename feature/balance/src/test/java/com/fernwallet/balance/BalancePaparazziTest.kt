package com.fernwallet.balance

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(TestParameterInjector::class)
class BalancePaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot Net worth and cash flow`() {
        snapshot(theme) {
            BalanceScreenUiTest(theme == PaparazziTheme.Dark)
        }
    }

    @Test
    fun `snapshot Net worth and cash flow with the balance hidden`() {
        snapshot(theme) {
            BalanceScreenHiddenUiTest(theme == PaparazziTheme.Dark)
        }
    }
}
