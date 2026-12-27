@file:Suppress("MagicNumber")

package com.fernwallet.balance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.expenseInk
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.ui.glass.LensSegmentedControl
import com.fernwallet.domain.insights.CategoryComparison
import com.fernwallet.domain.insights.CategorySpend
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.domain.insights.InsightsSpan
import com.fernwallet.domain.insights.TrendPoint
import com.fernwallet.domain.insights.TrendSeries
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import com.fernwallet.legacy.utils.format
import com.fernwallet.navigation.BalanceScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.HiddenAmount
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.amount.spokenMask
import com.fernwallet.ui.amount.withSpokenMask
import com.fernwallet.ui.component.FernTopBar
import com.fernwallet.ui.component.chart.ChartLine
import com.fernwallet.ui.component.chart.TrendBarChart
import com.fernwallet.ui.component.chart.TrendLineChart
import com.fernwallet.ui.component.chart.compactAmount
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.persistentMapOf
import java.math.BigDecimal
import java.time.Instant
import java.util.Locale
import java.util.UUID

/** Net worth and cash-flow trends (NEW-03); where Home's balance long-press goes. */
@Composable
fun BalanceScreen(screen: BalanceScreen) {
    val viewModel: BalanceViewModel = viewModel()
    val uiState = viewModel.uiState()
    val nav = navigation()

    InsightsUi(state = uiState, onEvent = viewModel::onEvent, onBack = { nav.back() })
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
internal fun InsightsUi(
    state: BalanceState,
    onEvent: (BalanceEvent) -> Unit,
    onBack: () -> Unit,
) {
    val privacy = LocalAmountPrivacy.current
    // Hidden by this screen's own switch or by the settings (and not shown for a moment).
    val anyHidden = state.hidden || privacy.netHidden
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        FernTopBar(
            title = stringResource(R.string.insights_title),
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = {
                        when {
                            anyHidden -> {
                                privacy.revealNet()
                                if (state.hidden) onEvent(BalanceEvent.OnToggleHidden)
                            }
                            // Shown for a moment by a setting: hide again. Otherwise this screen's own switch.
                            privacy.peekingBalance || privacy.peekingIncome -> privacy.concealAll()
                            else -> onEvent(BalanceEvent.OnToggleHidden)
                        }
                    }
                ) {
                    Icon(
                        painter = painterResource(if (anyHidden) R.drawable.ic_visible else R.drawable.ic_hide_m),
                        contentDescription = stringResource(
                            if (anyHidden) R.string.insights_show_amounts else R.string.insights_hide_amounts
                        ),
                    )
                }
            },
        )
        val insights = state.insights
        when {
            insights == null && state.failed -> Message(
                R.string.insights_failed,
                retry = { onEvent(BalanceEvent.OnRetry) }
            )
            insights == null -> Box { CircularProgressIndicator() }
            else -> InsightsContent(state, insights, onEvent)
        }
    }
}

