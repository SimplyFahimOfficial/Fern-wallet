package com.fernwallet.importdata.csv.domain

import com.fernwallet.base.model.TransactionType
import com.fernwallet.importdata.csv.CSVRow
import com.fernwallet.importdata.csv.ColumnMapping
import com.fernwallet.importdata.csv.DateMetadata
import com.fernwallet.importdata.csv.TrnTypeMetadata
import com.fernwallet.legacy.utils.AmountReading
import com.fernwallet.legacy.utils.readAmount
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlin.math.abs

// region Parse amount
/**
 * A positive amount, or null. [decimalSeparator] is the file's own ([csvDecimalSeparator]): it decides a lone separator
 * before three digits ("1,250", 1250 or 1.25), which without it is refused, never guessed. [metadata] shifts the
 * decimal point (-100: cents to units), exactly, not by multiplying a Double.
 */
fun parseAmount(
    value: String,
    metadata: Int,
    decimalSeparator: Char? = null,
): Double? {
    val amount = when (val reading = readAmount(numberPart(value))) {
        is AmountReading.Number -> reading.value
        is AmountReading.Ambiguous -> when (decimalSeparator) {
            null -> null
            reading.separator -> reading.asDecimal
            else -> reading.asGrouping
        }
        AmountReading.Invalid -> null
    }
    return amount?.scaledBy(metadata)?.abs()?.toDouble()
}

/** True if only the file's convention could read [value], and [decimalSeparator] says the file shows none. */
fun amountNeedsConvention(value: String, decimalSeparator: Char?): Boolean =
    decimalSeparator == null && readAmount(numberPart(value)) is AmountReading.Ambiguous

/**
 * The decimal separator the file's [amounts] prove, from a decimal ("12,50"), both separators ("1.234,56") or repeated
 * grouping ("1.234.567"); null if none proves one or they disagree. Preview and import both use it.
 */
fun csvDecimalSeparator(amounts: List<String>): Char? = amounts.mapNotNullTo(mutableSetOf()) {
    (readAmount(numberPart(it)) as? AmountReading.Number)?.decimalSeparator
}.singleOrNull()

/** [csvDecimalSeparator] of the [amount] and [toAmount] columns of [rows] (without the header). */
fun List<CSVRow>.decimalSeparatorOf(amount: ColumnMapping<Int>, toAmount: ColumnMapping<Int>): Char? =
    csvDecimalSeparator(flatMap { listOf(it.extractValue(amount), it.extractValue(toAmount)) })

// From the first digit (or a decimal separator right before one: ".5", "٫٥") to the last: a sign, a currency symbol
// or code and parentheses around it are dropped; anything inside stays and must be part of the number ("1e5").
private fun numberPart(value: String): String {
    val start = value.indices.firstOrNull { i ->
        value[i].isDigitChar() || value[i] in DecimalChars && value.getOrNull(i + 1)?.isDigitChar() == true
    } ?: return ""
    val end = value.indices.last { value[it].isDigitChar() }
    return value.substring(start, end + 1)
}

private fun Char.isDigitChar(): Boolean = Character.digit(this, DecimalRadix) >= 0

// The screen offers powers of ten up to ten thousand, both ways; anything else counts as none, as before.
private fun BigDecimal.scaledBy(metadata: Int): BigDecimal {
    val factor = abs(metadata).toBigDecimal()
    val powerOfTen = factor.stripTrailingZeros().unscaledValue() == BigInteger.ONE
    return when {
        !powerOfTen || abs(metadata) > MaxMultiplier -> this
        metadata > 0 -> multiply(factor)
        else -> divide(factor) // exact: a power of ten
    }
}

private const val MaxMultiplier = 10_000
private const val DecimalRadix = 10
private const val DecimalChars = ".,\u066B"
// endregion

fun parseTransactionType(
    value: String,
    metadata: TrnTypeMetadata
): TransactionType? {
    fun String.tryMeta(metaContains: String): Boolean {
        return metaContains.isNotBlank() &&
            this.contains(metaContains.trim(), ignoreCase = true)
    }

    return tryParse {
        val cleaned = value.filter { it.isLetterOrDigit() || it == '+' || it == '-' }
        with(cleaned) {
            when {
                tryMeta(metadata.expense) -> TransactionType.EXPENSE
                tryMeta(metadata.income) -> TransactionType.INCOME
                tryMeta(metadata.transfer ?: "") -> TransactionType.TRANSFER
                cleaned.contains("income", ignoreCase = true) -> TransactionType.INCOME
                cleaned.contains("expense", ignoreCase = true) -> TransactionType.EXPENSE
                cleaned.contains("transfer", ignoreCase = true) -> TransactionType.TRANSFER
                cleaned.toDoubleOrNull()?.let { it > 0 } == true -> TransactionType.INCOME
                cleaned.toDoubleOrNull()?.let { it < 0 } == true -> TransactionType.EXPENSE
                else -> null
            }
        }
    }
}

