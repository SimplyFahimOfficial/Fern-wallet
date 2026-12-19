package com.fernwallet.search

import androidx.compose.runtime.Immutable
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.search.AmountRange
import com.fernwallet.data.search.SavedFilter
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.legacy.data.model.FromToTimeRange
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.data.model.toSaved
import java.math.BigDecimal
import java.util.UUID

/** What the chips of the Search screen hold. Empty or null: no restriction. */
@Suppress("DataClassFunctions", "DataClassDefaultValues", "DataClassTypedIDs")
@Immutable
data class SearchFilter(
    val types: Set<TransactionType> = emptySet(),
    val accountIds: Set<UUID> = emptySet(),
    /** A `null` entry is "no category". */
    val categoryIds: Set<UUID?> = emptySet(),
    val tagIds: Set<UUID> = emptySet(),
    val period: TimePeriod? = null,
    val minAmount: BigDecimal? = null,
    val maxAmount: BigDecimal? = null,
) {
    /** Whether no chip is set (the text is not a chip). */
    val isEmpty: Boolean get() = this == SearchFilter()

    /**
     * The shared filter. Typed text is one term; with nothing typed and no chip, the search keeps listing
     * every titled or described transaction (an empty term), as it always did. With a chip and no text,
     * untitled transactions count too.
     */
    fun toTransactionFilter(query: String, range: FromToTimeRange?): TransactionFilter {
        val text = query.trim()
        val min = minAmount
        val max = maxAmount
        return TransactionFilter(
            includeText = when {
                text.isNotEmpty() -> listOf(text)
                isEmpty -> listOf("")
                else -> emptyList()
            },
            types = types,
            accountIds = accountIds,
            categoryIds = categoryIds.takeIf { it.isNotEmpty() },
            includeTagIds = tagIds,
            from = range?.from,
            to = range?.to,
            amount = if (min == null && max == null) {
                null
            } else if (min != null && max != null && min > max) {
                AmountRange(max, min)
            } else {
                AmountRange(min, max)
            },
        )
    }

    /** This search as a report filter, to use again in Reports. */
    fun toSaved(id: String, name: String, query: String, startDayOfMonth: Int): SavedFilter = SavedFilter(
        id = id,
        name = name,
        types = types.toList(),
        period = period?.toSaved(startDayOfMonth),
        accountIds = accountIds.map { it.toString() },
        categoryIds = categoryIds.takeIf { it.isNotEmpty() }?.map { it?.toString().orEmpty() },
        includeText = query.trim().takeIf { it.isNotEmpty() }?.let { listOf(it) }.orEmpty(),
        includeTagIds = tagIds.map { it.toString() },
        minAmount = minAmount?.toPlainString(),
        maxAmount = maxAmount?.toPlainString(),
    )
}
