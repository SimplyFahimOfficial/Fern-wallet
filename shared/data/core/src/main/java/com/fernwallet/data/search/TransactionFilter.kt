@file:Suppress("DataClassDefaultValues", "DataClassTypedIDs", "DataClassFunctions")

package com.fernwallet.data.search

import com.fernwallet.base.model.TransactionType
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/**
 * The one filter model of Search and Reports (NEW-04). It is plain data, so it can be saved (see
 * [SavedFilterCodec]), and [TransactionFilterSql] turns it into one parameterized query. An empty or null
 * field restricts nothing.
 *
 * Rules every caller shares:
 * - **Text** is the exact rule of Search: lower-cased in Unicode (root locale), then a plain substring match
 *   on the title or the description ([matchesText]). SQL only narrows the rows ([likePattern]).
 * - **Accounts** match the account a transaction belongs to; a transfer matches when either end is selected.
 * - **Categories**: a `null` entry is "no category". A transfer is not removed by the category filter when
 *   [transfersIgnoreCategory] is set (Reports always did that).
 * - **Dates** are those of the row: when it happened, or its due date while it is unpaid.
 * - **Amounts** are in the base currency (see [AmountContext]); a row whose currency has no usable rate is
 *   never in an amount range, because its amount is unknown (FIN-03).
 */
data class TransactionFilter(
    /** A transaction matches when its title or description contains any of these. */
    val includeText: List<String> = emptyList(),
    /** A transaction whose title or description contains any of these is left out. */
    val excludeText: List<String> = emptyList(),
    val types: Set<TransactionType> = emptySet(),
    val accountIds: Set<UUID> = emptySet(),
    /** Null: any category. A `null` element: transactions without a category. */
    val categoryIds: Set<UUID?>? = null,
    /** A transaction matches when it has any of these tags. */
    val includeTagIds: Set<UUID> = emptySet(),
    val excludeTagIds: Set<UUID> = emptySet(),
    val from: Instant? = null,
    val to: Instant? = null,
    val amount: AmountRange? = null,
    val transfersIgnoreCategory: Boolean = false,
) {
    /** Whether nothing restricts the result (the text of a blank search included). */
    val isEmpty: Boolean
        get() = this == TransactionFilter(transfersIgnoreCategory = transfersIgnoreCategory)

    /** The exact text rule; the SQL pattern only narrows the rows to check. */
    fun matchesText(title: String?, description: String?): Boolean {
        if (includeText.isNotEmpty() && includeText.none { title.hasTerm(it) || description.hasTerm(it) }) {
            return false
        }
        return excludeText.none { title.hasTerm(it) || description.hasTerm(it) }
    }

    private fun String?.hasTerm(term: String): Boolean = this?.lowercase()?.contains(term.normalizedTerm()) == true
}

/** How a search term is compared: lower-cased in Unicode and trimmed, as Search always did. */
internal fun String.normalizedTerm(): String = lowercase().trim()

/** Both bounds are inclusive and in the base currency; the same value twice is an exact amount. */
data class AmountRange(val min: BigDecimal?, val max: BigDecimal?) {
    init {
        require(min == null || max == null || min <= max) { "min must not exceed max" }
    }

    companion object {
        fun exact(value: BigDecimal): AmountRange = AmountRange(value, value)
    }
}

/**
 * What an amount range needs: the base currency and, per currency, the rate base to that currency (the
 * number `exchange` divides by). Only currencies with a usable rate (finite and above zero) belong in it;
 * the base currency itself needs none.
 */
data class AmountContext(val baseCurrency: String, val ratePerBase: Map<String, Double>)

private const val AsciiLimit = 128
private const val CombiningDotAbove = 0x0307
private const val MaxPatternCodePoints = 1_000 // at most ~8 KB of pattern (2 chars x 4 bytes each)
private val LikeSpecial = setOf('%'.code, '_'.code, '\\'.code)

/**
 * The SQL LIKE pattern for a search: `%query%` with `%`, `_` and `\` escaped (by `\`). SQLite's LIKE
 * ignores case for ASCII letters only, so every other character becomes `_` (exactly one character), as
 * do `i` and `k`, which Kotlin also gets from lower-casing `İ` and the Kelvin sign. Lower-casing keeps
 * one character per character except `İ`, which becomes `i` + U+0307: a U+0307 in the query may stand
 * for no character of the title, so it becomes `%`. The pattern then matches every row the exact Kotlin
 * rule does (and still has one position per typed character, so non-Latin queries stay selective); that
 * rule ([TransactionFilter.matchesText]) filters the rest.
 *
 * Only the first 1,000 characters of the query go into the pattern, so it stays far below SQLite's
 * 50,000-byte LIKE limit for any pasted text. A row containing the whole query contains its beginning
 * too, so this only widens the candidates; the whole query still decides the match.
 */
fun likePattern(query: String): String = buildString {
    append('%')
    // SQLite ends a LIKE pattern at NUL, so only the part before it is used (it only widens the candidates).
    query.substringBefore('\u0000').codePoints().limit(MaxPatternCodePoints.toLong()).forEach { codePoint ->
        when {
            codePoint in LikeSpecial -> append('\\').appendCodePoint(codePoint)
            codePoint < AsciiLimit && codePoint != 'i'.code && codePoint != 'k'.code -> appendCodePoint(codePoint)
            codePoint == CombiningDotAbove -> append('%')
            else -> append('_')
        }
    }
    append('%')
}
