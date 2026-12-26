package com.fernwallet.design.system.appearance

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/** WCAG 2 contrast ratio, from 1 (same colour) to 21 (black on white). */
fun contrastRatio(a: Color, b: Color): Float {
    val la = a.copy(alpha = 1f).luminance() + LuminanceFlare
    val lb = b.copy(alpha = 1f).luminance() + LuminanceFlare
    return maxOf(la, lb) / minOf(la, lb)
}

/** Black or white, whichever reads better on this colour. */
fun Color.contentColor(): Color =
    if (contrastRatio(this, OnLight) >= contrastRatio(this, OnDark)) OnLight else OnDark

/**
 * The arrow or glyph on a filled badge of this colour: white where it reads (3:1, WCAG's floor for graphics),
 * else black or white, whichever reads better. A default green fill gets a dark arrow, a default red one a white arrow.
 */
fun Color.onBadge(): Color = if (contrastRatio(this, Color.White) >= BadgeGlyphContrast) Color.White else contentColor()

/**
 * This colour, moved towards black or white just enough to reach [minContrast] on [background].
 * Lets one income green work as a badge fill and as readable text on both light and dark.
 */
fun Color.readableOn(background: Color, minContrast: Float = 3f): Color {
    val target = background.contentColor()
    var step = 0
    var result = this
    while (contrastRatio(result, background) < minContrast && step < ReadableSteps) {
        step++
        result = lerp(this, target, step / ReadableSteps.toFloat())
    }
    return result
}

/**
 * A palette colour used as small text (under 18 sp): the colour itself where it already reads, else moved just
 * enough towards black or white to reach WCAG AA (4.5:1) on every surface the text can sit on. Income, expense and
 * error colours are fills and bars first, and fall to 2:1 to 3.4:1 as light-theme text.
 */
fun FernPalette.smallText(token: ColorToken): Color =
    listOf(ColorToken.Background, ColorToken.Card, ColorToken.Elevated)
        .fold(this[token]) { colour, surface -> colour.readableOn(this[surface], AaTextContrast) }

/**
 * The border of a field, checkbox or switch: the palette's outline, moved to 3:1 on the screen and on cards.
 * Dividers keep the raw, fainter token.
 */
fun FernPalette.controlBorder(): Color =
    this[ColorToken.Outline].readableOn(this[ColorToken.Background]).readableOn(this[ColorToken.Card])

/** Accepts RRGGBB or AARRGGBB, with or without '#'. */
fun parseHexColor(text: String): Color? {
    val hex = text.trim().removePrefix("#")
    val value = hex
        .takeIf { (it.length == RgbDigits || it.length == ArgbDigits) && it.all { c -> c in HexChars } }
        ?.toLong(radix = 16)
    return value?.let { Color(if (hex.length == RgbDigits) it or OpaqueAlpha else it) }
}

fun Color.toHex(withAlpha: Boolean = false): String {
    val argb = toArgb().toLong() and ArgbMask
    return if (withAlpha) "%08X".format(argb) else "%06X".format(argb and RgbMask)
}

private val OnLight = Color(0xFF111114)
private val OnDark = Color(0xFFFAFAFA)
private const val ReadableSteps = 10
private const val AaTextContrast = 4.5f
private const val BadgeGlyphContrast = 3f

// WCAG's allowance for screen flare in the contrast formula.
private const val LuminanceFlare = 0.05f
private const val RgbDigits = 6
private const val ArgbDigits = 8
private const val HexChars = "0123456789abcdefABCDEF"
private const val OpaqueAlpha = 0xFF000000
private const val ArgbMask = 0xFFFFFFFF
private const val RgbMask = 0xFFFFFFL
