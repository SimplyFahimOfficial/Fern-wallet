package com.ivy.ui.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/**
 * A drag that starts in the strip the system keeps for its own back gesture is not a row swipe (INT-05): while
 * such a touch moves sideways, its movement is consumed before the row sees it, so the system gesture is not
 * competing with swipe-to-edit or delete. Taps and vertical scrolling that begin there are untouched.
 *
 * [startPx] and [endPx] are the widths of the strips at the left and right edge in pixels (the system gesture
 * insets in the app), read when a touch begins.
 */
fun Modifier.ignoreSwipesFromEdges(startPx: () -> Int, endPx: () -> Int): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val inEdge = down.position.x < startPx() || down.position.x > size.width - endPx()
        if (!inEdge) return@awaitEachGesture
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { change ->
                if (abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) change.consume()
            }
        } while (event.changes.any { it.pressed })
    }
}
