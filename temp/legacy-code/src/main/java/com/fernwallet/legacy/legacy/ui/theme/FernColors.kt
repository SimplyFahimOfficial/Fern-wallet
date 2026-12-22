package com.fernwallet.wallet.ui.theme

import androidx.annotation.ColorInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.lerp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.expenseInk
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.readableOn

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val White = Color(0xFFFAFAFA)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Black = Color(0xFF111114)

// Primary
/** Fern Wallet brand primary. */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Fern = Color(0xFF13876A)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Blue = Color(0xFF4CC3FF)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Green = Color(0xFF14CC9E)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Orange = Color(0xFFF29F30)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Red = Color(0xFFFF4060)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Red3 = Color(0xFFFF4CA6)

// Light
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val FernLight = Color(0xFFC6EEE1)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val GreenLight = Color(0xFFAAF2E0)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val OrangeLight = Color(0xFFFFDEB3)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val RedLight = Color(0xFFFFCCD5)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Red3Light = Color(0xFFFFCCE6)

// Dark
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val FernDark = Color(0xFF0B5747)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Purple1Dark = Color(0xFF622680)

val Purple = Color(0xFFA020F0)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val GreenDark = Color(0xFF0A664F)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val OrangeDark = Color(0xFF734B17)
// --------------------------------------------------------------------------------------------------

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val MediumBlack = Color(0xFF2B2C2D)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Gray = Color(0xFF939199)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val MediumWhite = Color(0xFFEFEEF0)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val Transparent = Color(0x00000000)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val GradientRed = Gradient(Red, Color(0xFFFF99AB))

val GradientPurple = Gradient(Purple, Color(0xFFED3EF7))

// Subtle, near-flat gradients: depth without the neon glow.
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val GradientGreen = Gradient(Green, Color(0xFF2ED6AC))

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val GradientOrangeRevert = Gradient(Color(0xFFF2CD9E), Orange)

/** Primary buttons and selection: the user's accent colour (Settings > Appearance). */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
val GradientFern: Gradient
    @Composable get() = paletteGradient(ColorToken.Accent)

/**
 * Income colour for *text*: the income colour, deepened on light surfaces until it reaches
 * WCAG AA (the bright default green is only ~2:1 on white).
 */
@Composable
fun incomeTextColor(): Color = FernTheme.palette[ColorToken.Income].readableOn(UI.colors.pure, TextContrast)

/**
 * Expense colour for *text* (negative cash flow): the user's expense colour, deepened or lightened until it reads on
 * the surface, the same way as [incomeTextColor].
 */
@Composable
fun expenseTextColor(): Color = FernTheme.palette[ColorToken.Expense].readableOn(UI.colors.pure, TextContrast)

/** Semantic colour for account transfers (distinct from the brand and from income). */
val TransferBlue: Color
    @Composable get() = FernTheme.palette[ColorToken.Transfer].readableOn(UI.colors.pure)
val GradientTransfer: Gradient
    @Composable get() = paletteGradient(ColorToken.Transfer)

/** Fill for income badges and buttons. */
@Composable
fun gradientIncome(): Gradient = paletteGradient(ColorToken.Income)

/** A subtle, near-flat gradient of a palette colour, the style of the original constants. */
@Composable
fun paletteGradient(token: ColorToken): Gradient {
    val color = FernTheme.palette[token]
    return Gradient(color, lerp(color, Color.White, GradientLift))
}

private const val TextContrast = 4.5f
private const val GradientLift = 0.08f

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Modifier.gradientCutBackgroundTop(
    pure: Color,
    density: Density,
    endY: Dp = 32.dp
): Modifier {
    return background(
        brush = Brush.verticalGradient(
            colors = listOf(
                Transparent,
                pure,
            ),
            endY = with(density) {
                endY.toPx()
            }
        )
    ).padding(top = 16.dp)
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Modifier.gradientCutBackgroundBottom(
    pure: Color,
    paddingBottom: Dp,
): Modifier {
    return background(
        brush = Brush.verticalGradient(
            colors = listOf(
                pure,
                Transparent
            ),
        )
    ).padding(bottom = paddingBottom)
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun pureBlur() = UI.colors.pure.copy(alpha = 0.95f)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun mediumBlur() = UI.colors.medium.copy(alpha = 0.95f)

/** The add/pay-expense button: the user's own Expense colour, else the calm text colour (see expenseInk). */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun gradientExpenses(): Gradient = Gradient.solid(FernTheme.palette.let { it[it.expenseInk()] })

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
data class Gradient(
    val startColor: Color,
    val endColor: Color
) {
    companion object {
        @Deprecated("Old design system. Use `:shared:ui:core` and Material3")
        fun from(gradient: com.fernwallet.design.l0_system.Gradient) =
            Gradient(gradient.startColor, gradient.endColor)

        @Deprecated("Old design system. Use `:shared:ui:core` and Material3")
        fun from(startColor: Int, endColor: Int?) = Gradient(
            startColor = startColor.toComposeColor(),
            endColor = (endColor ?: startColor).toComposeColor()
        )

        @Deprecated("Old design system. Use `:shared:ui:core` and Material3")
        fun solid(color: Color) = Gradient(color, color)

        @Deprecated("Old design system. Use `:shared:ui:core` and Material3")
        @Composable
        fun black() = Gradient(UI.colors.gray, UI.colors.pureInverse)
    }

    @Deprecated("Old design system. Use `:shared:ui:core` and Material3")
    fun asHorizontalBrush() = Brush.horizontalGradient(colors = listOf(startColor, endColor))

    @Deprecated("Old design system. Use `:shared:ui:core` and Material3")
    fun asVerticalBrush() = Brush.verticalGradient(colors = listOf(startColor, endColor))
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun findContrastTextColor(backgroundColor: Color): Color {
    return if (isDarkColor(backgroundColor.toArgb())) White else Black
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun isDarkColor(color: Color): Boolean {
    return isDarkColor(color.toArgb())
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun isDarkColor(@ColorInt color: Int): Boolean {
    return ColorUtils.calculateLuminance(color) <= 0.5
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Color.dynamicContrast(): Color {
    val pickedColor = this.toHSVSpec()

    return when {
        pickedColor.s >= 0.5f && pickedColor.v >= 0.4f -> {
            // Primary
            if (isDarkColor(this)) {
                lighten()
            } else {
                darken()
            }
        }

        pickedColor.s <= 0.5f && pickedColor.v >= 0.8f -> {
            // Light
            darken()
        }

        pickedColor.s >= 0.1f && pickedColor.v <= 0.6f -> {
            // Dark
            lighten()
        }

        else -> {
            if (isDarkColor(this)) {
                lighten()
            } else {
                darken()
            }
        }
    }
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Color.lighten(): Color {
    return this.hsv(
        s = 0.3f,
        v = 1f
    )
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Color.darken(): Color {
    return this.hsv(
        s = 0.6f,
        v = 0.5f
    )
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Color.toHSVSpec(): HSVSpec {
    val hsv = FloatArray(3)
    val color: Int = this.toArgb()
    android.graphics.Color.colorToHSV(color, hsv)
    return HSVSpec(hsv[0], hsv[1], hsv[2])
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
data class HSVSpec(
    val h: Float,
    val s: Float,
    val v: Float
)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Color.hsv(
    h: Float? = null,
    s: Float,
    v: Float
): Color {
    val hsv = FloatArray(3)
    val color: Int = this.toArgb()
    android.graphics.Color.colorToHSV(color, hsv)

    if (h != null) {
        hsv[0] = h
    }

    hsv[1] = s
    hsv[2] = v

    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun Int.toComposeColor() = Color(this)
