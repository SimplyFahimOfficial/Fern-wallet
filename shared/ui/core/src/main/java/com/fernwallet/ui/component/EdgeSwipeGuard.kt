package com.fernwallet.ui.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.math.max

/**
 * A sideways drag that starts in the strip the system keeps for its own back gesture is not a row swipe (INT-05):
 * its movement is consumed before the row sees it, so the system gesture is not competing with swipe-to-edit or
 * delete. Taps are untouched, and so is anything that is not mainly sideways: the direction is decided once, when
 * the touch first moves further than the touch slop, by which axis moved more. A vertical or diagonal drag that
 * starts there is a scroll and goes on to the list as if this modifier were not here.
 *
 * [startPx] and [endPx] are the widths of the strips at the left and right edge in pixels (the system gesture
 * insets in the app), read when a touch begins.
 */
fun Modifier.ignoreSwipesFromEdges(startPx: () -> Int, endPx: () -> Int): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val inEdge = down.position.x < startPx() || down.position.x > size.width - endPx()
        if (!inEdge) return@awaitEachGesture
        var sideways: Boolean? = null
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (sideways == null) {
                val dx = abs(change.position.x - down.position.x)
                val dy = abs(change.position.y - down.position.y)
                if (max(dx, dy) > viewConfiguration.touchSlop) sideways = dx > dy
            }
            if (sideways == true) change.consume()
        } while (event.changes.any { it.pressed })
    }
}
