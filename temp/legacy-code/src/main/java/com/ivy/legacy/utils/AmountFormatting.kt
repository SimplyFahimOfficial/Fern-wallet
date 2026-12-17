package com.ivy.legacy.utils

import com.ivy.ui.amount.AmountFormat
import com.ivy.wallet.domain.data.IvyCurrency
import java.math.BigDecimal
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

/**
 * An amount written with '.' or ',' as the decimal separator and optional grouping (spaces, apostrophes, the other
 * separator): typed by hand, pre-filled as a plain number ("1234.56"), or read from a file. The decimal separator is
 * the one [decimalSeparatorShownBy] finds. A lone separator followed by exactly three digits ("1,250", "1.250") reads
 * either way: it is grouping if it is [groupingSeparator], the decimal otherwise. Null if [text] isn't a number.
 */
fun parseLocalizedAmount(text: String, groupingSeparator: Char = localGroupingSeparator().first()): BigDecimal? {
    val compact = text.filterNot { it.isWhitespace() || it == '\'' }
    val digits = compact.removePrefix("-")
    val separators = digits.filter { it == '.' || it == ',' }
    val decimal = decimalSeparatorShownBy(digits) ?: separators.singleOrNull()?.takeIf { it != groupingSeparator }
    // Grouping may repeat, the decimal separator may not ("1.2,3.4" is not a number).
    val wellFormed = digits.any(Char::isDigit) && digits.all { it.isDigit() || it in separators }
    if (!wellFormed || decimal != null && separators.count { it == decimal } > 1) return null
    val plain = digits.filter { it.isDigit() || it == decimal }.replace(decimal ?: '.', '.')
    return plain.toBigDecimalOrNull()?.let { if (compact.startsWith('-')) it.negate() else it }
}

/**
 * The decimal separator [text] shows beyond doubt, or null: the last of '.' and ',' when both appear ("1.234,56"), or
 * the only separator when it appears once and isn't followed by exactly three digits ("12,5", "1500.50").
 */
fun decimalSeparatorShownBy(text: String): Char? {
    val dot = text.lastIndexOf('.')
    val comma = text.lastIndexOf(',')
    val last = maxOf(dot, comma)
    return when {
        dot >= 0 && comma >= 0 -> text[last]
        last < 0 -> null
        else -> text[last].takeIf { separator ->
            text.count { it == separator } == 1 && text.length - last - 1 != ThousandsGroup
        }
    }
}

private const val ThousandsGroup = 3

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

/** Shortens big amounts for compact display, e.g. 114_434.33 -> "114.43k" (see [AmountFormat.compact]). */
fun shortenAmount(amount: Double): String = AmountFormat.compact(amount.toBigDecimal())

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
