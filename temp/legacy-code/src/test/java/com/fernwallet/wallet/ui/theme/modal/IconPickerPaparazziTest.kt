package com.fernwallet.wallet.ui.theme.modal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.wallet.ui.theme.Fern
import org.junit.Rule
import org.junit.Test

/**
 * ICO-04: the icon picker's search as users see it: the button over the categories, the empty bar, results close to
 * the bar and the empty state, in both themes. The keyboard is not part of a Paparazzi frame; the bar's place above
 * it is checked in IconPickerSearchTest.
 */
class IconPickerPaparazziTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6_PRO, maxPercentDifference = 0.005)

    @Composable
    private fun Sheet(searchOpen: Boolean, query: String, selected: String? = "ic_vue_money_wallet") {
        Box(Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Elevated])) {
            IconPicker(
                selectedIcon = selected,
                color = Fern,
                searchOpen = searchOpen,
                query = query,
                onSearchOpen = {},
                onQueryChange = {},
                onIconSelected = {},
                onResultSelected = {},
            )
        }
    }

    private fun snapshot(theme: Theme, searchOpen: Boolean, query: String = "") =
        paparazzi.snapshot { FernWalletPreview(theme) { Sheet(searchOpen, query) } }

    @Test
    fun `collapsed search button, light`() = snapshot(Theme.LIGHT, searchOpen = false)

    @Test
    fun `collapsed search button, dark`() = snapshot(Theme.DARK, searchOpen = false)

    @Test
    fun `open search bar without a query keeps the categories, light`() = snapshot(Theme.LIGHT, searchOpen = true)

    @Test
    fun `results sit right above the bar, light`() = snapshot(Theme.LIGHT, searchOpen = true, query = "food")

    @Test
    fun `results sit right above the bar, dark`() = snapshot(Theme.DARK, searchOpen = true, query = "food")

    @Test
    fun `a short list of results stays next to the bar, light`() =
        snapshot(Theme.LIGHT, searchOpen = true, query = "pizza")

    @Test
    fun `no matching icons, light`() = snapshot(Theme.LIGHT, searchOpen = true, query = "qqqq")
}
