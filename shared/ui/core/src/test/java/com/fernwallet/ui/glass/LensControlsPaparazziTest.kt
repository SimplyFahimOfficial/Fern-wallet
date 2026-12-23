package com.fernwallet.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.fernwallet.design.system.FernMaterial3Theme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

enum class LensMode(val dark: Boolean, val trueBlack: Boolean) {
    Light(false, false), Dark(true, false), Amoled(true, true)
}

enum class LensVariant(val rtl: Boolean, val fontScale: Float) {
    Default(false, 1f)
}

/**
 * The drawn lens controls at rest, in the three themes, with the system bars shown. What these show is the resting
 * look: a lens held by a finger or caught mid-spring is not a still image.
 *
 * There is no right-to-left or 200 % font image. A Paparazzi variant with either (and `showSystemUi = false`, which
 * is why the system bars are on here) made the system-bar icons of later Paparazzi tests in this module render
 * differently on about every other run. Those two cases are exercised as behaviour, not as pictures: taps on the
 * cells, segments and bar in both directions (`LensPointerTest`, `FloatingBarTest`), the segmented control and the day
 * picker at large font sizes (`LensControlsTest`, `LensPointerTest`). How the lens looks in RTL or at 200 % is not
 * checked by any test.
 */
@RunWith(TestParameterInjector::class)
class LensControlsPaparazziTest(
    @param:TestParameter private val mode: LensMode,
    @param:TestParameter private val variant: LensVariant,
) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(fontScale = variant.fontScale),
        showSystemUi = true,
        maxPercentDifference = 0.001,
    )

    @Test
    fun `segmented control, switches, day picker and slide to confirm`() = paparazzi.snapshot {
        FernMaterial3Theme(dark = mode.dark, isTrueBlack = mode.trueBlack) {
            val direction = if (variant.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Column(
                    Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background]).padding(16.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                ) {
                    LensSegmentedControl(
                        options = listOf("Week", "Month", "Year"),
                        selected = "Month",
                        onSelect = {},
                        label = { it },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("On", color = FernTheme.palette[ColorToken.TextPrimary])
                        LensSwitch(
                            checked = true,
                            onCheckedChange = {},
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Text("Off", color = FernTheme.palette[ColorToken.TextPrimary])
                        LensSwitch(
                            checked = false,
                            onCheckedChange = {},
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                    LensDayPicker(selected = 12, days = 31, onSelect = {}, describe = { "Day $it" })
                    SlideToConfirm(label = "Delete", onConfirm = {}, modifier = Modifier.width(260.dp))
                }
            }
        }
    }
}