@Composable
private fun Box(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Message(text: Int, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
        TextButton(onClick = retry) { Text(stringResource(R.string.insights_retry)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
private fun InsightsContent(state: BalanceState, insights: InsightsResult, onEvent: (BalanceEvent) -> Unit) {
    val points = insights.series.points
    val zone = LocalTimeProvider.current.getZoneId()
    val locale = remember { Locale.getDefault() }
    val labels = remember(points) { points.map { monthLabel(it.bucket.start, zone, locale) } }
    val currency = insights.baseCurrency
    // "Hide income" also covers what is worked out from income: with the income shown and the net or the
    // expenses next to it, the hidden one would follow.
    val privacy = LocalAmountPrivacy.current
    val hidden = state.hidden || privacy.balanceHidden
    fun money(
        value: BigDecimal
    ): String = if (hidden) HiddenAmount else "${value.toDouble().format(currency)} $currency"
    val spokenHidden = stringResource(R.string.amount_hidden)
    val incomeHidden = state.hidden || privacy.incomeHidden
    val netHidden = state.hidden || privacy.netHidden
    fun incomeMoney(value: BigDecimal): String = if (incomeHidden) HiddenAmount else money(value)
    fun netMoney(value: BigDecimal): String = if (netHidden) HiddenAmount else money(value)
    val selected = state.selected.coerceIn(0, points.lastIndex)
    val point = points[selected]

    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
    ) {
        item {
            val spanLabels = InsightsSpan.entries.associateWith { stringResource(spanLabel(it)) }
            LensSegmentedControl(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                options = InsightsSpan.entries,
                selected = state.span,
                onSelect = { onEvent(BalanceEvent.OnSetSpan(it)) },
                label = { spanLabels.getValue(it) },
            )
        }
        item {
            // The figures below are the last ones that loaded: say the reload failed.
            if (state.failed) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.insights_failed), style = MaterialTheme.typography.bodyLarge)
                    TextButton(onClick = { onEvent(BalanceEvent.OnRetry) }) {
                        Text(stringResource(R.string.insights_retry))
                    }
                }
            }
            Summary(insights, points.last(), ::money)
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        item { SectionTitle(R.string.insights_net_worth_title) }
        item {
            val palette = FernTheme.palette
            val netWorth = stringResource(R.string.insights_net_worth)
            val selectedText = stringResource(
                R.string.insights_selected_net_worth,
                labels[selected],
                money(point.netWorth),
                money(point.assets),
                money(point.liabilities),
            )
            TrendLineChart(
                modifier = Modifier.padding(horizontal = 16.dp),
                lines = listOf(
                    ChartLine(points.map { it.assets.toDouble() }, palette[ColorToken.Income]),
                    ChartLine(points.map { -it.liabilities.toDouble() }, palette[palette.expenseInk()]),
                    ChartLine(points.map { it.netWorth.toDouble() }, palette[ColorToken.Accent], strokeWidth = 3.dp),
                ),
                xLabels = labels,
                selected = selected,
                onSelect = { onEvent(BalanceEvent.OnSelect(it)) },
                summary = (
                    stringResource(
                        R.string.insights_chart_net_worth_summary,
                        points.size, money(points.first().netWorth), money(points.last().netWorth),
                    ) + " " + netWorth
                    ).withSpokenMask(spokenHidden),
                selectedDescription = selectedText.withSpokenMask(spokenHidden),
                previousLabel = stringResource(R.string.insights_previous_month),
                nextLabel = stringResource(R.string.insights_next_month),
                format = { if (hidden) HiddenAmount else compactAmount(it) },
            )
            Readout(selectedText, selectedText.withSpokenMask(spokenHidden))
        }
        if (insights.series.convertedAtCurrentRates) {
            item { Note(stringResource(R.string.insights_valuation_note)) }
        }
        item { SectionTitle(R.string.insights_cash_flow_title) }
        item {
            val net = point.cashFlow
            val selectedText = stringResource(
                R.string.insights_selected_cash_flow,
                labels[selected],
                incomeMoney(point.income),
                money(point.expenses),
                netMoney(net),
            )
            TrendBarChart(
                modifier = Modifier.padding(horizontal = 16.dp),
                income = points.map { it.income.toDouble() },
                expenses = points.map { it.expenses.toDouble() },
                xLabels = labels,
                selected = selected,
                onSelect = { onEvent(BalanceEvent.OnSelect(it)) },
                summary = stringResource(R.string.insights_chart_cash_flow_summary, points.size),
                selectedDescription = selectedText.withSpokenMask(spokenHidden),
                previousLabel = stringResource(R.string.insights_previous_month),
                nextLabel = stringResource(R.string.insights_next_month),
                // The axis shows the larger of income and expenses, so it follows both (and the net).
                format = { if (netHidden) HiddenAmount else compactAmount(it) },
            )
            Readout(selectedText, selectedText.withSpokenMask(spokenHidden))
            Note(stringResource(R.string.insights_cash_flow_note))
        }
        item { SectionTitle(R.string.insights_categories_title) }
        item { Categories(insights.categories, state, ::money) }
        item { SectionTitle(R.string.insights_month_by_month) }
        itemsIndexed(points.asReversed(), key = { _, month -> month.bucket.index }) { reversed, row ->
            val index = points.lastIndex - reversed
            MonthRow(
                labels[index],
                row,
                index == selected,
                ::money,
                ::incomeMoney
            ) { onEvent(BalanceEvent.OnSelect(index)) }
        }
        item { MissingRatesNotice(currencies = insights.missingRates.toImmutableList()) }
        item {
            MissingRatesNotice(
                currencies = insights.unconvertedLoanRecords.toImmutableList(),
                message = R.string.loan_records_left_out_notice,
            )
        }
    }
}

