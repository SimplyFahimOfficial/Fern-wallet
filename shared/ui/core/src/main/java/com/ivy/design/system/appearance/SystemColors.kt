package com.ivy.design.system.appearance

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** "System colours" (the wallpaper's Material You scheme) exist from Android 12. */
val systemColorsSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** The wallpaper scheme, or null below Android 12. */
@Composable
fun rememberSystemColorScheme(dark: Boolean): ColorScheme? {
    if (!systemColorsSupported) return null
    val context = LocalContext.current
    return remember(context, dark) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
}

// Only these tokens follow the wallpaper; the money, progress and nav-bar-text colours stay Fern's, so
// income, expense and overdue mean the same thing whatever the wallpaper is. Order matters: surfaces
// first, then the colours that must read on them.
private fun ColorScheme.systemTokens(): List<Pair<ColorToken, Color>> = listOf(
    ColorToken.Background to surface,
    ColorToken.Card to surfaceContainerHigh,
    ColorToken.Elevated to surfaceContainerHighest,
    ColorToken.NavBar to surfaceContainer,
    ColorToken.TextPrimary to onSurface,
    ColorToken.TextSecondary to onSurfaceVariant,
    ColorToken.Outline to outlineVariant,
    ColorToken.Accent to primary,
    ColorToken.Fab to primary,
    ColorToken.AccentSecondary to secondary,
    ColorToken.NavSelected to primary,
    ColorToken.NavUnselected to onSurfaceVariant,
)

/**
 * [base] with the wallpaper's colours applied one token at a time. A colour that would break one of the
 * [contrastChecks] against what is already in place is skipped and the token keeps its [base] colour.
 * Background and NavBar are skipped in true black, which the user chose over the wallpaper.
 */
internal fun FernPalette.withSystemColors(scheme: ColorScheme, keepBlack: Boolean): FernPalette =
    scheme.systemTokens().fold(this) { palette, (token, candidate) ->
        val locked = keepBlack && (token == ColorToken.Background || token == ColorToken.NavBar)
        val opaque = candidate.copy(alpha = 1f)
        if (locked || !palette.contrastChecks(token, opaque).all { it.passes }) {
            palette
        } else {
            palette.copy(colors = palette.colors + (token to opaque))
        }
    }
