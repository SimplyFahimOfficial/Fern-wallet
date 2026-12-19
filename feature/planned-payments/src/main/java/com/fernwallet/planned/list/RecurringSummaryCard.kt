package com.fernwallet.planned.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.data.model.Category
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.legacy.utils.format
import com.fernwallet.ui.R
import com.fernwallet.wallet.domain.deprecated.logic.RecurringSummary
import kotlinx.collections.immutable.ImmutableList
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** NEW-05: what recurring expenses cost per month and year, by category, and what is due next. */
@Composable
fun RecurringSummaryCard(
    summary: RecurringSummary,
    currency: String,
    categories: ImmutableList<Category>,
    modifier: Modifier = Modifier,
) {
    if (summary.monthly.signum() == 0 && summary.leftOut == 0) return
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val label = UI.typo.c.style(color = UI.colors.gray)
    val value = UI.typo.b2.style(color = UI.colors.pureInverse)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .background(UI.colors.medium, UI.shapes.r4)
            .padding(20.dp)
    ) {
        Text(
            text = stringResource(R.string.recurring_summary_title),
            style = UI.typo.b1.style(fontWeight = FontWeight.ExtraBold, color = UI.colors.pureInverse)
        )
        Text(
            modifier = Modifier.padding(top = 8.dp),
            text = stringResource(
                R.string.recurring_summary_per_month,
                summary.monthly.toDouble().format(currency),
                currency
            ),
            style = value
        )
        Text(
            text = stringResource(
                R.string.recurring_summary_per_year,
                summary.yearly.toDouble().format(currency),
                currency
            ),
            style = value
        )
        summary.categories.forEach { share ->
            Text(
                modifier = Modifier.padding(top = 4.dp),
                text = (
                    categories.find { it.id.value == share.categoryId }?.name?.value
                    ?: stringResource(R.string.recurring_summary_no_category)
                ) +
                    ": " + share.monthly.toDouble().format(currency) + " $currency",
                style = label
            )
        }
        summary.next.forEach { next ->
            Text(
                modifier = Modifier.padding(top = 4.dp),
                text = stringResource(
                    R.string.recurring_summary_next,
                    next.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.pp_reminder_untitled),
                    with(LocalTimeConverter.current) { next.dueDate.toLocalDate() }.format(date)
                ),
                style = label
            )
        }
        if (summary.leftOut > 0) {
            Text(
                modifier = Modifier.padding(top = 8.dp),
                text = stringResource(R.string.recurring_summary_left_out, summary.leftOut),
                style = UI.typo.c.style(color = UI.colors.orange)
            )
        }
    }
}
