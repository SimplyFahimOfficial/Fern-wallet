@file:Suppress("MagicNumber")

package com.fernwallet.search

import androidx.compose.runtime.saveable.rememberSaveable
import com.fernwallet.ui.component.listItemMotion
import android.content.res.Resources
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.utils.FernComponentPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.model.FromToTimeRange
import com.fernwallet.legacy.data.model.LastNTimeRange
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.ui.SearchInput
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import com.fernwallet.legacy.ui.component.transaction.TransactionSelection
import com.fernwallet.legacy.ui.component.transaction.TransactionSelectionUi
import com.fernwallet.legacy.ui.component.transaction.transactions
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.navigation.FernPreview
import com.fernwallet.navigation.SearchScreen
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.component.ImeSpacer
import com.fernwallet.ui.component.filter.AmountBounds
import com.fernwallet.ui.component.filter.AmountRangeDialog
import com.fernwallet.ui.component.filter.ChoiceOption
import com.fernwallet.ui.component.filter.FilterChipItem
import com.fernwallet.ui.component.filter.FilterChipsRow
import com.fernwallet.ui.component.filter.MultiChoiceDialog
import kotlinx.collections.immutable.persistentListOf
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

@Composable
fun SearchScreen(screen: SearchScreen) {
    val viewModel: SearchViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()

    SearchUi(
        uiState = uiState,
        onEvent = viewModel::onEvent
    )
}

private enum class SearchDialog { Type, Date, Account, Category, Tags, Amount, Save }

@OptIn(ExperimentalFoundationApi::class)
@Suppress("LongMethod")
@Composable
private fun SearchUi(
    uiState: SearchState,
    onEvent: (SearchEvent) -> Unit
) {
    var dialog by remember { mutableStateOf<SearchDialog?>(null) }
    val selection = remember(uiState.selectedIds) {
        TransactionSelection(uiState.selectedIds) { onEvent(SearchEvent.ToggleSelect(it.id)) }
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        Spacer(Modifier.height(24.dp))

        val listState = rememberLazyListState()

        var searchQueryTextFieldValue by remember {
            mutableStateOf(selectEndTextFieldValue(uiState.searchQuery))
        }

        SearchInput(
            searchQueryTextFieldValue = searchQueryTextFieldValue,
            hint = stringResource(R.string.search_transactions),
            showClearIcon = searchQueryTextFieldValue.text.isNotEmpty(),
            onSetSearchQueryTextField = {
                searchQueryTextFieldValue = it
                onEvent(SearchEvent.Search(it.text))
            }
        )

        Spacer(Modifier.height(8.dp))
        SearchChips(uiState, onEvent) { dialog = it }

        val canSave = uiState.searchQuery.isNotBlank() || !uiState.filter.isEmpty
        if (canSave || uiState.saveMessage != null) {
            TextButton(
                modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp),
                enabled = canSave,
                onClick = { dialog = SearchDialog.Save },
            ) {
                Text(stringResource(uiState.saveMessage ?: R.string.search_save_as_report))
            }
        }
        MissingRatesNotice(currencies = uiState.missingRates)

        // Scroll to the top for the results of a new search, not when an edit or Undo changes the same one.
        val search = uiState.searchQuery + uiState.filter
        var scrolledFor by rememberSaveable { mutableStateOf("") }
        LaunchedEffect(uiState.transactions) {
            if (search != scrolledFor) {
                scrolledFor = search
                listState.animateScrollToItem(index = 0, scrollOffset = 0)
            }
        }

        Spacer(Modifier.height(8.dp))
        val emptyStateTitle = stringResource(R.string.no_transactions)
        val emptyStateText = stringResource(
            R.string.no_transactions_for_query,
            searchQueryTextFieldValue.text
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState

        ) {
            if (searchQueryTextFieldValue.text.isBlank() && uiState.filter.isEmpty &&
                uiState.recentSearches.isNotEmpty()
            ) {
                recentSearches(
                    recent = uiState.recentSearches,
                    onPick = {
                        searchQueryTextFieldValue = selectEndTextFieldValue(it)
                        onEvent(SearchEvent.Search(it))
                    },
                    onRemove = { onEvent(SearchEvent.RemoveRecent(it)) },
                    onClear = { onEvent(SearchEvent.ClearRecent) },
                )
            }
            if (uiState.notShown > 0) {
                item(key = "not_shown") {
                    Text(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                        text = pluralStringResource(R.plurals.search_not_shown, uiState.notShown, uiState.notShown),
                        style = UI.typo.c.style(color = UI.colors.gray),
                    )
                }
            }

            transactions(
                baseData = AppBaseData(
                    baseCurrency = uiState.baseCurrency,
                    accounts = uiState.accounts,
                    categories = uiState.categories
                ),
                upcoming = null,
                setUpcomingExpanded = { },
                overdue = null,
                setOverdueExpanded = { },
                history = uiState.transactions,
                onPayOrGet = { },
                emptyStateTitle = emptyStateTitle,
                emptyStateText = emptyStateText,
                dateDividerMarginTop = 16.dp,
                highlight = uiState.searchQuery,
                selection = selection,
            )

            item {
                // Keyboard height at the bottom so the list can scroll to its end.
                ImeSpacer()
            }
        }
    }

    TransactionSelectionUi(
        modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter),
        count = uiState.selectedIds.size,
        total = uiState.selectionTotal,
        busy = uiState.selectionBusy,
        categories = uiState.categories,
        accounts = uiState.accounts,
        tags = uiState.tags,
        onClear = { onEvent(SearchEvent.ClearSelection) },
        onChange = { onEvent(SearchEvent.Bulk(it)) },
    )
    }

    SearchDialogs(dialog = dialog, uiState = uiState, onEvent = onEvent, dismiss = { dialog = null })
}

