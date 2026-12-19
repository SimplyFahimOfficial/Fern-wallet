package com.fernwallet.legacy.utils

import java.math.BigDecimal
import java.text.DecimalFormatSymbols

/** How [readAmount] read the text of an amount. */
sealed interface AmountReading {
    /**
     * Read one way only. [decimalSeparator] is the '.' or ',' the text proves to be its decimal separator, directly
     * ("12,50", "1.234,56") or because the other one groups ("1.234.567"); null when it proves neither.
     */
    data class Number(val value: BigDecimal, val decimalSeparator: Char?) : AmountReading

    /** A lone '.' or ',' before exactly three digits ("1,250"): grouping in one convention, a decimal in the other. */
    data class Ambiguous(val separator: Char, val asGrouping: BigDecimal, val asDecimal: BigDecimal) : AmountReading

    data object Invalid : AmountReading
}

/**
 * Reads an amount without assuming a convention. Allowed: an optional leading '-' or '+', decimal digits of any script,
 * one decimal separator ('.', ',', '٫' or [localDecimal]) after every grouping separator, and one kind of grouping
 * separator ('.', ',', a space, an apostrophe, '٬' or [localGrouping]) closing groups of three digits (or of two
 * then three, the Indian way: "1,23,456"). Anything else, scientific notation included, is [AmountReading.Invalid].
 */
fun readAmount(text: String, localDecimal: Char? = null, localGrouping: Char? = null): AmountReading {
    val trimmed = text.trim()
    val negative = trimmed.startsWith('-')
    // One leading sign, as before; "1+2", "+-1" and "1E+3" stay invalid.
    val body = if (negative || trimmed.startsWith('+')) trimmed.drop(1) else trimmed
    val separatorChars = DotOrComma + DecimalOnly + GroupingOnly + listOfNotNull(localDecimal, localGrouping)
    val digits = StringBuilder()
    val separators = mutableListOf<Separator>()
    var foreign = false
    for (c in body) {
        val digit = Character.digit(c, DecimalRadix)
        when {
            digit >= 0 -> digits.append('0' + digit)
            c in separatorChars -> separators += Separator(digits.length, c)
            else -> foreign = true
        }
    }
    if (foreign || digits.isEmpty()) return AmountReading.Invalid
    val decimalOnly = DecimalOnly + listOfNotNull(localDecimal?.takeIf { it !in DotOrComma })
    val groupingOnly = GroupingOnly + listOfNotNull(localGrouping?.takeIf { it !in DotOrComma })
    fun signed(value: BigDecimal?) = if (negative) value?.negate() else value
    val asGrouping = signed(value(digits, separators, decimal = null, decimalOnly))
    val candidate = separators.lastOrNull()?.takeIf { it.char !in groupingOnly }
    val asDecimal = candidate?.let { signed(value(digits, separators, decimal = it, decimalOnly)) }
    return when {
        candidate != null && asDecimal != null && asGrouping != null ->
            AmountReading.Ambiguous(candidate.char, asGrouping, asDecimal)

        asGrouping != null -> AmountReading.Number(asGrouping, separators.firstOrNull()?.char?.let(::otherOf))
        candidate != null && asDecimal != null ->
            AmountReading.Number(asDecimal, candidate.char.takeIf { it in DotOrComma })

        else -> AmountReading.Invalid
    }
}

/**
 * An amount typed in the device's locale, or put in a field by [formatAmountInput]. A lone separator before three
 * digits ("1.500") is grouping if it is the locale's grouping separator, the decimal otherwise.
 */
fun parseLocalizedAmount(
    text: String,
    symbols: DecimalFormatSymbols = DecimalFormatSymbols.getInstance(),
): BigDecimal? =
    when (val reading = readAmount(text, symbols.decimalSeparator, symbols.groupingSeparator)) {
        is AmountReading.Number -> reading.value
        is AmountReading.Ambiguous ->
            if (reading.separator == symbols.groupingSeparator) reading.asGrouping else reading.asDecimal
        AmountReading.Invalid -> null
    }

/**
 * A stored amount as the text of an input field: every digit, the locale's decimal separator and no grouping, so
 * [parseLocalizedAmount] gives back exactly [value] in every locale ("12,345" in German is 12.345, never 12345).
 */
fun formatAmountInput(value: BigDecimal, symbols: DecimalFormatSymbols = DecimalFormatSymbols.getInstance()): String =
    value.toPlainString().replace('.', symbols.decimalSeparator)

private class Separator(val position: Int, val char: Char)

/** The value with [decimal] as the decimal separator (null: none) and every other separator as grouping, if valid. */
private fun value(
    digits: CharSequence,
    separators: List<Separator>,
    decimal: Separator?,
    decimalOnly: Set<Char>,
): BigDecimal? {
    val grouping = separators.filter { it !== decimal }
    val groupingChar = grouping.map { it.char }.distinct().singleOrNull()
    val integerLength = decimal?.position ?: digits.length
    val valid = when {
        grouping.isEmpty() -> integerLength > 0 || decimal != null && decimal.position < digits.length
        groupingChar == null || groupingChar in decimalOnly || groupingChar == decimal?.char -> false
        else -> validGroups(digits, grouping.map { it.position }, integerLength)
    }
    if (!valid) return null
    val integer = digits.substring(0, integerLength).ifEmpty { "0" }
    val fraction = digits.substring(integerLength)
    return BigDecimal(if (fraction.isEmpty()) integer else "$integer.$fraction")
}

// Groups of three ("1,234,567") or, the Indian way, of two before the last three ("12,34,567"); no empty group and
// no leading zero ("0,250" is not grouped).
private fun validGroups(digits: CharSequence, positions: List<Int>, integerLength: Int): Boolean {
    val bounds = listOf(0) + positions + integerLength
    val sizes = bounds.zipWithNext { start, end -> end - start }
    val middle = sizes.drop(1).dropLast(1).distinct()
    val middleSize = middle.singleOrNull() ?: Thousands
    return digits[0] != '0' && sizes.last() == Thousands && middle.size <= 1 &&
        middleSize in IndianGroup..Thousands && sizes.first() in 1..middleSize
}

private fun otherOf(separator: Char): Char? = when (separator) {
    '.' -> ','
    ',' -> '.'
    else -> null
}

private const val DecimalRadix = 10
private const val Thousands = 3
private const val IndianGroup = 2
private val DotOrComma = setOf('.', ',')
private val DecimalOnly = setOf('\u066B') // Arabic decimal separator
private val GroupingOnly = setOf(' ', '\u00A0', '\u202F', '\u2009', '\'', '\u2019', '\u066C')
