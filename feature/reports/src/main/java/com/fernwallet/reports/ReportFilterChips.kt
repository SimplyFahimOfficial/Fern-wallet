package com.fernwallet.reports

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.search.SavedFilter
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.ui.R
import com.fernwallet.ui.component.filter.FilterChipItem
import com.fernwallet.ui.component.filter.FilterChipsRow
import java.math.BigDecimal

/**
 * The summary of the report's filter as chips (NEW-04): each opens the filter editor, and the ones that narrow
 * the report can be cleared on the spot. The date can't be cleared: a report always has one.
 */
@Composable
internal fun ReportChips(
    state: ReportScreenState,
    onEvent: (ReportScreenEvent) -> Unit,
    openFilter: () -> Unit,
    openSaved: () -> Unit,
) {
    val resources = LocalResources.current
    val dateLabel = state.filter?.period?.toDisplayShort(
        startDateOfMonth = fernWalletCtx().startDayOfMonth,
        timeConverter = LocalTimeConverter.current,
        timeProvider = LocalTimeProvider.current,
        timeFormatter = LocalTimeFormatter.current,
    )
    FilterChipsRow(
        chips = reportChipItems(state, resources, dateLabel, onEvent, openFilter, openSaved),
        contentPadding = PaddingValues(horizontal = 32.dp),
    )
}

// Plain functions of the strings they are given, so the composable above is the only one that reads the theme.
private fun reportChipItems(
    state: ReportScreenState,
    resources: Resources,
    dateLabel: String?,
    onEvent: (ReportScreenEvent) -> Unit,
    openFilter: () -> Unit,
    openSaved: () -> Unit,
): List<FilterChipItem> {
    val filter = state.filter ?: return emptyList()
    fun set(update: ReportFilter) = onEvent(ReportScreenEvent.OnFilter(update))
    val chips = mutableListOf(
        FilterChipItem("saved", resources.getString(R.string.saved_filters), active = false, onClick = openSaved),
    )
    chips += FilterChipItem(
        key = "date",
        label = dateLabel ?: resources.getString(R.string.filter_chip_date),
        active = filter.period != null,
        onClick = openFilter,
    )
    val allTypes = filter.trnTypes.toSet() == TransactionType.entries.toSet()
    val typeNames = filter.trnTypes.map { resources.getString(typeRes(it)) }
    val typesNarrowed = !allTypes && typeNames.isNotEmpty()
    chips += FilterChipItem(
        key = "type",
        label = if (typesNarrowed) typeNames.joinToString(", ") else resources.getString(R.string.filter_chip_type),
        active = typesNarrowed,
        onClick = openFilter,
        onClear = { set(filter.copy(trnTypes = TransactionType.entries)) }.takeIf { typesNarrowed },
    )
    val someAccounts = filter.accounts.size < state.accounts.size
    chips += FilterChipItem(
        key = "account",
        label = if (someAccounts) {
            resources.getString(R.string.reports_filter_summary_n_accounts, filter.accounts.size)
        } else {
            resources.getString(R.string.reports_filter_summary_all_accounts)
        },
        active = someAccounts,
        onClick = openFilter,
        onClear = { set(filter.copy(accounts = state.accounts)) }.takeIf { someAccounts },
    )
    val someCategories = filter.categories.size < state.categories.size
    chips += FilterChipItem(
        key = "category",
        label = if (someCategories) {
            resources.getString(R.string.reports_filter_summary_n_categories, filter.categories.size)
        } else {
            resources.getString(R.string.reports_filter_summary_all_categories)
        },
        active = someCategories,
        onClick = openFilter,
        onClear = { set(filter.copy(categories = state.categories)) }.takeIf { someCategories },
    )
    amountSummary(resources, filter.minAmount, filter.maxAmount, filter.currency)?.let { label ->
        chips += FilterChipItem(
            key = "amount",
            label = label,
            active = true,
            onClick = openFilter,
            onClear = { set(filter.copy(minAmount = null, maxAmount = null)) },
        )
    }
    val tagCount = filter.includedTags.size + filter.excludedTags.size
    if (tagCount > 0) {
        chips += FilterChipItem(
            key = "tags",
            label = resources.getString(R.string.reports_filter_summary_n_tags, tagCount),
            active = true,
            onClick = openFilter,
            onClear = { set(filter.copy(includedTags = emptyList(), excludedTags = emptyList())) },
        )
    }
    if (filter.includeKeywords.isNotEmpty() || filter.excludeKeywords.isNotEmpty()) {
        chips += FilterChipItem(
            key = "keywords",
            label = resources.getString(R.string.reports_filter_summary_keywords),
            active = true,
            onClick = openFilter,
            onClear = { set(filter.copy(includeKeywords = emptyList(), excludeKeywords = emptyList())) },
        )
    }
    return chips
}

private fun typeRes(type: TransactionType): Int = when (type) {
    TransactionType.INCOME -> R.string.incomes
    TransactionType.EXPENSE -> R.string.expenses
    TransactionType.TRANSFER -> R.string.account_transfers
}

private fun amountSummary(resources: Resources, min: Double?, max: Double?, currency: String): String? {
    fun text(value: Double) = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    return when {
        min == null && max == null -> null
        min != null && max != null && min == max ->
            resources.getString(R.string.filter_amount_exactly, "${text(min)} $currency")
        min != null && max != null ->
            resources.getString(R.string.filter_amount_between, text(min), "${text(max)} $currency")
        min != null -> resources.getString(R.string.filter_amount_at_least, "${text(min)} $currency")
        else -> resources.getString(R.string.filter_amount_at_most, "${text(requireNotNull(max))} $currency")
    }
}

/** The saved filters: tap one to use it, delete one, or keep the current filter under a new name. */
@Composable
internal fun SavedFiltersDialog(
    saved: List<SavedFilter>,
    canSave: Boolean,
    onApply: (SavedFilter) -> Unit,
    onDelete: (SavedFilter) -> Unit,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    FernAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.saved_filters)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (saved.isEmpty()) Text(stringResource(R.string.saved_filters_empty))
                saved.forEach { filter ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(modifier = Modifier.weight(1f), onClick = {
                            close {
                                onApply(filter)
                                onDismiss()
                            }
                        }) {
                            Text(modifier = Modifier.fillMaxWidth(), text = filter.name)
                        }
                        IconButton(onClick = { onDelete(filter) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_outline_clear_24),
                                contentDescription = stringResource(R.string.saved_filter_delete, filter.name),
                            )
                        }
                    }
                }
                if (canSave) {
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.saved_filter_name)) },
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            if (canSave) {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    close {
                        onSave(name)
                        onDismiss()
                    }
                }) {
                    Text(stringResource(R.string.saved_filters_save_current))
                }
            }
        },
    )
}