private fun spanLabel(span: InsightsSpan): Int = when (span) {
    InsightsSpan.SixMonths -> R.string.insights_span_6
    InsightsSpan.TwelveMonths -> R.string.insights_span_12
    InsightsSpan.AllHistory -> R.string.insights_span_all
}

@Composable
private fun Summary(insights: InsightsResult, now: TrendPoint, money: (BigDecimal) -> String) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.insights_net_worth), style = MaterialTheme.typography.labelLarge)
        val spoken = stringResource(R.string.amount_hidden)
        Text(
            modifier = Modifier.spokenMask(money(now.netWorth), spoken),
            text = money(now.netWorth),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Figure(
                R.string.insights_assets,
                money(now.assets),
                FernTheme.palette.smallText(ColorToken.Income),
            )
            Figure(
                R.string.insights_liabilities,
                money(now.liabilities),
                FernTheme.palette.smallText(FernTheme.palette.expenseInk()),
            )
        }
        val afterPlanned = stringResource(R.string.insights_after_planned, money(insights.netWorthAfterPlanned))
        Text(
            modifier = Modifier.padding(top = 8.dp).spokenMask(afterPlanned, spoken),
            text = afterPlanned,
            style = MaterialTheme.typography.bodyMedium,
            color = FernTheme.palette.smallText(ColorToken.Upcoming),
        )
    }
}

@Composable
private fun Figure(label: Int, value: String, color: Color) {
    Column {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
        Text(
            modifier = Modifier.spokenMask(value, stringResource(R.string.amount_hidden)),
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color,
        )
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        text = stringResource(text),
        style = MaterialTheme.typography.titleMedium,
    )
}

