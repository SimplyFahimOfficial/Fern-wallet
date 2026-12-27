package com.fernwallet.legacy.utils

import com.fernwallet.ui.amount.AmountFormat
import com.fernwallet.wallet.domain.data.FernCurrency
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
        .replace('\u2212', '-') // the minus sign some locales print, e.g. sv-SE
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

fun Double.format(currencyCode: String): String = formatAmount(FernCurrency.isCrypto(currencyCode))

fun Double.format(currency: FernCurrency?): String = formatAmount(currency?.isCrypto == true)

private fun Double.formatAmount(isCrypto: Boolean): String {
    if (!isFinite()) return formatFIAT()
    return AmountFormat.format(AmountFormat.decimalOf(this, if (isCrypto) CryptoDecimals else 2), isCrypto)
}

fun Double.formatCrypto(): String =
    if (isFinite()) AmountFormat.crypto(AmountFormat.decimalOf(this, CryptoDecimals)) else formatFIAT()

private const val CryptoDecimals = 9
private const val MaxAmountDigits = 15

/** An exchange rate as typed (up to 18 decimals, as for crypto): rounding to money's 2 shows small rates as 0.00. */
fun formatRate(rate: Double): String = DecimalFormat("#,##0.00################").format(rate)

// NaN and infinities have no BigDecimal; DecimalFormat prints them as it always did.
private fun Double.formatFIAT(): String = DecimalFormat("#,##0.00").format(this)

/** Shortens big amounts for compact display, e.g. 114_434.33 -> "114.43k" (see [AmountFormat.compact]). */
fun shortenAmount(amount: Double): String = AmountFormat.compact(amount.toBigDecimal())

fun hasSignificantDecimalPart(number: Double): Boolean {
    // TODO: Review, might cause trouble when integrating crypto
    val intPart = truncate(number)
    return abs(number - intPart) >= 0.009
}

fun shouldShortAmount(amount: Double): Boolean {
    return abs(amount) >= N_100K
}

fun formatInt(number: BigDecimal): String {
    return DecimalFormat("#,###,###,###").format(number)
}

fun decimalPartFormatted(currency: String, value: Double): String {
    return if (FernCurrency.fromCode(currency)?.isCrypto == true) {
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

    // BigDecimal, not Double or Int: large amounts must keep every digit.
    val normalized = newlyEnteredNumberString.normalizeAmount()
    val number = normalized.toBigDecimalOrNull()
    // Amounts are stored as Double, so typing stops where it would start rounding.
    val tooLong = newSymbol.isNotEmpty() && number != null && number.precision() > MaxAmountDigits

    val decimalCountOkay = FernCurrency.fromCode(currency)?.isCrypto == true ||
            decimalCount <= decimalCountMax
    if (number != null && decimalCountOkay && !tooLong) {
        val intPart = number.setScale(0, RoundingMode.DOWN)
        // The integer part of -0.5 is 0, which has no sign of its own.
        val sign = if (normalized.startsWith("-") && intPart.signum() == 0) "-" else ""
        val decimalPartFormatted = if (decimalPartString != null) {
            "${localDecimalSeparator()}$decimalPartString"
        } else {
            ""
        }

        return sign + formatInt(intPart) + decimalPartFormatted
    }

    return null
}

/**
toInt on numbers in the range (-1.0, 0.0) (exclusive of boundaries) will produce a positive int 0
So, this function append negative sign in that case
 */
fun integerPartFormatted(value: Double): String {
    val preciseValue = value.toBigDecimal()
    val formattedValue = DecimalFormat("###,###").format(preciseValue.setScale(0, RoundingMode.DOWN))
    return if (value > -1.0 && value < 0.0) {
        "-$formattedValue"
    } else {
        formattedValue
    }
}
