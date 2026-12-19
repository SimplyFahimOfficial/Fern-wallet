package com.fernwallet.reports

import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.TagId
import com.fernwallet.data.search.AmountRange
import com.fernwallet.data.search.SavedFilter
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.data.search.toUuidSet
import com.fernwallet.legacy.data.model.FromToTimeRange
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.data.model.toSaved
import com.fernwallet.legacy.data.model.toTimePeriod
import com.fernwallet.legacy.datamodel.Account
import java.math.BigDecimal
import java.util.UUID

/**
 * Reports' filter as the shared one (NEW-04). Same rules as before the move to SQL: a transfer is never
 * removed by the category filter (it has none to choose), and the amount is in the base currency.
 *
 * @param unspecifiedCategoryId the placeholder category of "Unspecified", which means "no category".
 */
fun ReportFilter.toTransactionFilter(range: FromToTimeRange?, unspecifiedCategoryId: UUID): TransactionFilter =
    TransactionFilter(
        includeText = includeKeywords,
        excludeText = excludeKeywords,
        types = trnTypes.toSet(),
        accountIds = accounts.map { it.id }.toSet(),
        categoryIds = categories.map { if (it.id.value == unspecifiedCategoryId) null else it.id.value }.toSet(),
        includeTagIds = includedTags.map { it.value }.toSet(),
        excludeTagIds = excludedTags.map { it.value }.toSet(),
        from = range?.from,
        to = range?.to,
        amount = if (minAmount == null && maxAmount == null) {
            null
        } else {
            AmountRange(minAmount?.toBigDecimal(), maxAmount?.toBigDecimal())
        },
        transfersIgnoreCategory = true,
    )

/** The filter a Reports screen opens with: this month, every account, category and type. */
fun defaultReportFilter(
    baseCurrency: String,
    accounts: List<Account>,
    categories: List<Category>,
    startDayOfMonth: Int,
): ReportFilter = ReportFilter(
    trnTypes = TransactionType.entries,
    period = TimePeriod.currentMonth(startDayOfMonth),
    accounts = accounts,
    categories = categories,
    currency = baseCurrency,
    minAmount = null,
    maxAmount = null,
    includeKeywords = emptyList(),
    excludeKeywords = emptyList(),
    includedTags = emptyList(),
    excludedTags = emptyList(),
)

/** [filter] to keep. [unspecifiedCategoryId] is the "Unspecified" placeholder, saved as "no category". */
fun ReportFilter.toSaved(id: String, name: String, startDayOfMonth: Int, unspecifiedCategoryId: UUID): SavedFilter =
    SavedFilter(
        id = id,
        name = name,
        types = trnTypes,
        period = period?.toSaved(startDayOfMonth),
        accountIds = accounts.map { it.id.toString() },
        categoryIds = categories.map { if (it.id.value == unspecifiedCategoryId) "" else it.id.value.toString() },
        includeText = includeKeywords,
        excludeText = excludeKeywords,
        includeTagIds = includedTags.map { it.value.toString() },
        excludeTagIds = excludedTags.map { it.value.toString() },
        minAmount = minAmount?.let { BigDecimal.valueOf(it).toPlainString() },
        maxAmount = maxAmount?.let { BigDecimal.valueOf(it).toPlainString() },
    )

/**
 * A saved filter on today's data: an account, category or tag that is gone is dropped, and a filter left with
 * none of its accounts (or categories) uses all of them rather than showing nothing. A search saved without
 * types or period gets every type and this month, because Reports needs both.
 */
fun SavedFilter.toReportFilter(
    baseCurrency: String,
    accounts: List<Account>,
    categories: List<Category>,
    unspecifiedCategoryId: UUID,
    startDayOfMonth: Int,
): ReportFilter {
    val accountIdSet = accountIds.toUuidSet()
    val chosenAccounts = accounts.filter { it.id in accountIdSet }.ifEmpty { accounts }
    val chosenCategories = categoryIds?.let { stored ->
        val ids = stored.filter { it.isNotEmpty() }.toUuidSet()
        categories.filter {
            it.id.value in ids || (it.id.value == unspecifiedCategoryId && stored.any(String::isEmpty))
        }
    }?.ifEmpty { null } ?: categories
    val range = amountRange()
    return ReportFilter(
        trnTypes = types.ifEmpty { TransactionType.entries },
        period = period?.toTimePeriod(startDayOfMonth) ?: TimePeriod.currentMonth(startDayOfMonth),
        accounts = chosenAccounts,
        categories = chosenCategories,
        currency = baseCurrency,
        minAmount = range?.min?.toDouble(),
        maxAmount = range?.max?.toDouble(),
        includeKeywords = includeText,
        excludeKeywords = excludeText,
        includedTags = includeTagIds.toUuidSet().map(::TagId),
        excludedTags = excludeTagIds.toUuidSet().map(::TagId),
    )
}
