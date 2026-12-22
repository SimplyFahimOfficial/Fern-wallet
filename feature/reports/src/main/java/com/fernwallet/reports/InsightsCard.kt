package com.fernwallet.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.legacy.utils.format
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.HiddenAmount
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.amount.hiddenAmount
import com.fernwallet.ui.amount.withSpokenMask
import com.fernwallet.ui.component.chart.ChartLine
import com.fernwallet.ui.component.chart.TrendLineChart
import com.fernwallet.ui.component.chart.compactAmount
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The first card of Reports (NEW-03): net worth now, its last six months, and this month's income and expenses.
 * The full trends are one tap away. Amounts follow the user's "Hide balance".
 */
@Composable
internal fun InsightsCard(
    insights: InsightsResult,
    hidden: Boolean,
    onReveal: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val points = insights.series.points
    val now = points.last()
    val currency = insights.baseCurrency
    fun money(value: BigDecimal) =
        if (hidden) HiddenAmount else "${value.toDouble().format(currency)} $currency"
    val spokenHidden = stringResource(R.string.amount_hidden)
    val incomeHidden = hidden || LocalAmountPrivacy.current.incomeHidden
    fun incomeMoney(value: BigDecimal) = if (incomeHidden) HiddenAmount else money(value)
    val zone = LocalTimeProvider.current.getZoneId()
    val labels = remember(points) {
        val formatter = DateTimeFormatter.ofPattern("LLL yy", Locale.getDefault())
        points.map { formatter.format(it.bucket.start.atZone(zone)) }
    }
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    val point = points[selected]
    val selectedText = stringResource(
        R.string.insights_selected_net_worth,
        labels[selected],
        money(point.netWorth),
        money(point.assets),
        money(point.liabilities),
    )
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = FernTheme.palette[ColorToken.Card]),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.insights_card_title), style = MaterialTheme.typography.labelLarge)
                    Text(
                        modifier = if (hidden) Modifier.hiddenAmount(onReveal) else Modifier,
                        text = money(now.netWorth),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onOpen) {
                    Text(stringResource(R.string.insights_card_action))
                }
            }
            TrendLineChart(
                lines = listOf(
                    ChartLine(points.map { it.netWorth.toDouble() }, FernTheme.palette[ColorToken.Accent], 3.dp)
                ),
                xLabels = labels,
                selected = selected,
                onSelect = { selected = it },
                summary = stringResource(
                    R.string.insights_chart_net_worth_summary,
                    points.size,
                    money(points.first().netWorth),
                    money(now.netWorth),
                ).withSpokenMask(spokenHidden),
                selectedDescription = selectedText.withSpokenMask(spokenHidden),
                previousLabel = stringResource(R.string.insights_previous_month),
                nextLabel = stringResource(R.string.insights_next_month),
                format = { if (hidden) HiddenAmount else compactAmount(it) },
                height = 120.dp,
            )
            Text(
                modifier = Modifier.padding(top = 4.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = selectedText.withSpokenMask(spokenHidden)
                },
                text = selectedText,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        R.string.insights_card_this_month,
                        incomeMoney(now.income),
                        money(now.expenses)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