private fun androidx.compose.foundation.lazy.LazyListScope.recentSearches(
    recent: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    item(key = "recent_title") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.recent_searches),
                style = UI.typo.b2.style(color = UI.colors.gray),
            )
            TextButton(onClick = onClear) { Text(stringResource(R.string.clear)) }
        }
    }
    items(recent.size, key = { "recent_${recent[it]}" }) { index ->
        val query = recent[index]
        Row(
            modifier = listItemMotion()
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onPick(query) }
                .padding(start = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modifier = Modifier.weight(1f), text = query, style = UI.typo.b1)
            IconButton(onClick = { onRemove(query) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_outline_clear_24),
                    contentDescription = stringResource(R.string.recent_search_remove, query),
                )
            }
        }
    }
}

@Composable
private fun SearchChips(
    state: SearchState,
    onEvent: (SearchEvent) -> Unit,
    open: (SearchDialog) -> Unit,
) {
    val resources = LocalResources.current
    val periodLabel = state.filter.period?.toDisplayShort(
        startDateOfMonth = fernWalletCtx().startDayOfMonth,
        timeConverter = LocalTimeConverter.current,
        timeProvider = LocalTimeProvider.current,
        timeFormatter = LocalTimeFormatter.current,
    )
    FilterChipsRow(chips = searchChipItems(state, resources, periodLabel, onEvent, open))
}

