package com.fernwallet.ui.component.filter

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
import androidx.compose.foundation.text.KeyboardOptions
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fernwallet.ui.R
import java.math.BigDecimal

/** One row of [MultiChoiceDialog]; [key] identifies it for the caller. */
data class ChoiceOption(val key: String, val label: String)

/**
 * Pick any number of [options]. Nothing changes until the user confirms; an empty selection means "no
 * restriction". Every row is one toggleable target (checkbox and label), so TalkBack reads "label, checked".
 */
@Composable
fun MultiChoiceDialog(
    title: String,
    options: List<ChoiceOption>,
    selected: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var chosen by rememberSaveable { mutableStateOf(selected.toList()) }
    FernAlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        // A lazy list bounds its own height and cannot sit inside a scrolling body.
        scrollBody = false,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(options, key = { it.key }) { option ->
                    val checked = option.key in chosen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = { chosen = if (it) chosen + option.key else chosen - option.key },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text(option.label)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { chosen = emptyList() }) { Text(stringResource(R.string.clear_all)) }
        },
        confirmButton = {
            TextButton(onClick = { close { onConfirm(chosen.toSet()) } }) {
                Text(stringResource(R.string.filter_apply))
            }
        },
    )
}

/** What [AmountRangeDialog] can return: both bounds optional, [min] never above [max]. */
data class AmountBounds(val min: BigDecimal?, val max: BigDecimal?)

/**
 * A range of amounts, in [currency]. The same value in both fields is an exact amount. A comma is a
 * decimal separator here, as in every amount field of the app.
 */
@Composable
fun AmountRangeDialog(
    currency: String,
    initial: AmountBounds,
    onDismiss: () -> Unit,
    onConfirm: (AmountBounds) -> Unit,
    modifier: Modifier = Modifier,
) {
    var minText by rememberSaveable { mutableStateOf(initial.min?.toPlainString().orEmpty()) }
    var maxText by rememberSaveable { mutableStateOf(initial.max?.toPlainString().orEmpty()) }
    val min = parseDecimal(minText)
    val max = parseDecimal(maxText)
    val malformed = (minText.isNotBlank() && min == null) || (maxText.isNotBlank() && max == null)
    val inverted = min != null && max != null && min > max
    val error = when {
        malformed -> stringResource(R.string.filter_amount_invalid)
        inverted -> stringResource(R.string.filter_amount_inverted)
        else -> null
    }
    FernAlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_chip_amount)) },
        text = {
            Column {
                Text(stringResource(R.string.filter_amount_hint, currency))
                AmountField(stringResource(R.string.filter_amount_from), minText, error != null) { minText = it }
                AmountField(stringResource(R.string.filter_amount_to), maxText, error != null) { maxText = it }
                error?.let { Text(it, color = FernTheme.palette.smallText(ColorToken.Overdue)) }
            }
        },
        dismissButton = {
            TextButton(onClick = { close { onConfirm(AmountBounds(null, null)) } }) {
                Text(stringResource(R.string.clear))
            }
        },
        confirmButton = {
            TextButton(enabled = error == null, onClick = { close { onConfirm(AmountBounds(min, max)) } }) {
                Text(stringResource(R.string.filter_apply))
            }
        },
    )
}

@Composable
private fun AmountField(label: String, value: String, isError: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** An amount typed by the user: digits with a point or a comma, nothing else. */
fun parseDecimal(text: String): BigDecimal? =
    text.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
