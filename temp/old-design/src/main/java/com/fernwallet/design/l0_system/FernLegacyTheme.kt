package com.fernwallet.design.l0_system

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.api.FernDesign
import androidx.compose.ui.graphics.lerp
import com.fernwallet.design.system.FernMaterial3Theme
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.systemColorScheme
import com.fernwallet.design.system.appearance.resolve

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
val LocalFernColors = compositionLocalOf<FernColors> { error("No FernColors") }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
val LocalFernTypography = compositionLocalOf<FernLegacyTypography> { error("No FernLegacyTypography") }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
val LocalFernShapes = compositionLocalOf<FernShapes> { error("No FernShapes") }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
object UI {
    val colors: FernColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFernColors.current

    val typo: FernLegacyTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalFernTypography.current

    val shapes: FernShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalFernShapes.current
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun FernLegacyTheme(
    theme: Theme,
    design: FernDesign,
    appearance: AppearanceSettings = AppearanceSettings.Default,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val isTrueBlack = theme == Theme.AMOLED_DARK
    val dark = when (theme) {
        Theme.LIGHT -> false
        Theme.DARK, Theme.AMOLED_DARK -> true
        Theme.AUTO -> isDarkTheme
    }
    val context = LocalContext.current
    val scheme = remember(context, dark) { systemColorScheme(context, dark) }
    val palette = remember(appearance, dark, isTrueBlack, scheme) { appearance.resolve(dark, isTrueBlack, scheme) }
    // `design` is a new object on every call site recomposition and colors()/typography()/shapes()
    // build new objects each time. Providing a new instance through the CompositionLocals would
    // recompose every UI.colors/UI.typo/UI.shapes reader in the screen, so build them once per theme.
    val colors = remember(theme, isDarkTheme, palette) { design.colors(theme, isDarkTheme).withPalette(palette) }
    val typography = remember { design.typography() }
    val shapes = remember { design.shapes() }

    CompositionLocalProvider(
        LocalFernColors provides colors,
        LocalFernTypography provides typography,
        LocalFernShapes provides shapes
    ) {
        val view = LocalView.current
        if (!view.isInEditMode && view.context is Activity) {
            SideEffect {
                val window = (view.context as Activity).window
                window.statusBarColor = Color.Transparent.toArgb()
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = colors.isLight
                    // Follow the app theme, not the system one (e.g. app light, system dark).
                    isAppearanceLightNavigationBars = colors.isLight
                }
            }
        }

        FernMaterial3Theme(
            dark = !colors.isLight,
            isTrueBlack = isTrueBlack,
            palette = palette,
            content = content,
        )
    }
}

// The old colour slots, filled from the user's palette. The "1" variants are tints of their colour.
private fun FernColors.withPalette(palette: FernPalette): FernColors {
    val base = this
    val background = palette[ColorToken.Background]
    val text = palette[ColorToken.TextPrimary]
    fun tint(token: ColorToken) = lerp(palette[token], background, TintMix)
    return object : FernColors {
        override val pure = background
        override val pureInverse = text
        override val gray = palette[ColorToken.TextSecondary]
        override val medium = palette[ColorToken.Card]
        override val mediumInverse = base.mediumInverse
        override val primary = palette[ColorToken.Accent]
        override val primary1 = lerp(palette[ColorToken.Accent], text, if (palette.isLight) 0.4f else 0.75f)
        override val green = palette[ColorToken.Income]
        override val green1 = tint(ColorToken.Income)
        override val orange = palette[ColorToken.Upcoming]
        override val orange1 = tint(ColorToken.Upcoming)
        override val red = palette[ColorToken.Overdue]
        override val red1 = tint(ColorToken.Overdue)
        override val red1Inverse = lerp(palette[ColorToken.Overdue], text, TintMix)
        override val isLight = palette.isLight
    }
}

private const val TintMix = 0.55f