// Plain functions of the strings they are given, so the composable above is the only one that reads the theme.
private fun searchChipItems(
    state: SearchState,
    resources: Resources,
    periodLabel: String?,
    onEvent: (SearchEvent) -> Unit,
    open: (SearchDialog) -> Unit,
): List<FilterChipItem> {
    val filter = state.filter
    val typeNames = filter.types.map { resources.getString(typeLabelRes(it)) }
    val accountNames = state.accounts.filter { it.id in filter.accountIds }.map { it.name }
    val unspecified = resources.getString(R.string.unspecified)
    val categoryNames = filter.categoryIds.map { id ->
        id?.let { wanted -> state.categories.firstOrNull { it.id.value == wanted }?.name?.value } ?: unspecified
    }
    val tagNames = state.tags.filter { it.id.value in filter.tagIds }.map { it.name.value }
    val amountLabel = amountLabel(resources, filter.minAmount, filter.maxAmount, state.baseCurrency)

    fun chip(key: String, dimension: Int, names: List<String>, dialog: SearchDialog, clear: SearchEvent) =
        FilterChipItem(
            key = key,
            label = summary(resources, names, resources.getString(dimension)),
            active = names.isNotEmpty(),
            onClick = { open(dialog) },
            onClear = clear.takeIf { names.isNotEmpty() }?.let { event -> { onEvent(event) } },
        )
    return listOf(
        chip("type", R.string.filter_chip_type, typeNames, SearchDialog.Type, SearchEvent.SetTypes(emptySet())),
        chip(
            "date",
            R.string.filter_chip_date,
            listOfNotNull(periodLabel),
            SearchDialog.Date,
            SearchEvent.SetPeriod(null),
        ),
        chip(
            "account",
            R.string.filter_chip_account,
            accountNames,
            SearchDialog.Account,
            SearchEvent.SetAccounts(emptySet()),
        ),
        chip(
            "category",
            R.string.filter_chip_category,
            categoryNames,
            SearchDialog.Category,
            SearchEvent.SetCategories(emptySet()),
        ),
        chip("tags", R.string.filter_chip_tags, tagNames, SearchDialog.Tags, SearchEvent.SetTags(emptySet())),
        chip(
            "amount",
            R.string.filter_chip_amount,
            listOfNotNull(amountLabel),
            SearchDialog.Amount,
            SearchEvent.SetAmount(null, null),
        ),
    )
}

/** The chip's label: the dimension while nothing is chosen, else the first choice and how many more. */
private fun summary(resources: Resources, names: List<String>, dimension: String): String = when {
    names.isEmpty() -> dimension
    names.size == 1 -> names.first()
    else -> resources.getString(R.string.filter_chip_more, names.first(), names.size - 1)
}

private fun typeLabelRes(type: TransactionType): Int = when (type) {
    TransactionType.INCOME -> R.string.incomes
    TransactionType.EXPENSE -> R.string.expenses
    TransactionType.TRANSFER -> R.string.account_transfers
}

