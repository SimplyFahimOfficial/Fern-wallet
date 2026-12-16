package com.ivy.legacy.ui.component.transaction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ivy.data.model.Category
import com.ivy.data.model.Tag
import com.ivy.domain.bulk.BulkChange
import com.ivy.domain.bulk.SelectionTotal
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.utils.format
import com.ivy.navigation.StepBackHandler
import com.ivy.ui.R
import com.ivy.ui.component.filter.ChoiceOption
import com.ivy.ui.selection.BulkDialog
import com.ivy.ui.selection.BulkDialogs
import com.ivy.ui.selection.SelectionBar

/** Above the list, the filter and every modal of the screens that offer selection. */
const val SelectionBarZIndex: Float = 300f

/**
 * The selection bar of a transaction list with its pickers, and system back leaving the selection (INT-08). Put it
 * over the list while [count] is above zero; the screen's ViewModel does the rest through [onChange].
 */
@Composable
fun TransactionSelectionUi(
    count: Int,
    total: SelectionTotal?,
    busy: Boolean,
    categories: List<Category>,
    accounts: List<Account>,
    tags: List<Tag>,
    onClear: () -> Unit,
    onChange: (BulkChange) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (count == 0) return
    var dialog by remember { mutableStateOf<BulkDialog?>(null) }
    StepBackHandler(enabled = true, onBack = onClear)
    val totalText = total?.let {
        stringResource(R.string.selection_total_net, "${it.net.toDouble().format(it.currency)} ${it.currency}")
    }
    val notes = buildList {
        total?.leftOut?.takeIf { it.isNotEmpty() }
            ?.let { add(stringResource(R.string.selection_total_left_out, it.joinToString())) }
        total?.transfers?.takeIf { it > 0 }?.let { add(stringResource(R.string.selection_transfers, it)) }
    }
    SelectionBar(
        modifier = modifier,
        count = count,
        total = totalText,
        notes = notes,
        busy = busy,
        onClear = onClear,
        onCategory = { dialog = BulkDialog.Category },
        onAccount = { dialog = BulkDialog.Account },
        onTags = { dialog = BulkDialog.Tags },
        onDelete = { onChange(BulkChange.Delete) },
    )
    BulkDialogs(
        dialog = dialog,
        categories = categories.map { ChoiceOption(it.id.value.toString(), it.name.value) },
        accounts = accounts.map { ChoiceOption(it.id.toString(), it.name) },
        tags = tags.map { ChoiceOption(it.id.value.toString(), it.name.value) },
        onDismiss = { dialog = null },
        onChange = {
            dialog = null
            onChange(it)
        },
    )
}
