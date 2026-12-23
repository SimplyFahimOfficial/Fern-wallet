package com.fernwallet.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Where one segment sits: its x on screen and its width, in pixels. Absolute, so right-to-left is no special case. */
data class LensSegment(val rootLeft: Float, val width: Float)

/**
 * The glass lens that sits under one of N side-by-side choices (the floating bar's tabs, a segmented control).
 * The lens position is a fractional segment index, so it needs no pixels and survives a font-size, rotation
 * or language change: the pixels are read from the measured [segments] when it is drawn.
 *
 * It follows a finger while dragged, stretches with its speed, swells while held, and lands on a choice with
 * the bouncy selection spring, which the next touch can interrupt from wherever the lens is.
 */
@Stable
class LensSelectionState(initialIndex: Int = 0) {
    internal val settled = Animatable(initialIndex.toFloat())
    internal val lift = Animatable(0f)

    // One entry per segment, null until that segment has reported its position: nothing is invented for a segment
    // that has not been measured, so the lens is simply not drawn (and a tap picks nothing) until all are known.
    internal var segments by mutableStateOf(emptyList<LensSegment?>())
    internal var containerLeft by mutableFloatStateOf(0f)
    internal var pressed by mutableStateOf(false)
    internal var dragging by mutableStateOf(false)
    internal var dragFraction by mutableFloatStateOf(initialIndex.toFloat())

    /** The mean segment width, kept when a segment reports so that moving the lens never has to compute it. */
    internal var averageWidth = 1f
        private set

    /** How far the lens is held, 0 to 1: it swells and its shadow deepens. */
    val held: Float get() = lift.value

    /** Fractional index of the lens right now: the finger while dragging, else the spring. */
    val fraction: Float get() = if (dragging) dragFraction else settled.value

    internal fun setSegment(index: Int, count: Int, segment: LensSegment) {
        val current = segments
        if (current.size == count && current[index] == segment) return
        val next = List(count) { if (it == index) segment else current.getOrNull(it) }
        segments = next
        var sum = 0f
        var measured = 0
        for (entry in next) {
            if (entry != null) {
                sum += entry.width
                measured++
            }
        }
        averageWidth = if (measured > 0 && sum > 0f) sum / measured else 1f
    }

    /** The segment under [x] (container coordinates), or the nearest measured one; -1 until any is measured. */
    internal fun indexAt(x: Float): Int {
        var best = -1
        var bestDistance = Float.MAX_VALUE
        segments.forEachIndexed { i, s ->
            if (s != null) {
                val left = s.rootLeft - containerLeft
                val distance = if (x in left..(left + s.width)) 0f else minOf(abs(x - left), abs(x - left - s.width))
                if (distance < bestDistance) {
                    best = i
                    bestDistance = distance
                }
            }
        }
        return best
    }

    /**
     * The lens in container coordinates, or null until every segment is measured. [inset] is the gap to the
     * track, in pixels. Stretch follows the lens speed along its travel; both stay off with "Remove animations".
     */
    fun rect(height: Float, inset: Float): Rect? {
        val s = segments
        if (!allMeasured(s)) return null
        val p = fraction
        val left: Float
        val width: Float
        if (s.size == 1) {
            left = s[0]!!.rootLeft
            width = s[0]!!.width
        } else {
            val i = floor(p).toInt().coerceIn(0, s.size - 2)
            val t = (p - i).coerceIn(-MaxEdgePull, 1f + MaxEdgePull)
            val a = s[i]!!
            val b = s[i + 1]!!
            left = a.rootLeft + (b.rootLeft - a.rootLeft) * t
            width = a.width + (b.width - a.width) * t
        }
        val held = lift.value.coerceIn(0f, 1f)
        val stretch = if (MotionPreferences.reduceMotion || dragging) {
            0f
        } else {
            FernMotion.velocityStretch(settled.velocity * averageWidth)
        }
        val w = (width - 2 * inset) * (1f + stretch) * (1f + HeldWidthGrow * held)
        val h = (height - 2 * inset) * (1f - StretchAcross * stretch) * (1f + HeldHeightGrow * held)
        val cx = left - containerLeft + width / 2f
        return Rect(cx - w / 2f, height / 2f - h / 2f, cx + w / 2f, height / 2f + h / 2f)
    }

