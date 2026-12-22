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
    internal var segments by mutableStateOf(emptyList<LensSegment>())
    internal var containerLeft by mutableFloatStateOf(0f)
    internal var pressed by mutableStateOf(false)
    internal var dragging by mutableStateOf(false)
    internal var dragFraction by mutableFloatStateOf(initialIndex.toFloat())

    /** How far the lens is held, 0 to 1: it swells and its shadow deepens. */
    val held: Float get() = lift.value

    /** Fractional index of the lens right now: the finger while dragging, else the spring. */
    val fraction: Float get() = if (dragging) dragFraction else settled.value

    internal fun setSegment(index: Int, count: Int, segment: LensSegment) {
        val current = segments
        if (current.size == count && current[index] == segment) return
        segments = List(count) { if (it == index) segment else current.getOrNull(it) ?: segment }
    }

    internal val averageWidth: Float get() = segments.map { it.width }.average().toFloat().takeIf { it > 0f } ?: 1f

    /** The segment under [x] (container coordinates), or the nearest one. */
    internal fun indexAt(x: Float): Int = segments.indices.minByOrNull {
        val s = segments[it]
        val left = s.rootLeft - containerLeft
        if (x in left..(left + s.width)) 0f else minOf(abs(x - left), abs(x - left - s.width)) + 1f
    } ?: 0

    /**
     * The lens in container coordinates, or null until every segment is measured. [inset] is the gap to the
     * track, in pixels. Stretch follows the lens speed along its travel; both stay off with "Remove animations".
     */
    fun rect(height: Float, inset: Float): Rect? {
        val s = segments
        if (s.isEmpty() || s.any { it.width <= 0f }) return null
        val p = fraction
        val left: Float
        val width: Float
        if (s.size == 1) {
            left = s[0].rootLeft
            width = s[0].width
        } else {
            val i = floor(p).toInt().coerceIn(0, s.size - 2)
            val t = (p - i).coerceIn(-MaxEdgePull, 1f + MaxEdgePull)
            left = s[i].rootLeft + (s[i + 1].rootLeft - s[i].rootLeft) * t
            width = s[i].width + (s[i + 1].width - s[i].width) * t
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
    if (!enabled) return this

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
                    if (index != currentSelected) {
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
                state.dragging = true
            },
            onDragStopped = { velocity ->
                val span = state.averageWidth
                val signed = if (rtl) -velocity else velocity
                val projected = state.dragFraction + FernMotion.projectedDistance(signed) / span
                val target = projected.roundToInt().coerceIn(0, count - 1)
                state.settled.snapTo(state.dragFraction)
                state.dragging = false
                if (target != currentSelected) currentOnSelect(target)
                releases++
                state.settled.animateTo(target.toFloat(), FernMotion.Springs.selection(), signed / span)
            },
        )
}

private const val EdgePull = 0.3f
