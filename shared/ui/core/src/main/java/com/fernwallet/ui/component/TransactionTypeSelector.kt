package com.fernwallet.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.fernwallet.base.model.TransactionType
import com.fernwallet.ui.R
import com.fernwallet.ui.glass.LensSegmentedControl

/** Income, Expense and (where the form supports it) Transfer, inline: the choice is one tap and nothing is lost. */
@Composable
fun TransactionTypeSelector(
    type: TransactionType,
    onSelect: (TransactionType) -> Unit,
    modifier: Modifier = Modifier,
    includeTransfer: Boolean = true,
) {
    val options = remember(includeTransfer) {
        if (includeTransfer) TransactionType.entries else listOf(TransactionType.INCOME, TransactionType.EXPENSE)
    }
    val labels = mapOf(
        TransactionType.INCOME to stringResource(R.string.income),
        TransactionType.EXPENSE to stringResource(R.string.expense),
        TransactionType.TRANSFER to stringResource(R.string.transfer),
    )
    LensSegmentedControl(
        options = options,
        selected = type,
        onSelect = { if (it != type) onSelect(it) },
        label = { labels.getValue(it) },
        modifier = modifier.testTag("transaction_type_selector"),
    )
}
