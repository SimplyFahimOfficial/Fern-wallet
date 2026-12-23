package com.fernwallet.ui.glass

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp

/** The floating bar and the + above it, in one place so the screens under them leave exactly the room they take. */
object FloatingBarMetrics {
    val BarHeight = 64.dp
    val BottomMargin = 16.dp
    val FabSize = 56.dp

    /** How far the + stands above the capsule's top edge. */
    val FabRaise = 4.dp

    private val Breathing = 12.dp

    /**
     * What a scrolling list keeps free at its end (above the system navigation bar): the margin, the capsule, the
     * part of the + that stands above it and some air, so the last row can always be scrolled clear of both.
     */
    val ContentClearance = BottomMargin + BarHeight + FabSize / 2 + FabRaise + Breathing
}

/** Scroll distance (px) below which a nudge changes nothing. */
private const val BarsToggleDeltaPx = 4f

/**
 * Whether the bar should be shown after a scroll step, or null to leave it as it is: back at the top or any scroll
 * towards the top shows it, reading down hides it. [consumedY] is the distance the list really moved (positive:
 * the content moved down, towards the top).
 */
internal fun barsVisibleAfterScroll(atTop: Boolean, consumedY: Float): Boolean? = when {
    atTop || consumedY > BarsToggleDeltaPx -> true
    consumedY < -BarsToggleDeltaPx -> false
    else -> null
}

/**
 * The one rule for the floating bar and the + on a scrolling tab (Home and Accounts): hidden while the list is read
 * downwards, back on any scroll up and at the top.
 *
 * A tab that is kept composed under the other one ([active] false) reports nothing about the bar, so it can never
 * override the tab on screen, whatever its list does in the background (restoring a scroll position, new data).
 * [onAtTopChange] is told only when the list enters or leaves its very top ("not an item edge at the top"), whether
 * or not the tab is active: Home collapses and expands its header from it.
 */
@Composable
fun Modifier.hideBarsOnScroll(
    listState: LazyListState,
    active: Boolean,
    onBarsVisibleChange: (Boolean) -> Unit,
    onAtTopChange: (Boolean) -> Unit = {},
): Modifier {
    val isActive by rememberUpdatedState(active)
    val currentVisible by rememberUpdatedState(onBarsVisibleChange)
    val currentAtTop by rememberUpdatedState(onAtTopChange)
    val connection = remember(listState) {
        object : NestedScrollConnection {
            private var lastAtTop: Boolean? = null

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Called for every scroll delta (several per frame while flinging): only report changes.
                val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                if (atTop != lastAtTop) {
                    lastAtTop = atTop
                    currentAtTop(atTop)
                }
                if (isActive) barsVisibleAfterScroll(atTop, consumed.y)?.let(currentVisible)
                return Offset.Zero
            }
        }
    }
    return nestedScroll(connection)
}
