package com.fernwallet.budgets

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.data.insights.MonthBucket
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.domain.budget.BudgetPeriod
import com.fernwallet.domain.budget.BudgetResult
import com.fernwallet.domain.budget.BudgetStatus
import com.fernwallet.legacy.utils.format
import com.fernwallet.ui.R
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The name of a period in a list: "Dec 26", "7 Dec" or "2026". */
internal fun periodLabel(period: BudgetPeriod, bucket: MonthBucket, zone: ZoneId, locale: Locale): String {
    val start = bucket.start.atZone(zone)
    return when (period) {
        BudgetPeriod.MONTH -> DateTimeFormatter.ofPattern("LLL yy", locale).format(start)
        BudgetPeriod.WEEK -> DateTimeFormatter.ofPattern("d LLL", locale).format(start)
        BudgetPeriod.YEAR -> DateTimeFormatter.ofPattern("yyyy", locale).format(start)
    }
}

/** From the first to the last day of a period, as dates ("Dec 1, 2026 – Dec 31, 2026"). */
internal fun periodRange(bucket: MonthBucket, zone: ZoneId, locale: Locale): String {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return "${format.format(bucket.start.atZone(zone))} \u2013 ${format.format(bucket.end.minusMillis(1).atZone(zone))}"
}

/** "This month", "This week" or "This year". */
internal fun currentLabel(period: BudgetPeriod): Int = when (period) {
    BudgetPeriod.MONTH -> R.string.budget_period_this_month
    BudgetPeriod.WEEK -> R.string.budget_period_this_week
    BudgetPeriod.YEAR -> R.string.budget_period_this_year
}

/**
 * How the budget's finished periods ended (NEW-08), newest first. Each row reads as one sentence to a screen reader,
 * and the status is words as well as colour.
 */
@Composable
fun BudgetHistory(
    period: BudgetPeriod,
    history: List<BudgetResult>,
    currency: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val zone = LocalTimeProvider.current.getZoneId()
    val locale = remember { Locale.getDefault() }
    Column(modifier.padding(horizontal = 24.dp)) {
        TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.budget_history_hide else R.string.budget_history))
        }
        if (!expanded) return@Column
        if (history.isEmpty()) {
            Text(stringResource(R.string.budget_history_none), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        history.forEach { result ->
            val label = periodLabel(period, result.period, zone, locale)
            val spent = "${result.spent.toDouble().format(currency)} $currency"
            val limit = "${result.limit.toDouble().format(currency)} $currency"
            val difference = "${result.remaining.abs().toDouble().format(currency)} $currency"
            val over = result.status == BudgetStatus.Over
            val sentence = stringResource(
                if (over) R.string.budget_history_over else R.string.budget_history_within,
                label,
                spent,
                limit,
                difference,
            )
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) {
                    contentDescription = sentence
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Column(horizontalAlignment = Alignment.End) {
                    Text("$spent / $limit", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = stringResource(if (over) R.string.budget_status_over else R.string.budget_status_within),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = FernTheme.palette.smallText(if (over) ColorToken.Overdue else ColorToken.Income),
                    )
                }
            }
        }
        Text(
            modifier = Modifier.padding(top = 4.dp),
            text = stringResource(R.string.budget_history_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What the card says under the name: the period, the dates it covers, and which currencies were left out. */
@Composable
internal fun BudgetPeriodCaption(display: com.fernwallet.budgets.model.DisplayBudget, modifier: Modifier = Modifier) {
    val current = display.progress?.current ?: return
    val zone = LocalTimeProvider.current.getZoneId()
    val locale = remember { Locale.getDefault() }
    Column(modifier) {
        Text(
            text = stringResource(currentLabel(display.period)) + " \u00b7 " +
                periodRange(current.period, zone, locale),
            style = MaterialTheme.typography.bodySmall,
        )
        if (current.leftOut.isNotEmpty()) {
            Text(
                text = stringResource(R.string.budget_left_out_rates, current.leftOut.joinToString()),
                style = MaterialTheme.typography.bodySmall,
                color = FernTheme.palette.smallText(ColorToken.Upcoming),
            )
        }
    }
}
