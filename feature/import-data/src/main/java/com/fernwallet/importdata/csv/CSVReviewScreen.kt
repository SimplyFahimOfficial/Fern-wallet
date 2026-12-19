package com.fernwallet.importdata.csv

import com.fernwallet.ui.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.selection.toggleable
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.colorAs
import com.fernwallet.importdata.csv.domain.PlannedRow
import com.fernwallet.importdata.csv.domain.select
import java.math.BigDecimal
import java.text.DecimalFormat
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The prepared import. Nothing is written until Confirm; Back and Cancel leave the wallet as it is. */
@Composable
internal fun CSVReviewUI(
    review: UIState.Review,
    onEvent: (CSVEvent) -> Unit,
) {
    val plan = review.plan
    val selection = plan.select(review.excludedLines)
    // Back steps to the mapping instead of leaving, so a stale review is never kept around.
    BackHandler { onEvent(CSVEvent.BackToMapping) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
        ) {
            item(key = "summary") {
                Text(text = stringResource(R.string.import_review_title), style = UI.typo.h2)
                Spacer8()
                Text(
                    text = stringResource(
                        R.string.import_review_summary,
                        plan.rows.size,
                        selection.rows.size,
                        plan.rejected.size
                    ),
                    style = UI.typo.b1,
                )
                Text(
                    text = stringResource(R.string.import_review_nothing_saved),
                    style = UI.typo.c.colorAs(UI.colors.gray),
                )
                if (review.error != null) {
                    Spacer8()
                    Text(text = review.error, style = UI.typo.b2.colorAs(UI.colors.red))
                }
            }

            if (selection.accounts.isNotEmpty() || selection.categories.isNotEmpty()) {
                item(key = "created") {
                    Spacer8()
                    Text(text = stringResource(R.string.import_review_will_create), style = UI.typo.b1)
                    selection.accounts.forEach {
                        Text(
                            text = stringResource(R.string.import_review_account, it.name, it.currency),
                            style = UI.typo.nB2
                        )
                    }
                    selection.categories.forEach {
                        Text(text = stringResource(R.string.import_review_category, it.name), style = UI.typo.nB2)
                    }
                }
            }

            if (plan.rejected.isNotEmpty()) {
                item(key = "rejected_title") {
                    Spacer8()
                    Text(text = stringResource(R.string.import_review_rejected_title), style = UI.typo.b1)
                }
                items(plan.rejected, key = { "rejected_${it.line}" }) {
                    Text(
                        text = stringResource(R.string.import_review_rejected_row, it.line, it.reason),
                        style = UI.typo.nB2.colorAs(UI.colors.red),
                    )
                }
            }

            item(key = "accepted_title") {
                Spacer8()
                Text(text = stringResource(R.string.import_review_accepted_title), style = UI.typo.b1)
            }
            items(plan.rows, key = { "row_${it.line}" }) { row ->
                PlannedRowItem(
                    row = row,
                    selected = row.line !in review.excludedLines,
                    onToggle = { onEvent(CSVEvent.ToggleRow(row.line)) },
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = selection.rows.isNotEmpty(),
                onClick = { onEvent(CSVEvent.ConfirmImport) },
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.import_review_confirm,
                        selection.rows.size,
                        selection.rows.size
                    )
                )
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { onEvent(CSVEvent.BackToMapping) },
                ) {
                    Text(text = stringResource(R.string.import_review_change_mapping))
                }
                Spacer8(horizontal = true)
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { onEvent(CSVEvent.CancelImport) },
                ) {
                    Text(text = stringResource(R.string.import_review_cancel))
                }
            }
        }
    }
}

@Composable
private fun PlannedRowItem(
    row: PlannedRow,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    // One toggle for the whole row, so a screen reader announces the row's text with the check state.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = selected, onCheckedChange = null)
        Column {
            Text(
                text = stringResource(
                    R.string.import_review_row_title,
                    row.line,
                    row.date.display(),
                    stringResource(row.transaction.type.label())
                ),
                style = UI.typo.nB2,
                fontWeight = FontWeight.Bold,
            )
            Text(text = row.describe(), style = UI.typo.nB2)
            val details = listOfNotNull(
                row.transaction.title,
                row.categoryName?.let { stringResource(R.string.import_review_row_category, it) },
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(text = details, style = UI.typo.c.colorAs(UI.colors.gray))
            }
            row.duplicate?.let {
                Text(
                    text = it.inFileLine?.let { line -> stringResource(R.string.import_review_duplicate_in_file, line) }
                        ?: stringResource(R.string.import_review_duplicate_in_wallet),
                    style = UI.typo.c.colorAs(UI.colors.orange),
                )
            }
        }
    }
}

@StringRes
private fun TransactionType.label(): Int = when (this) {
    TransactionType.INCOME -> R.string.income
    TransactionType.EXPENSE -> R.string.expense
    TransactionType.TRANSFER -> R.string.transfer
}

/** "Wallet: 100 USD" or, for a transfer, "Wallet → Bank: 100 USD → 8,300 INR" (amount first, DSN-04). */
private fun PlannedRow.describe(): String {
    val amount = "${transaction.amount.format()} $currency"
    return if (toAccountName != null) {
        "$accountName → $toAccountName: $amount → ${transaction.toAmount.format()} $toCurrency"
    } else {
        "$accountName: $amount"
    }
}

private val DateAndTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private val DateOnly = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

/** Date files often have no time of day; don't show a made-up midnight. */
private fun LocalDateTime.display(): String =
    if (toLocalTime() == LocalTime.MIDNIGHT) DateOnly.format(this) else DateAndTime.format(this)

// Up to 8 decimals so small crypto amounts (0.001 BTC) are shown as they will be saved.
private fun BigDecimal.format(): String = DecimalFormat("#,##0.########").format(this)
