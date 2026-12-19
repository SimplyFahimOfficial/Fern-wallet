package com.fernwallet.main

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.base.legacy.Theme
import com.fernwallet.home.HomeSampleOverlay
import com.fernwallet.home.HomeSampleUi
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

/** Home's sheets must cover the bottom bar and the + button (they didn't inside AnimatedContent). */
@RunWith(TestParameterInjector::class)
class MainOverlayLayeringPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `snapshot period picker above bottom bar`() {
        snapshot(theme) {
            FernWalletPreview(if (theme == PaparazziTheme.Dark) Theme.DARK else Theme.LIGHT) {
                MainTabs(
                    tab = MainTab.HOME,
                    home = { HomeSampleUi(overlay = HomeSampleOverlay.PeriodPicker) },
                    accounts = {},
                )
                BottomBar(
                    tab = MainTab.HOME,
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
}
