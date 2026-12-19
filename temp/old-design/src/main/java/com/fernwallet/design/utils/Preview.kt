package com.fernwallet.design.utils

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.fernwallet.base.resource.AndroidResourceProvider
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.time.impl.DeviceTimeProvider
import com.fernwallet.base.time.impl.StandardTimeConverter
import com.fernwallet.design.FernContext
import com.fernwallet.design.api.FernDesign
import com.fernwallet.design.api.FernUI
import com.fernwallet.design.api.systems.FernWalletDesign
import com.fernwallet.design.l0_system.UI
import com.fernwallet.ui.time.impl.AndroidDevicePreferences
import com.fernwallet.ui.time.impl.FernTimeFormatter

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun FernComponentPreview(
    modifier: Modifier = Modifier,
    design: FernDesign = defaultDesign(),
    theme: Theme = Theme.LIGHT,
    content: @Composable BoxScope.() -> Unit
) {
    FernPreview(
        design = design,
        theme = theme
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(UI.colors.pure),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun FernPreview(
    design: FernDesign,
    theme: Theme = Theme.LIGHT,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    design.context().switchTheme(theme = theme)
    val timeProvider = DeviceTimeProvider()
    val timeConverter = StandardTimeConverter(timeProvider)
    FernUI(
        design = design,
        content = content,
        timeConverter = timeConverter,
        timeProvider = timeProvider,
        timeFormatter = FernTimeFormatter(
            resourceProvider = AndroidResourceProvider(LocalContext.current),
            timeProvider = timeProvider,
            converter = timeConverter,
            devicePreferences = AndroidDevicePreferences(LocalContext.current)
        )
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun defaultDesign(): FernDesign = object : FernWalletDesign() {
    override fun context(): FernContext = object : FernContext() {
    }
}
