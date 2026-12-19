package com.fernwallet.design.system.appearance

import android.content.Context
import android.os.Build
import androidx.annotation.VisibleForTesting
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color

/** "System colours" (the wallpaper's Material You scheme) exist from Android 12. The platform decides, nothing else. */
val systemColorsSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Screenshot tests set a fixed scheme here (the real one needs a device wallpaper); null otherwise. Public only
 * because the settings module's screenshot test sets it (`internal` is not visible across modules); nothing but
 * [systemColorScheme] reads it, and the test that sets it clears it afterwards.
 */
@set:VisibleForTesting
var testScheme: ColorScheme? = null

/**
 * The wallpaper scheme, or null below Android 12. A plain function: a composable that returns a value
 * can't be skipped, which the compose-stability check rejects.
 */
fun systemColorScheme(context: Context, dark: Boolean): ColorScheme? = when {
    testScheme != null -> testScheme
    !systemColorsSupported -> null
    dark -> dynamicDarkColorScheme(context)
    else -> dynamicLightColorScheme(context)
}

// Only these tokens follow the wallpaper; the money, progress and nav-bar-text colours stay Fern's, so
// income, expense and overdue mean the same thing whatever the wallpaper is. Order matters: surfaces
// first, then the colours that must read on them.
private fun ColorScheme.systemTokens(): List<Pair<ColorToken, Color>> = listOf(
    ColorToken.Background to surface,
    // The same roles as FernMaterial3Theme publishes them back: cards are the highest container, sheets one below.
    ColorToken.Card to surfaceContainerHighest,
    ColorToken.Elevated to surfaceContainerHigh,
    ColorToken.NavBar to surfaceContainer,
    ColorToken.TextPrimary to onSurface,
    ColorToken.TextSecondary to onSurfaceVariant,
    // `outline` draws borders of fields, checkboxes and switches (about 4.5:1); `outlineVariant` is the faint divider.
    ColorToken.Outline to outline,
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

/**
 * Adds the user's stored [overrides] on top of the wallpaper colours, except those that no longer read:
 * a colour picked against yesterday's wallpaper can be unreadable on today's. Such an override is only
 * not applied (the settings keep it, and it applies again when it reads), and the token keeps this
 * palette's colour, which for money and progress colours is Fern's.
 */
internal fun FernPalette.withReadableOverrides(overrides: Map<ColorToken, Color>): FernPalette {
    var kept = overrides
    var result = copy(colors = colors + kept)
    while (true) {
        val unreadable = ColorToken.entries.firstOrNull { token ->
            token in kept && result.contrastChecks(token, result[token]).any { !it.passes }
        } ?: return result.copy(overridden = kept.keys.toSet())
        kept = kept - unreadable
        result = result.copy(colors = result.colors + (unreadable to this[unreadable]))
    }
}
