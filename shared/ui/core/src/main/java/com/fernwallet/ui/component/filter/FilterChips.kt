@file:Suppress("DataClassDefaultValues")

package com.fernwallet.ui.component.filter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fernwallet.ui.R

/**
 * One chip of a filter row (NEW-04). [label] is the dimension ("Account") while nothing is chosen and the
 * summary ("Cash, Card") once something is; [onClear] is set only for a chip that holds a value.
 */
data class FilterChipItem(
    val key: String,
    val label: String,
    val active: Boolean,
    val onClick: () -> Unit,
    val onClear: (() -> Unit)? = null,
)

/**
 * The chips of Search and Reports: one scrolling row, a chip each filter dimension. An active chip is
 * selected and has a clear cross; TalkBack also gets "Clear" as an action on the chip, so no 24 dp icon is
 * the only way to remove a filter. Colours and shapes come from the Material theme (so the user's palette).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterChipsRow(
    chips: List<FilterChipItem>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(chips, key = { it.key }) { chip ->
            val clearLabel = stringResource(R.string.filter_clear_chip, chip.label)
            FilterChip(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics {
                        chip.onClear?.let { clear ->
                            customActions = listOf(
                                CustomAccessibilityAction(clearLabel) {
                                    clear()
                                    true
                                }
                            )
                        }
                    },
                selected = chip.active,
                onClick = chip.onClick,
                label = { Text(chip.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = chip.onClear?.let { clear ->
                    {
                        Icon(
                            modifier = Modifier
                                .padding(start = 2.dp)
                                .clickable(onClickLabel = clearLabel, role = Role.Button, onClick = clear),
                            painter = painterResource(R.drawable.ic_outline_clear_24),
                            contentDescription = null, // the chip's own "Clear" action speaks for it
                        )
                    }
                },
            )
        }
    }
}