private fun amountLabel(
    resources: Resources,
    min: java.math.BigDecimal?,
    max: java.math.BigDecimal?,
    currency: String,
): String? = when {
    min == null && max == null -> null
    min != null && max != null && min.compareTo(max) == 0 ->
        resources.getString(R.string.filter_amount_exactly, "${min.toPlainString()} $currency")
    min != null && max != null ->
        resources.getString(R.string.filter_amount_between, min.toPlainString(), "${max.toPlainString()} $currency")
    min != null -> resources.getString(R.string.filter_amount_at_least, "${min.toPlainString()} $currency")
    else -> resources.getString(R.string.filter_amount_at_most, "${max?.toPlainString()} $currency")
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun SearchDialogs(
    dialog: SearchDialog?,
    uiState: SearchState,
    onEvent: (SearchEvent) -> Unit,
    dismiss: () -> Unit,
) {
    val filter = uiState.filter
    when (dialog) {
        null -> Unit
        SearchDialog.Type -> MultiChoiceDialog(
            title = stringResource(R.string.filter_type_title),
            options = TransactionType.entries.map { ChoiceOption(it.name, stringResource(typeLabelRes(it))) },
            selected = filter.types.map { it.name }.toSet(),
            onDismiss = dismiss,
            onConfirm = { keys ->
                dismiss()
                onEvent(SearchEvent.SetTypes(keys.map { TransactionType.valueOf(it) }.toSet()))
            },
        )

        SearchDialog.Account -> MultiChoiceDialog(
            title = stringResource(R.string.accounts),
            options = uiState.accounts.map { ChoiceOption(it.id.toString(), it.name) },
            selected = filter.accountIds.map { it.toString() }.toSet(),
            onDismiss = dismiss,
            onConfirm = { keys ->
                dismiss()
                onEvent(SearchEvent.SetAccounts(keys.map(UUID::fromString).toSet()))
            },
        )

        SearchDialog.Category -> {
            val unspecified = stringResource(R.string.unspecified)
            MultiChoiceDialog(
                title = stringResource(R.string.categories),
                options = listOf(ChoiceOption(NoCategoryKey, unspecified)) +
                    uiState.categories.map { ChoiceOption(it.id.value.toString(), it.name.value) },
                selected = filter.categoryIds.map { it?.toString() ?: NoCategoryKey }.toSet(),
                onDismiss = dismiss,
                onConfirm = { keys ->
                    dismiss()
                    onEvent(
                        SearchEvent.SetCategories(
                            keys.map { if (it == NoCategoryKey) null else UUID.fromString(it) }.toSet()
                        )
                    )
                },
            )
        }

        SearchDialog.Tags -> MultiChoiceDialog(
            title = stringResource(R.string.tags),
            options = uiState.tags.map { ChoiceOption(it.id.value.toString(), it.name.value) },
            selected = filter.tagIds.map { it.toString() }.toSet(),
            onDismiss = dismiss,
            onConfirm = { keys ->
                dismiss()
                onEvent(SearchEvent.SetTags(keys.map(UUID::fromString).toSet()))
            },
        )

        SearchDialog.Amount -> AmountRangeDialog(
            currency = uiState.baseCurrency,
            initial = AmountBounds(filter.minAmount, filter.maxAmount),
            onDismiss = dismiss,
            onConfirm = {
                dismiss()
                onEvent(SearchEvent.SetAmount(it.min, it.max))
            },
        )

        SearchDialog.Date -> PeriodDialog(
            dismiss = dismiss,
            onPick = {
                dismiss()
                onEvent(SearchEvent.SetPeriod(it))
            },
        )

        SearchDialog.Save -> SaveDialog(
            dismiss = dismiss,
            onSave = {
                dismiss()
                onEvent(SearchEvent.SaveAsReport(it))
            },
        )
    }
}

private const val NoCategoryKey = ""

@Composable
private fun SaveDialog(dismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    FernAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.search_save_as_report)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.saved_filter_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { close { onSave(name) } }) {
                Text(stringResource(R.string.save))
            }
        },
    )
}

/** Presets first (they stay current: "this month" is next month's month), then a custom range. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodDialog(dismiss: () -> Unit, onPick: (TimePeriod) -> Unit) {
    val startDay = fernWalletCtx().startDayOfMonth
    val today = LocalDate.now()
    var custom by remember { mutableStateOf(false) }
    if (custom) {
        val state = rememberDateRangePickerState()
        val converter = LocalTimeConverter.current
        DatePickerDialog(
            onDismissRequest = dismiss,
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null && state.selectedEndDateMillis != null,
                    onClick = {
                        // The picker's days are UTC midnights; the range is those calendar days, in local time.
                        val from = LocalDate.ofEpochDay(
                            Math.floorDiv(requireNotNull(state.selectedStartDateMillis), MillisPerDay)
                        )
                        val to = LocalDate.ofEpochDay(
                            Math.floorDiv(requireNotNull(state.selectedEndDateMillis), MillisPerDay)
                        )
                        with(converter) {
                            onPick(
                                TimePeriod(
                                    fromToRange = FromToTimeRange(
                                        from = from.atStartOfDay().toUTC(),
                                        to = to.atTime(LocalTime.MAX).toUTC(),
                                    )
                                )
                            )
                        }
                    },
                ) { Text(stringResource(R.string.filter_apply)) }
            },
        ) { DateRangePicker(state = state, modifier = Modifier.heightIn(max = 520.dp)) }
        return
    }
    val current = TimePeriod.currentMonthPeriodDate(startDay, today)
    fun month(date: LocalDate) = TimePeriod(
        month = com.fernwallet.legacy.data.model.Month.fromMonthValue(date.monthValue),
        year = date.year,
    )
    val presets = listOf(
        R.string.filter_period_this_month to month(current),
        R.string.filter_period_last_month to month(current.minusMonths(1)),
        R.string.filter_period_last_30_days to
            TimePeriod(lastNRange = LastNTimeRange(30, com.fernwallet.data.model.IntervalType.DAY)),
        R.string.filter_period_last_12_months to
            TimePeriod(lastNRange = LastNTimeRange(12, com.fernwallet.data.model.IntervalType.MONTH)),
    )
    FernAlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.filter_period_title)) },
        text = {
            Column {
                presets.forEach { (label, period) ->
                    TextButton(modifier = Modifier.fillMaxWidth(), onClick = { close { onPick(period) } }) {
                        Text(modifier = Modifier.fillMaxWidth(), text = stringResource(label))
                    }
                }
                TextButton(modifier = Modifier.fillMaxWidth(), onClick = { custom = true }) {
                    Text(modifier = Modifier.fillMaxWidth(), text = stringResource(R.string.filter_period_custom))
                }
            }
        },
        confirmButton = {},
    )
}

private const val MillisPerDay = 86_400_000L

@Preview
@Composable
private fun Preview(isDark: Boolean = false) {
    FernPreview(isDark) {
        SearchUi(
            uiState = SearchState(
                searchQuery = "",
                transactions = persistentListOf(),
                baseCurrency = "",
                accounts = persistentListOf(),
                categories = persistentListOf(),
            ),
            onEvent = {}
        )
    }
}

/** For screenshot testing */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchUiTest(isDark: Boolean) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    FernComponentPreview(theme = theme) {
        Preview(isDark)
    }
}

