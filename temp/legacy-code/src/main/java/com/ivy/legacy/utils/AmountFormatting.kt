package com.ivy.legacy.utils

import com.ivy.ui.amount.AmountFormat
import com.ivy.wallet.domain.data.IvyCurrency
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.truncate

const val MILLION = 1000000
const val N_100K = 100000
const val THOUSAND = 1000

fun String.amountToDoubleOrNull(): Double? {
    return this.normalizeAmount().toDoubleOrNull()
}

fun String.amountToDouble(): Double {
    return this.normalizeAmount().toDouble()
}

fun String.normalizeAmount(): String {
    return this.removeGroupingSeparator()
        .normalizeDecimalSeparator()
}

fun String.normalizeExpression(): String {
    return this.removeGroupingSeparator()
        .normalizeDecimalSeparator()
}

fun String.removeGroupingSeparator(): String {
    return replace(localGroupingSeparator(), "")
}

fun String.normalizeDecimalSeparator(): String {
    return replace(localDecimalSeparator(), ".")
}

fun localDecimalSeparator(): String {
    return DecimalFormatSymbols.getInstance().decimalSeparator.toString()
}

fun localGroupingSeparator(): String {
    return DecimalFormatSymbols.getInstance().groupingSeparator.toString()
}

// Display Formatting
fun Double.format(digits: Int) = "%.${digits}f".format(this)

fun Double.format(currencyCode: String): String {
    return this.format(IvyCurrency.fromCode(currencyCode))
}

fun Double.format(currency: IvyCurrency?): String {
    if (!isFinite()) return formatFIAT()
    val isCrypto = currency?.isCrypto == true
    return AmountFormat.format(AmountFormat.decimalOf(this, if (isCrypto) CryptoDecimals else 2), isCrypto)
}

fun Double.formatCrypto(): String =
    if (isFinite()) AmountFormat.crypto(AmountFormat.decimalOf(this, CryptoDecimals)) else formatFIAT()

private const val CryptoDecimals = 9

// NaN and infinities have no BigDecimal; DecimalFormat prints them as it always did.
private fun Double.formatFIAT(): String = DecimalFormat("#,##0.00").format(this)

private const val BILLION = 1_000_000_000L

/**
 * Shortens big amounts for compact display, e.g. 114_434.33 -> "114.43k".
 *
 * The unit is chosen from the raw amount (k for >= 1,000, m for >= 1,000,000, ...) and the
 * value is rounded HALF_UP to 2 decimals in that unit. Only if rounding carries the value to
 * 1000 is it promoted to the next unit, so 999_999 -> "1m" (not "1000.00k") while
 * 995_000 stays "995k". Trailing zeros are dropped ("1.50k" -> "1.5k") and the device
 * locale's decimal separator is used.
 */
fun shortenAmount(amount: Double): String {
    val value = amount.toBigDecimal()
    val absValue = value.abs()
    val sign = if (value.signum() < 0) "-" else ""
    // Smallest to largest.
    val units = listOf(
        THOUSAND.toBigDecimal() to "k",
        MILLION.toBigDecimal() to "m",
        BILLION.toBigDecimal() to "b",
    )
    var index = units.indexOfLast { (unit, _) -> absValue >= unit }
    if (index < 0) {
        val rounded = absValue.setScale(2, RoundingMode.HALF_UP)
        if (rounded < THOUSAND.toBigDecimal()) {
            return "$sign${formatShortDecimal(rounded)}"
        }
        // e.g. 999.996 rounds to 1000.00 -> "1k"
        index = 0
    }
    var scaled = absValue.divide(units[index].first).setScale(2, RoundingMode.HALF_UP)
    if (scaled >= THOUSAND.toBigDecimal() && index < units.lastIndex) {
        index++
        scaled = absValue.divide(units[index].first).setScale(2, RoundingMode.HALF_UP)
    }
    return "$sign${formatShortDecimal(scaled)}${units[index].second}"
}

private fun formatShortDecimal(value: BigDecimal): String {
    val format = DecimalFormat("0.##")
    format.roundingMode = RoundingMode.HALF_UP
    return format.format(value)
}

fun hasSignificantDecimalPart(number: Double): Boolean {
    // TODO: Review, might cause trouble when integrating crypto
    val intPart = number.toInt()
    return abs(number - intPart) >= 0.009
}

fun shouldShortAmount(amount: Double): Boolean {
    return abs(amount) >= N_100K
}

fun formatInt(number: Int): String {
    return DecimalFormat("#,###,###,###").format(number)
}

fun decimalPartFormatted(currency: String, value: Double): String {
    return if (IvyCurrency.fromCode(currency)?.isCrypto == true) {
        val decimalPartFormatted = value.formatCrypto()
            .split(localDecimalSeparator())
            .getOrNull(1) ?: "null"
        if (decimalPartFormatted.isNotBlank()) {
            "${localDecimalSeparator()}$decimalPartFormatted"
        } else {
            ""
        }
    } else {
        "${localDecimalSeparator()}${decimalPartFormattedFIAT(value)}"
    }
}

private fun decimalPartFormattedFIAT(value: Double): String {
    return DecimalFormat(".00").format(value)
        .split(localDecimalSeparator())
        .getOrNull(1)
        ?: value.toString()
            .split(localDecimalSeparator())
            .getOrNull(1)
        ?: "null"
}

fun Long.length() = when (this) {
    0L -> 1
    else -> log10(abs(toDouble())).toInt() + 1
}

fun formatInputAmount(
    currency: String,
    amount: String,
    newSymbol: String,
    decimalCountMax: Int = 2,
): String? {
    val newlyEnteredNumberString = amount + newSymbol

    val decimalPartString = newlyEnteredNumberString
        .split(localDecimalSeparator())
        .getOrNull(1)
    val decimalCount = decimalPartString?.length ?: 0

    val amountDouble = newlyEnteredNumberString.amountToDoubleOrNull()

    val decimalCountOkay = IvyCurrency.fromCode(currency)?.isCrypto == true ||
            decimalCount <= decimalCountMax
    if (amountDouble != null && decimalCountOkay) {
        val intPart = truncate(amountDouble).toInt()
        val decimalPartFormatted = if (decimalPartString != null) {
            "${localDecimalSeparator()}$decimalPartString"
        } else {
            ""
        }

        return formatInt(intPart) + decimalPartFormatted
    }

    return null
}

/**
toInt on numbers in the range (-1.0, 0.0) (exclusive of boundaries) will produce a positive int 0
So, this function append negative sign in that case
 */
fun integerPartFormatted(value: Double): String {
    val preciseValue = value.toBigDecimal()
    val formattedValue = DecimalFormat("###,###").format(preciseValue.toInt())
    return if (value > -1.0 && value < 0.0) {
        "-$formattedValue"
    } else {
        formattedValue
    }
}