/** The selected month in words; a live region, so TalkBack says it when a month is picked. */
@Composable
private fun Readout(text: String, spoken: String) {
    Text(
        modifier = Modifier.padding(
            horizontal = 16.dp,
            vertical = 8.dp
        ).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = spoken
        },
        text = text,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Note(text: String) {
    Text(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Categories(comparison: CategoryComparison, state: BalanceState, money: (BigDecimal) -> String) {
    val unspecified = stringResource(R.string.unspecified)
    val visible = comparison.rows.filter { it.current.signum() > 0 || (it.average?.signum() ?: 0) > 0 }.take(
        MaxCategories
    )
    Column(Modifier.padding(horizontal = 16.dp)) {
        Note(
            if (comparison.periodsAveraged == 0) {
                stringResource(R.string.insights_categories_no_average)
            } else {
                stringResource(R.string.insights_categories_caption, comparison.periodsAveraged)
            }
        )
        if (visible.isEmpty()) {
            Text(stringResource(R.string.insights_categories_none), style = MaterialTheme.typography.bodyMedium)
        }
        val scale = visible.maxOfOrNull { maxOf(it.current, it.average ?: BigDecimal.ZERO) } ?: BigDecimal.ONE
        visible.forEach { row ->
            CategoryRow(row, row.categoryId?.let { state.categoryNames[it] } ?: unspecified, scale, money)
        }
    }
}

@Composable
private fun CategoryRow(row: CategorySpend, name: String, scale: BigDecimal, money: (BigDecimal) -> String) {
    val average = row.average
    val description = if (average == null) {
        stringResource(R.string.insights_category_row_no_average, name, money(row.current))
    } else {
        stringResource(R.string.insights_category_row, name, money(row.current), money(average))
    }
    val over = average != null && row.current > average
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {
        contentDescription = description
    }
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(money(row.current), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        LinearProgressIndicator(
            progress = { ratio(row.current, scale) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            color = if (over) FernTheme.palette[ColorToken.Overdue] else FernTheme.palette[ColorToken.Accent],
        )
        if (average != null) {
            val difference = (row.current - average).abs()
            Text(
                text = stringResource(
                    if (over) R.string.insights_vs_more else R.string.insights_vs_less,
                    money(difference),
                ) + " · " + money(average),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val MaxCategories = 8

internal fun ratio(value: BigDecimal, scale: BigDecimal): Float =
    if (scale.signum() <= 0) 0f else value.divide(scale, java.math.MathContext.DECIMAL32).toFloat().coerceIn(0f, 1f)

@Composable
private fun MonthRow(
    label: String,
    point: TrendPoint,
    selected: Boolean,
    money: (BigDecimal) -> String,
    incomeMoney: (BigDecimal) -> String,
    onClick: () -> Unit
) {
    val text = stringResource(
        R.string.insights_month_row,
        label,
        money(point.netWorth),
        incomeMoney(point.income),
        money(point.expenses),
    ).withSpokenMask(stringResource(R.string.amount_hidden))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = text
                this.selected = selected
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(money(point.netWorth), style = MaterialTheme.typography.bodyMedium)
            Text(
                "${incomeMoney(point.income)} / ${money(point.expenses)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun previewResult(): InsightsResult {
    fun bucket(
        i: Int
    ) = MonthBucket(i, Instant.parse("2026-0${i + 1}-01T00:00:00Z"), Instant.parse("2026-0${i + 2}-01T00:00:00Z"))
    val points = listOf(
        TrendPoint(bucket(0), BigDecimal(8000), BigDecimal(1500), BigDecimal(2900), BigDecimal(2300)),
        TrendPoint(bucket(1), BigDecimal(8600), BigDecimal(1400), BigDecimal(3100), BigDecimal(2500)),
        TrendPoint(bucket(2), BigDecimal(8200), BigDecimal(1300), BigDecimal(2800), BigDecimal(3200)),
        TrendPoint(bucket(3), BigDecimal(9400), BigDecimal(1300), BigDecimal(3600), BigDecimal(2400)),
        TrendPoint(bucket(4), BigDecimal(10100), BigDecimal(1200), BigDecimal(3000), BigDecimal(2300)),
        TrendPoint(bucket(5), BigDecimal(10900), BigDecimal(1100), BigDecimal(3200), BigDecimal(1200)),
    )
    val food = UUID.fromString("00000000-0000-0000-0000-00000000000f")
    return InsightsResult(
        baseCurrency = "EUR",
        series = TrendSeries(points, emptyList(), convertedAtCurrentRates = true),
        categories = CategoryComparison(
            listOf(
                CategorySpend(food, BigDecimal(420), BigDecimal(380)),
                CategorySpend(null, BigDecimal(90), BigDecimal(150)),
            ),
            periodsAveraged = 3,
            missingRates = emptyList(),
        ),
        netWorthAfterPlanned = BigDecimal(9500),
        plannedImpact = BigDecimal(-300),
        missingRates = emptyList(),
    )
}

@Preview
@Composable
private fun Preview(theme: Theme = Theme.LIGHT) {
    FernWalletPreview(theme) {
        InsightsUi(
            state = BalanceState(
                loading = false,
                insights = previewResult(),
                selected = 5,
                categoryNames = persistentMapOf(UUID.fromString("00000000-0000-0000-0000-00000000000f") to "Food"),
            ),
            onEvent = {},
            onBack = {},
        )
    }
}

/** For screenshot testing */
@Composable
fun BalanceScreenUiTest(isDark: Boolean) {
    Preview(if (isDark) Theme.DARK else Theme.LIGHT)
}

/** For screenshot testing: the user's "Hide balance" is on. */
@Composable
fun BalanceScreenHiddenUiTest(isDark: Boolean) {
    FernWalletPreview(if (isDark) Theme.DARK else Theme.LIGHT) {
        InsightsUi(
            state = BalanceState(loading = false, insights = previewResult(), selected = 5, hidden = true),
            onEvent = {},
            onBack = {},
        )
    }
}

/** For tests: this screen's UI with any state. */
@Composable
fun InsightsScreenForTest(state: BalanceState, onEvent: (BalanceEvent) -> Unit = {}) {
    InsightsUi(state = state, onEvent = onEvent, onBack = {})
}
