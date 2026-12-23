package com.fernwallet.legacy

import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.fernwallet.ui.glass.GlassTier
import com.fernwallet.ui.glass.LocalGlassTierOverride
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.appContext
import com.fernwallet.design.FernContext
import com.fernwallet.design.api.FernDesign
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.api.fernContext
import com.fernwallet.design.api.systems.FernWalletDesign
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.utils.FernPreview
import com.fernwallet.domain.RootScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.NavigationRoot

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun fernWalletCtx(): FernWalletCtx = fernContext() as FernWalletCtx

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun rootView(): View = LocalView.current

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun rootActivity(): AppCompatActivity = LocalActivity.current as AppCompatActivity

@Composable
fun rootScreen(): RootScreen = LocalContext.current as RootScreen

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun FernWalletComponentPreview(
    theme: Theme = Theme.LIGHT,
    Content: @Composable BoxScope.() -> Unit
) {
    FernWalletPreview(
        theme = theme
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(UI.colors.pure),
            contentAlignment = Alignment.Center
        ) {
            Content()
        }
    }
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun FernWalletPreview(
    theme: Theme = Theme.LIGHT,
    appearance: AppearanceSettings = AppearanceSettings.Default,
    content: @Composable BoxWithConstraintsScope.() -> Unit
) {
    appContext = rootView().context
    FernPreview(
        theme = theme,
        design = appDesign(FernWalletCtx().also { it.appearance = appearance }),
    ) {
        // Previews and screenshot tests draw the same, device-independent opaque tier unless a test pins another.
        CompositionLocalProvider(LocalGlassTierOverride provides GlassTier.Opaque) {
            NavigationRoot(navigation = Navigation()) {
                content()
            }
        }
    }
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun appDesign(context: FernWalletCtx): FernDesign = object : FernWalletDesign() {
    override fun context(): FernContext = context
}
