package com.ivy.ui.amount

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * The one way amounts become text (DSN-04), for the app, widget and notifications. Takes [BigDecimal] so rounding
 * happens once, here; the digits, grouping and decimal separators come from the locale. A minus is the locale's own
 * minus sign (a hyphen in most), because the same text is read back by the amount fields.
 */
object AmountFormat {
    private const val CryptoDecimals = 9
    private val TWO = BigDecimal(2)

    private fun symbols(locale: Locale): DecimalFormatSymbols = DecimalFormatSymbols.getInstance(locale)

    /** Money in a normal currency: grouping and exactly two decimals, "1,234.50". */
    fun fiat(value: BigDecimal, locale: Locale = defaultLocale()): String = fixed(value, decimals = 2, locale)

    /** [value] with exactly [decimals] decimals (0 gives no decimal part at all). */
    fun fixed(value: BigDecimal, decimals: Int, locale: Locale = defaultLocale()): String {
        require(decimals >= 0) { "decimals must not be negative" }
        val fraction = if (decimals == 0) "" else "." + "0".repeat(decimals)
        return DecimalFormat("#,##0$fraction", symbols(locale)).format(value)
    }

    /** A crypto amount: up to nine decimals, without trailing zeros and without a dangling separator. */
    fun crypto(value: BigDecimal, locale: Locale = defaultLocale()): String {
        val symbols = symbols(locale)
        val text = DecimalFormat("###,###,##0." + "0".repeat(CryptoDecimals), symbols).format(value)
        val trimmed = text.trimEnd(symbols.zeroDigit).let {
            if (it.lastOrNull() == symbols.decimalSeparator) it.dropLast(1) else it
        }
        return trimmed.ifEmpty { symbols.zeroDigit.toString() }
    }

    /**
     * The [BigDecimal] to show for a stored [Double] that will be rounded to [decimals]. It is the shortest decimal
     * that reads back as the double (0.1 stays 0.1, not 0.1000000000000000055...), except when that decimal sits
     * exactly halfway between two roundings: then the double's exact value decides the direction, as `DecimalFormat`
     * always did with doubles. A stored 0.005 is 0.00500000000000000010..., so it shows as "0.01", not as a
     * half-even "0.00".
     * [value] must be finite.
     */
    fun decimalOf(value: Double, decimals: Int): BigDecimal {
        val shortest = BigDecimal.valueOf(value)
        if (shortest.scale() <= decimals) return shortest
        val kept = shortest.setScale(decimals, RoundingMode.DOWN)
        val half = BigDecimal.ONE.movePointLeft(decimals).divide(TWO)
        val isHalfway = shortest.subtract(kept).abs().compareTo(half) == 0
        return if (isHalfway) BigDecimal(value) else shortest
    }

    fun format(value: BigDecimal, isCrypto: Boolean, locale: Locale = defaultLocale()): String =
        if (isCrypto) crypto(value, locale) else fiat(value, locale)

    // `DecimalFormat(pattern)` without symbols uses this locale; so does the old formatting.
    private fun defaultLocale(): Locale = Locale.getDefault(Locale.Category.FORMAT)
}
