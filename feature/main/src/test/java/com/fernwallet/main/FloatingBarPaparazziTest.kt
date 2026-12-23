package com.fernwallet.main

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.accounts.AccountsSampleUi
import com.fernwallet.base.legacy.Theme
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

enum class BarTheme(val theme: Theme, val outer: PaparazziTheme) {
    Light(Theme.LIGHT, PaparazziTheme.Light),
    Dark(Theme.DARK, PaparazziTheme.Dark),
    Amoled(Theme.AMOLED_DARK, PaparazziTheme.Dark),
}

/**
 * The floating bar at rest over Home and over Accounts, in light, dark and AMOLED, in the opaque tier (the one every
 * device can draw, and the only one the JVM renderer shows; blur and refraction need a device).
 */
@RunWith(TestParameterInjector::class)
class FloatingBarPaparazziTest(
    @param:TestParameter
    private val bar: BarTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot floating bar with home selected`() = snapshot(bar.outer) {
        FernWalletPreview(bar.theme) {
            HomeSampleUi()
            floatingBar(MainTab.HOME)
        }
    }

    @Test
    fun `snapshot floating bar with accounts selected`() = snapshot(bar.outer) {
        FernWalletPreview(bar.theme) {
            AccountsSampleUi()
            floatingBar(MainTab.ACCOUNTS)
        }
    }

    @androidx.compose.runtime.Composable
    private fun androidx.compose.foundation.layout.BoxWithConstraintsScope.floatingBar(tab: MainTab) = BottomBar(
        tab = tab,
        selectTab = {},
        onAddIncome = {},
        onAddExpense = {},
        onAddTransfer = {},
        onAddPlannedPayment = {},
        showAddAccountModal = {},
    )
}