    // A loop, not `all { }`: this runs every frame while the lens moves, and an iterator is garbage.
    private fun allMeasured(s: List<LensSegment?>): Boolean {
        var all = s.isNotEmpty()
        for (i in s.indices) {
            val entry = s[i]
            if (entry == null || entry.width <= 0f) all = false
        }
        return all
    }

    private companion object {
        const val MaxEdgePull = 0.35f
        const val StretchAcross = 0.7f
        const val HeldWidthGrow = 0.06f
        const val HeldHeightGrow = 0.14f
    }
}

@Composable
fun rememberLensSelectionState(initialIndex: Int): LensSelectionState = remember { LensSelectionState(initialIndex) }

/** Marks the node [LensSelectionState.rect] is relative to. Put it where the lens is drawn, before any padding. */
fun Modifier.lensTrack(state: LensSelectionState): Modifier =
    onGloballyPositioned { state.containerLeft = it.positionInRoot().x }

/** Marks segment [index] of [count] so the lens knows where it is. */
fun Modifier.lensSegment(state: LensSelectionState, index: Int, count: Int): Modifier =
    onGloballyPositioned { state.setSegment(index, count, LensSegment(it.positionInRoot().x, it.size.width.toFloat())) }

/**
 * Taps and drags on the whole track move the lens (the segments themselves carry only semantics, so TalkBack
 * and switch access select through their click action). A tap picks the segment under the finger; a drag
 * carries the lens and, on release, lands on the segment a flick would reach (see [FernMotion.projectedDistance]).
 * Controlled: [onSelect] must change [selected]; if it doesn't, the lens returns to [selected].
 */
@Composable
fun Modifier.lensSelectable(
    state: LensSelectionState,
    selected: Int,
    count: Int,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
): Modifier {
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    // Bumped on every release, so a rejected selection animates the lens back to where `selected` still is.
    var releases by remember { mutableIntStateOf(0) }
    var lastDetent by remember { mutableIntStateOf(selected) }

    LaunchedEffect(selected, releases) {
        if (!state.dragging) state.settled.animateTo(selected.toFloat(), FernMotion.Springs.selection())
    }
    val held = state.pressed || state.dragging
    LaunchedEffect(held) {
        val spec = if (held) FernMotion.Springs.press<Float>() else FernMotion.Springs.release()
        state.lift.animateTo(if (held) 1f else 0f, spec)
    }
    // Nothing to select (an empty list) or not interactive: inert, never a crash on the first drag.
    if (!enabled || count <= 0) return this

    var dragStartedAt by remember { mutableIntStateOf(selected) }
    val drag = rememberDraggableState { delta ->
        val step = (if (rtl) -delta else delta) / state.averageWidth
        state.dragFraction = (state.dragFraction + step).coerceIn(-EdgePull, count - 1 + EdgePull)
        val nearest = state.dragFraction.roundToInt().coerceIn(0, count - 1)
        if (nearest != lastDetent) {
            lastDetent = nearest
            FernHaptics.detent(view)
        }
    }
    return this
        .pointerInput(state, count) {
            detectTapGestures(
                onPress = {
                    state.pressed = true
                    tryAwaitRelease()
                    state.pressed = false
                },
                onTap = { offset ->
                    val index = state.indexAt(offset.x)
                    if (index >= 0 && index != currentSelected) {
                        FernHaptics.detent(view)
                        currentOnSelect(index)
                    }
                    releases++
                },
            )
        }
        .draggable(
            state = drag,
            orientation = Orientation.Horizontal,
            onDragStarted = {
                state.dragFraction = state.settled.value
                lastDetent = currentSelected
                dragStartedAt = currentSelected
                state.dragging = true
            },
            onDragStopped = { velocity ->
                val span = state.averageWidth
                val signed = if (rtl) -velocity else velocity
                val projected = state.dragFraction + FernMotion.projectedDistance(signed) / span
                // If the owner changed the selection while the finger was down, the drag is stale: it must not
                // overwrite the newer value, the lens goes to where the owner put it.
                val stale = currentSelected != dragStartedAt
                val target = if (stale) currentSelected else projected.roundToInt().coerceIn(0, count - 1)
                state.settled.snapTo(state.dragFraction)
                state.dragging = false
                if (!stale && target != currentSelected) currentOnSelect(target)
                releases++
                state.settled.animateTo(target.toFloat(), FernMotion.Springs.selection(), signed / span)
            },
        )
}

private const val EdgePull = 0.3f