/** For screenshot testing: two chips set and a recent search. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchFiltersUiTest(isDark: Boolean) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    val food = Category(
        name = NotBlankTrimmedString.unsafe("Food"),
        color = ColorInt(0xFF4CAF50.toInt()),
        icon = null,
        id = CategoryId(UUID.fromString("00000000-0000-0000-0000-00000000000f")),
        orderNum = 0.0,
    )
    FernComponentPreview(theme = theme) {
        FernPreview(isDark) {
        SearchUi(
            uiState = SearchState(
                searchQuery = "",
                transactions = persistentListOf(),
                baseCurrency = "EUR",
                accounts = persistentListOf(),
                categories = persistentListOf(food),
                filter = SearchFilter(
                    types = setOf(TransactionType.EXPENSE),
                    categoryIds = setOf(food.id.value),
                    minAmount = java.math.BigDecimal("10"),
                    maxAmount = java.math.BigDecimal("50"),
                ),
                recentSearches = persistentListOf("coffee", "rent"),
            ),
            onEvent = {},
        )
        }
    }
}

/** For screenshot testing: two transactions ticked, with the selection bar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchSelectionUiTest(isDark: Boolean) {
    val theme = if (isDark) Theme.DARK else Theme.LIGHT
    val account = com.fernwallet.legacy.datamodel.Account(name = "Cash", color = 0xFF13876A.toInt())
    fun row(
        title: String,
        amount: String,
        type: TransactionType = TransactionType.EXPENSE
    ) = com.fernwallet.base.legacy.Transaction(
        accountId = account.id,
        type = type,
        amount = java.math.BigDecimal(amount),
        title = title,
        dateTime = java.time.Instant.parse("2026-12-01T10:00:00Z"),
    )
    val lunch = row("Lunch", "25.50")
    val rent = row("Rent", "900")
    val salary = row("Salary", "3200", TransactionType.INCOME)
    com.fernwallet.legacy.FernWalletPreview(theme) {
        run {
            SearchUi(
                uiState = SearchState(
                    searchQuery = "",
                    transactions = persistentListOf(lunch, rent, salary),
                    baseCurrency = "EUR",
                    accounts = persistentListOf(account),
                    categories = persistentListOf(),
                    filter = SearchFilter(types = setOf(TransactionType.EXPENSE, TransactionType.INCOME)),
                    selectedIds = setOf(lunch.id, rent.id),
                    selectionTotal = com.fernwallet.domain.bulk.SelectionTotal(
                        count = 2,
                        net = java.math.BigDecimal("-925.50"),
                        currency = "EUR",
                        transfers = 0,
                        leftOut = emptyList(),
                    ),
                ),
                onEvent = {},
            )
        }
    }
}