// region Parse Date
var lastSuccessfulFormat: String? = null

fun parseDate(
    value: String,
    metadata: DateMetadata
): LocalDateTime? = tryParse {
    val cleanedValue = value.filter {
        it.isLetterOrDigit() || it == '-' || it == '/' || it == ':' || it == ' '
    }

    val possibleFormats = possibleDateFormats(metadata)
    if (lastSuccessfulFormat != null) {
        try {
            return@tryParse LocalDateTime.parse(
                cleanedValue,
                DateTimeFormatter.ofPattern(lastSuccessfulFormat)
            )
        } catch (e: DateTimeParseException) {
            // Ignore and continue trying other formats
            lastSuccessfulFormat = null
        }
    }
    for (format in possibleFormats) {
        try {
            return@tryParse LocalDateTime.parse(cleanedValue, DateTimeFormatter.ofPattern(format))
        } catch (e: DateTimeParseException) {
            // Ignore and continue trying other formats
            try {
                return@tryParse LocalDate.parse(cleanedValue, DateTimeFormatter.ofPattern(format))
                    .atStartOfDay()
            } catch (e: DateTimeParseException) {
                // Ignore and continue trying other formats
            }
        }
    }
    null
}

private fun possibleDateFormats(metadata: DateMetadata): List<String> {
    return when (metadata) {
        DateMetadata.DateFirst -> listOf(
            "dd/MM/yyyy HH:mm:ss",
            "dd-MM-yyyy HH:mm:ss",
            "dd/MM/yyyy H:mm",
            "dd-MM-yyyy H:mm",
            "dd/MM/yyyy HH:mm",
            "dd-MM-yyyy HH:mm",
            "dd/MM/yyyy",
            "dd-MM-yyyy",
            "d MMM yyyy HH:mm:ss",
            "d MMM yyyy H:mm",
            "d MMM yyyy HH:mm",
            "d MMM yyyy",
            "dd MMM yyyy",
            // A year first is the ISO order (year, month, day) in every locale; year-day-month only when that fails.
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy/MM/dd H:mm",
            "yyyy-MM-dd H:mm",
            "yyyy/MM/dd HH:mm",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd",
            "yyyy-MM-dd",
            "yyyy/dd/MM HH:mm:ss",
            "yyyy-dd-MM HH:mm:ss",
            "yyyy/dd/MM H:mm",
            "yyyy-dd-MM H:mm",
            "yyyy/dd/MM HH:mm",
            "yyyy-dd-MM HH:mm",
            "yyyy/dd/MM",
            "yyyy-dd-MM",
            "yyyy d MMM HH:mm:ss",
            "yyyy d MMM H:mm",
            "yyyy d MMM HH:mm",
            "yyyy d MMM",
            "yyyy dd MMM"
        )

        DateMetadata.MonthFirst -> listOf(
            "MM/dd/yyyy HH:mm:ss",
            "MM-dd-yyyy HH:mm:ss",
            "MM/dd/yyyy H:mm",
            "MM-dd-yyyy H:mm",
            "MM/dd/yyyy HH:mm",
            "MM-dd-yyyy HH:mm",
            "MM/dd/yyyy",
            "MM-dd-yyyy",
            "MMM d yyyy HH:mm:ss",
            "MMM d yyyy H:mm",
            "MMM d yyyy HH:mm",
            "MMM d yyyy",
            "MMM dd yyyy",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy/MM/dd H:mm",
            "yyyy-MM-dd H:mm",
            "yyyy/MM/dd HH:mm",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd",
            "yyyy-MM-dd",
            "yyyy MMM d HH:mm:ss",
            "yyyy MMM d H:mm",
            "yyyy MMM d HH:mm",
            "yyyy MMM d",
            "yyyy MMM dd"
        )
    }
}
// endregion

fun parseAccount(
    value: String,
    metadata: Unit,
): String? = notBlankTrimmedString(value)

fun parseAccountCurrency(
    value: String,
    metadata: Unit,
): String? = notBlankTrimmedString(value)

fun parseToAccount(
    value: String,
    metadata: Unit
): String? = notBlankTrimmedString(value)

fun parseToAccountCurrency(
    value: String,
    metadata: Unit
): String? = notBlankTrimmedString(value)

fun parseCategory(
    value: String,
    metadata: Unit
): String? = notBlankTrimmedString(value)

fun parseTitle(
    value: String,
    metadata: Unit
): String? = notBlankTrimmedString(value)

fun parseDescription(
    value: String,
    metadata: Unit
): String? = notBlankTrimmedString(value)

fun <M> CSVRow.extractValue(
    mapping: ColumnMapping<M>
): String {
    return try {
        values[mapping.index]
    } catch (e: Exception) {
        ""
    }
}

// region Util
private fun notBlankTrimmedString(value: String): String? =
    value.trim().takeIf { it.isNotBlank() }

private fun <T> tryParse(block: () -> T): T? = try {
    block()
} catch (e: Exception) {
    null
}
// endregion
