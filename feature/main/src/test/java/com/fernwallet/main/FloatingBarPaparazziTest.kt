package com.fernwallet.main

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.base.legacy.Theme
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The floating bar at rest over Home, in the opaque tier (the one every device can draw, and the only one the
 * JVM renderer shows; blur and refraction need a device). Home selected and Accounts selected.
 */
@RunWith(TestParameterInjector::class)
class FloatingBarPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot floating bar with home selected`() = bar(MainTab.HOME)

    @Test
    fun `snapshot floating bar with accounts selected`() = bar(MainTab.ACCOUNTS)

    private fun bar(tab: MainTab) = snapshot(theme) {
        FernWalletPreview(if (theme == PaparazziTheme.Dark) Theme.DARK else Theme.LIGHT) {
            HomeSampleUi()
            BottomBar(
                tab = tab,
                selectTab = {},
                onAddIncome = {},
                onAddExpense = {},
                onAddTransfer = {},
                onAddPlannedPayment = {},
                showAddAccountModal = {},
            )
        }
    }
}
