package com.fernwallet.design

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.system.appearance.AppearanceSettings

@Deprecated("Legacy code. Don't use it, please.")
abstract class FernContext {
    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    var theme: Theme by mutableStateOf(Theme.LIGHT)
        private set

    /** Colours the user picked in Settings > Appearance. Loaded at start, before the first screen. */
    var appearance: AppearanceSettings by mutableStateOf(AppearanceSettings.Default)

    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    var screenWidth: Int = -1
        get() {
            return if (field > 0) field else throw IllegalStateException("screenWidth not initialized")
        }

    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    var screenHeight: Int = -1
        get() {
            return if (field > 0) field else throw IllegalStateException("screenHeight not initialized")
        }

    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    fun switchTheme(theme: Theme) {
        this.theme = theme
    }
}
