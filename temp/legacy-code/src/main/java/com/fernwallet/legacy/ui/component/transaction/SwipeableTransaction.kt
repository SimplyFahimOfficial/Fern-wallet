package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.appearance.expenseInk
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.ui.R
import com.fernwallet.ui.component.ignoreSwipesFromEdges
import com.fernwallet.wallet.ui.theme.components.FernIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

/**
 * Swipe right to edit, left to delete (undoable, so no confirmation). The coloured action is
 * revealed under the card as it moves, a tick marks the point where releasing commits, and both
 * actions are TalkBack custom actions for people who can't swipe.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
internal fun SwipeableTransaction(
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    topPadding: Dp = CardTopPadding,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val currentOnEdit by rememberUpdatedState(onEdit)
    val currentOnDelete by rememberUpdatedState(onDelete)

    // True from the moment a delete is asked for until the row is gone (it leaves the list, and this composition with
    // it) or the settle time below ran out. A second request in between (a quick second swipe, a screen reader's
    // action) must not delete again.
    var deleting by remember { mutableStateOf(false) }
    fun requestDelete(): Boolean {
        if (deleting) return false
        deleting = true
        currentOnDelete()
        return true
    }

    // Not `rememberSwipeToDismissBoxState`: that one is `rememberSaveable`, and a lazy list keeps the saved state of a
    // row that left it, keyed by the transaction id. Undo brings the same id back, so the card came back in the saved
    // "swiped away" position: off screen, behind the red delete background, a black gap where the card was. This
    // state belongs to the composition: a row that is removed and restored starts at rest, in its place.
    val state = remember(density) {
        SwipeToDismissBoxState(
            initialValue = SwipeToDismissBoxValue.Settled,
            density = density,
            confirmValueChange = { value ->
                when (value) {
                    // Editing opens a screen: the card springs back behind it.
                    SwipeToDismissBoxValue.StartToEnd -> {
                        currentOnEdit()
                        false
                    }

                    // The card leaves the screen; false if a delete is already under way.
                    SwipeToDismissBoxValue.EndToStart -> requestDelete()

                    SwipeToDismissBoxValue.Settled -> true
                }
            },
            positionalThreshold = threshold,
        )
    }
    // Still here after the settle time: the row was not removed (the delete failed, or was refused). Bring the card
    // back instead of leaving an empty gap, and allow another try.
    LaunchedEffect(deleting) {
        if (!deleting) return@LaunchedEffect
        delay(DeleteSettleMillis)
        // Reset first, and only then clear the flag: it is this effect's key, so clearing it first cancels the effect
        // in the middle of the card's way back and leaves the card half off screen.
        if (state.currentValue != SwipeToDismissBoxValue.Settled) state.reset()
        deleting = false
    }
    LaunchedEffect(state) {
        snapshotFlow { state.targetValue }.drop(1).collect { target ->
            if (target != SwipeToDismissBoxValue.Settled) FernHaptics.tick(view)
        }
    }

    val editLabel = stringResource(R.string.edit)
    val deleteLabel = stringResource(R.string.delete)
    // The strips where the system's own back gesture starts: a swipe from there is not a row swipe (INT-05).
    val gestureInsets = WindowInsets.systemGestures
    val direction = LocalLayoutDirection.current
    SwipeToDismissBox(
        modifier = Modifier.testTag("swipeable_transaction").ignoreSwipesFromEdges(
            startPx = { gestureInsets.getLeft(density, direction) },
            endPx = { gestureInsets.getRight(density, direction) },
        ).semantics {
            customActions = listOf(
                CustomAccessibilityAction(editLabel) {
                    onEdit()
                    true
                },
                CustomAccessibilityAction(deleteLabel) {
                    requestDelete()
                },
            )
        },
        state = state,
        backgroundContent = {
            val editing = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val deleting = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            if (editing || deleting) {
                val color = FernTheme.palette.let { it[if (editing) ColorToken.Accent else it.expenseInk()] }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Same insets as the card, so the colour shows only where the card was.
                        .padding(horizontal = 16.dp)
                        .padding(top = topPadding)
                        .graphicsLayer { alpha = (state.progress * RevealSpeed).coerceIn(0f, 1f) }
                        .clip(UI.shapes.r4)
                        .background(color, UI.shapes.r4)
                        .padding(horizontal = 24.dp),
                    contentAlignment = if (editing) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    FernIcon(
                        icon = if (editing) R.drawable.ic_edit else R.drawable.ic_delete,
                        tint = color.contentColor(),
                    )
                }
            }
        },
    ) {
        content()
    }
}

/** The gap above a transaction card; the swipe reveal has to match it. */
internal val CardTopPadding: Dp = 10.dp

// How long a swiped-away card waits for its row to leave the list before it comes back (the delete failed).
// A delete that works removes the row in a frame or two.
const val DeleteSettleMillis = 900L

// The colour is fully in by a third of the way, well before the commit point.
private const val RevealSpeed = 3f
