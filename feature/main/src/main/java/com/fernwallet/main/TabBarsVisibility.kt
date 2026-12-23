package com.fernwallet.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.fernwallet.legacy.data.model.MainTab

/**
 * Whether the floating bar and the + are shown, for whichever tab is on screen. Home and Accounts both report into
 * it (each only while it is the selected tab, see `hideBarsOnScroll`), so the two tabs behave the same.
 */
@Stable
class TabBarsVisibility {
    var visible by mutableStateOf(true)
        private set

    fun onChange(visible: Boolean) {
        this.visible = visible
    }
}

/** A tab change always starts with the bar shown, whatever the other tab was doing when it was left. */
@Composable
fun rememberTabBarsVisibility(tab: MainTab): TabBarsVisibility {
    val bars = remember { TabBarsVisibility() }
    LaunchedEffect(tab) { bars.onChange(true) }
    return bars
}
