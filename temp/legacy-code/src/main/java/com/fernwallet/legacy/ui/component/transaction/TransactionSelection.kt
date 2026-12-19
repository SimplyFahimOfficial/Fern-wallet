package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.R
import java.util.UUID

/**
 * What a list needs to offer selection (INT-08): the selected ids and the one toggle. Long-press starts a selection,
 * and while there is one a tap toggles instead of opening the transaction. Only transactions that happened can be
 * selected; planned ones keep their Pay and Skip.
 */
@Immutable
class TransactionSelection(val selectedIds: Set<UUID>, val onToggle: (Transaction) -> Unit) {
    val active: Boolean get() = selectedIds.isNotEmpty()

    fun rowFor(transaction: Transaction): RowSelection? =
        if (transaction.dateTime == null) {
            null
        } else {
            RowSelection(active, transaction.id in selectedIds) {
            onToggle(transaction)
        }
        }
}

/** One row's view of [TransactionSelection]. */
@Immutable
class RowSelection(val active: Boolean, val selected: Boolean, val onToggle: () -> Unit)

/**
 * A row that opens on tap, starts or extends a selection on long-press, and in a selection toggles on tap. It says
 * "selected" to a screen reader and offers selecting as the long-click action.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.selectableRow(selection: RowSelection?, labels: SelectionLabels, onOpen: () -> Unit): Modifier {
    val (selectLabel, selectedLabel, notSelectedLabel) = labels
    return this
        .combinedClickable(
            onClick = if (selection?.active == true) selection.onToggle else onOpen,
            onLongClick = selection?.onToggle,
            onLongClickLabel = selectLabel,
            role = if (selection?.active == true) Role.Checkbox else null,
        )
        .then(
            if (selection?.active == true) {
                Modifier.semantics {
                    this.selected = selection.selected
                    stateDescription = if (selection.selected) selectedLabel else notSelectedLabel
                }
            } else {
                Modifier
            }
        )
}

/** What a screen reader says about a row in a selection; a row reads them with `stringResource` as it is drawn. */
@Immutable
data class SelectionLabels(val select: String, val selected: String, val notSelected: String)

/** The tick on a selected row, and an empty ring on the others while a selection is going on. */
@Composable
internal fun SelectionBadge(selection: RowSelection, modifier: Modifier = Modifier) {
    if (!selection.active) return
    val accent = FernTheme.palette[ColorToken.Accent]
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (selection.selected) accent else Color.Transparent, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (selection.selected) R.drawable.ic_check else R.drawable.ic_checkbox_unchecked
            ),
            contentDescription = null, // the row's own selected state is what is read
            tint = if (selection.selected) accent.contentColor() else FernTheme.palette[ColorToken.TextSecondary],
            modifier = Modifier.size(if (selection.selected) 14.dp else 20.dp),
        )
    }
}

/** A selected row's tint; [accent] is the theme's accent colour. */
internal fun selectedTint(selection: RowSelection?, accent: Color): Color =
    if (selection?.selected == true) accent.copy(alpha = 0.16f) else Color.Transparent
