package com.fernwallet.design.api

import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.FernContext
import com.fernwallet.design.l0_system.FernColors
import com.fernwallet.design.l0_system.FernShapes
import com.fernwallet.design.l0_system.FernLegacyTypography

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
interface FernDesign {
    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    fun context(): FernContext

    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    fun typography(): FernLegacyTypography

    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    fun colors(theme: Theme, isDarkModeEnabled: Boolean): FernColors

    @Deprecated("Old design system. Use `:temp:old-design` and Material3")
    fun shapes(): FernShapes
}
