package com.fernwallet.ui.amount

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
    private val Thousand = BigDecimal(1_000)

    // Smallest to largest.
    private val Units = listOf(
        Thousand to "k",
        BigDecimal(1_000_000) to "m",
        BigDecimal(1_000_000_000) to "b",
    )

    private fun symbols(locale: Locale): DecimalFormatSymbols = DecimalFormatSymbols.getInstance(locale)

    /** Money in a normal currency: grouping and exactly two decimals, "1,234.50". */
    fun fiat(value: BigDecimal, locale: Locale = defaultLocale()): String = fixed(value, decimals = 2, locale)

    /** [value] with exactly [decimals] decimals (0 gives no decimal part at all). */
    fun fixed(value: BigDecimal, decimals: Int, locale: Locale = defaultLocale()): String {
        require(decimals >= 0) { "decimals must not be negative" }
        val fraction = if (decimals == 0) "" else "." + "0".repeat(decimals)
        return DecimalFormat("#,##0$fraction", symbols(locale)).format(value)
    }

    /** Up to [maxDecimals] decimals and none that are zero ("1,234.5", "7"): the form for small display spots. */
    fun upTo(value: BigDecimal, maxDecimals: Int, locale: Locale = defaultLocale()): String {
        require(maxDecimals >= 0) { "maxDecimals must not be negative" }
        val fraction = if (maxDecimals == 0) "" else "." + "#".repeat(maxDecimals)
        return DecimalFormat("###,###$fraction", symbols(locale)).format(value)
    }

    /**
     * Shortens big amounts for compact display (widgets, 100,000 and up on Home), e.g. 114,434.33 -> "114.43k".
     *
     * The unit is chosen from the raw amount (k from 1,000, m from 1,000,000, b from 1,000,000,000) and the value
     * is rounded half up to two decimals in that unit; only if rounding carries it to 1000 does it move to the
     * next unit, so 999,999 -> "1m" (not "1000k") while 995,000 stays "995k". Trailing zeros are dropped and the
     * locale's decimal separator is used.
     */
    fun compact(value: BigDecimal, locale: Locale = defaultLocale()): String {
        val absValue = value.abs()
        val sign = if (value.signum() < 0) "-" else ""
        var index = Units.indexOfLast { (unit, _) -> absValue >= unit }
        if (index < 0) {
            val rounded = absValue.setScale(2, RoundingMode.HALF_UP)
            if (rounded < Thousand) return "$sign${shortDecimal(rounded, locale)}"
            index = 0 // e.g. 999.996 rounds to 1000.00 -> "1k"
        }
        var scaled = absValue.divide(Units[index].first).setScale(2, RoundingMode.HALF_UP)
        if (scaled >= Thousand && index < Units.lastIndex) {
            index++
            scaled = absValue.divide(Units[index].first).setScale(2, RoundingMode.HALF_UP)
        }
        return "$sign${shortDecimal(scaled, locale)}${Units[index].second}"
    }

    private fun shortDecimal(value: BigDecimal, locale: Locale): String =
        DecimalFormat("0.##", symbols(locale)).apply { roundingMode = RoundingMode.HALF_UP }.format(value)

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
