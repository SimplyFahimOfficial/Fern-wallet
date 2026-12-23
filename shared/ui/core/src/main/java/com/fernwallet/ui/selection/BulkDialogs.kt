package com.fernwallet.ui.selection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.ui.R
import com.fernwallet.ui.component.filter.ChoiceOption
import java.util.UUID

enum class BulkDialog { Category, Account, Tags }

/** The pickers of the selection bar's actions (NEW-06). Choosing is the confirmation; Undo is the way back. */
@Composable
fun BulkDialogs(
    dialog: BulkDialog?,
    categories: List<ChoiceOption>,
    accounts: List<ChoiceOption>,
    tags: List<ChoiceOption>,
    onDismiss: () -> Unit,
    onChange: (BulkChange) -> Unit,
) {
    when (dialog) {
        null -> Unit
        BulkDialog.Category -> PickOne(
            title = stringResource(R.string.selection_pick_category),
            options = listOf(ChoiceOption(NoCategory, stringResource(R.string.selection_no_category))) + categories,
            hint = stringResource(R.string.selection_category_hint),
            onDismiss = onDismiss,
        ) { key -> onChange(BulkChange.SetCategory(key.takeIf { it != NoCategory }?.let(UUID::fromString))) }

        BulkDialog.Account -> PickOne(
            title = stringResource(R.string.selection_pick_account),
            options = accounts,
            hint = stringResource(R.string.selection_account_hint),
            onDismiss = onDismiss,
        ) { key -> onChange(BulkChange.MoveToAccount(UUID.fromString(key))) }

        BulkDialog.Tags -> TagsDialog(tags, onDismiss) { add, remove ->
            onChange(BulkChange.ChangeTags(add.map(UUID::fromString).toSet(), remove.map(UUID::fromString).toSet()))
        }
    }
}

private const val NoCategory = ""

@Composable
private fun PickOne(
    title: String,
    options: List<ChoiceOption>,
    hint: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    FernAlertDialog(
        onDismissRequest = onDismiss,
        // A lazy list bounds its own height and cannot sit inside a scrolling body.
        scrollBody = false,
        title = { Text(title) },
        text = {
            Column {
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(options, key = { it.key }) { option ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            onClick = { close { onPick(option.key) } }
                        ) {
                            Text(modifier = Modifier.fillMaxWidth(), text = option.label)
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** Tags to add and tags to remove, in one place; a tag can't be both. */
@Composable
private fun TagsDialog(tags: List<ChoiceOption>, onDismiss: () -> Unit, onConfirm: (Set<String>, Set<String>) -> Unit) {
    var add by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var remove by rememberSaveable { mutableStateOf(emptyList<String>()) }
    FernAlertDialog(
        onDismissRequest = onDismiss,
        // A lazy list bounds its own height and cannot sit inside a scrolling body.
        scrollBody = false,
        title = { Text(stringResource(R.string.selection_tags)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                item(key = "add") { Header(stringResource(R.string.selection_tags_add)) }
                items(tags, key = { "a" + it.key }) { tag ->
                    Option(tag.label, tag.key in add) { on ->
                        add = if (on) add + tag.key else add - tag.key
                        if (on) remove = remove - tag.key
                    }
                }
                item(key = "remove") { Header(stringResource(R.string.selection_tags_remove)) }
                items(tags, key = { "r" + it.key }) { tag ->
                    Option(tag.label, tag.key in remove) { on ->
                        remove = if (on) remove + tag.key else remove - tag.key
                        if (on) add = add - tag.key
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = add.isNotEmpty() || remove.isNotEmpty(),
                onClick = { close { onConfirm(add.toSet(), remove.toSet()) } }
            ) {
                Text(stringResource(R.string.filter_apply))
            }
        },
    )
}

@Composable
private fun Header(text: String) {
    Text(
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp).semantics { heading() },
        text = text,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun Option(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(
            min = 48.dp
        ).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}
