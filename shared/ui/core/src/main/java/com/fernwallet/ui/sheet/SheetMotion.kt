package com.fernwallet.ui.sheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.fernwallet.design.system.motion.FernMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

/**
 * Position of a bottom sheet, shared by [FernSheet] and the legacy `FernModal` so both drag, settle and
 * dismiss the same way.
 *
 * [progress] (0 hidden, 1 shown) opens and closes the sheet, [dragPx] is how far the user pulled it down and
 * [back] (0..1) is a predictive-back gesture in flight. All three are read only in layout and draw lambdas, so
 * moving the sheet never recomposes it. Every animation starts from the value on screen, so a sheet
 * reopened mid-close, or grabbed mid-settle, never jumps.
 */
@Stable
class SheetMotion(initiallyVisible: Boolean, private val scope: CoroutineScope) {
    val progress = Animatable(if (initiallyVisible) 1f else 0f)
    val back = Animatable(0f)
    var dragPx by mutableFloatStateOf(0f)
        private set
    var sheetHeightPx by mutableIntStateOf(0)

    // Height reserved at the sheet's bottom for a row that floats above it (the legacy modal's actions).
    var actionsRowHeightPx by mutableIntStateOf(0)
    var dismissDistancePx = 0f
    var isVisible: () -> Boolean = { initiallyVisible }

    /**
     * The user committed to closing (flick, pull past the threshold, back, scrim tap); never a cancelled gesture.
     * The owner answers by calling [animateVisibility] with false (or by hiding the sheet): that is the only
     * animation of the exit. A release only hands the sheet over, so two animations never fight for [progress].
     */
    var onDismiss: () -> Unit = {}
    private var settleJob: Job? = null

    // The finger's speed at release, spent by the exit that follows so the sheet keeps moving the way it was thrown.
    private var exitVelocity = 0f

    fun offsetPx(height: Int): Float = height * (1f - progress.value) + dragPx

    /** Scrim opacity (0..1): fades with the sheet leaving, the drag and a back gesture, so it never lags the sheet. */
    fun scrimAlpha(): Float {
        val height = sheetHeightPx
        val dragFraction = if (height > 0) (dragPx / height).coerceIn(0f, 1f) else 0f
        return progress.value.coerceIn(0f, 1f) * (1f - dragFraction) * (1f - BackScrimFade * back.value)
    }

    /** Shrink of the whole sheet under a back gesture, around its bottom centre. */
    fun backScale(): Float = 1f - BackShrink * back.value

    suspend fun animateVisibility(visible: Boolean) {
        if (visible) {
            if (dragPx != 0f) scope.launch { settleDrag(target = 0f, velocity = 0f) }
            // Brought back after a dismissal that was refused: also out of the shrink the back gesture left.
            if (back.value != 0f) scope.launch { back.animateTo(0f, FernMotion.Springs.surface()) }
            progress.animateTo(1f, FernMotion.Springs.surface(), initialVelocity = progress.velocity)
        } else {
            val velocity = if (exitVelocity != 0f) exitVelocity else progress.velocity
            exitVelocity = 0f
            progress.animateTo(0f, FernMotion.Springs.surface(), initialVelocity = velocity)
            settleJob?.cancel()
            dragPx = 0f
            // Gone: a later reopening starts at its full size.
            back.snapTo(0f)
        }
    }

    // Direct drag of the sheet's own surface (the grabber, content that does not scroll): see [sheetDrag].
    fun startDrag(): Unit = grab()

    /** Only pulls down: pushing back up lifts the sheet to rest and no further. */
    fun dragBy(delta: Float) {
        if (isVisible()) dragPx = max(0f, dragPx + delta)
    }

    fun endDrag(velocity: Float): Unit = release(velocity)

    /** A cancelled drag (the system or another handler took the gesture) never dismisses: the sheet settles back. */
    fun cancelDrag() {
        settleJob = scope.launch { settleDrag(target = 0f, velocity = 0f) }
    }

    /**
     * Follows a predictive-back gesture ([fraction] is 0 at rest). Every new value takes over from where the sheet
     * is, so a swipe that starts while the sheet is still springing back grabs it without a jump. A cancelled gesture
     * (fraction back to 0 with the sheet still wanted) springs it back; a committed one leaves the sheet shrunk and
     * lets the dismissal carry on from there, instead of growing it back as it goes.
     */
    suspend fun followBack(fraction: () -> Float) {
        snapshotFlow(fraction).collectLatest { value ->
            if (value > 0f) {
                back.snapTo(value.coerceIn(0f, 1f))
            } else {
                // The owner learns of a commit by the next frame: only then is "still shown" a cancelled gesture.
                withFrameNanos { }
                withFrameNanos { }
                if (isVisible()) back.animateTo(0f, FernMotion.Springs.surface())
            }
        }
    }

    private fun grab() {
        settleJob?.cancel()
        settleJob = null
    }

    private suspend fun settleDrag(target: Float, velocity: Float) {
        animate(
            initialValue = dragPx,
            targetValue = target,
            initialVelocity = velocity,
            animationSpec = FernMotion.Springs.surface(),
        ) { value, _ -> dragPx = value }
    }

    private fun release(velocity: Float) {
        val height = sheetHeightPx.toFloat()
        val dismiss = shouldDismiss(dragPx, velocity, height, dismissDistancePx)
        settleJob = scope.launch {
            if (dismiss) {
                // Hand the drag over to the owner's exit, from where the finger left the sheet.
                progress.snapTo((1f - dragPx / height).coerceIn(0f, 1f))
                dragPx = 0f
                exitVelocity = -velocity / height
                onDismiss()
                // Still showing a couple of frames later: the owner kept the sheet (e.g. it can't be dismissed now).
                withFrameNanos { }
                withFrameNanos { }
                if (isVisible()) {
                    exitVelocity = 0f
                    progress.animateTo(1f, FernMotion.Springs.surface())
                }
            } else {
                settleDrag(target = 0f, velocity = velocity)
            }
        }
    }

    val dragConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // Pushing back up first lifts the pulled-down sheet, then scrolls the content.
            if (source != NestedScrollSource.UserInput || available.y >= 0f || dragPx <= 0f) {
                return Offset.Zero
            }
            grab()
            val consumed = max(available.y, -dragPx)
            dragPx += consumed
            return Offset(0f, consumed)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Content is at its top and the finger keeps pulling down: the sheet follows 1:1.
            if (source != NestedScrollSource.UserInput || available.y <= 0f || !isVisible()) {
                return Offset.Zero
            }
            grab()
            dragPx += available.y
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (dragPx <= 0f) return Velocity.Zero
            release(available.y)
            return available
        }
    }

    companion object {
        private const val BackShrink = 0.1f
        private const val BackScrimFade = 0.5f

        /**
         * Whether letting go dismisses: the flick's projected landing point decides, so a short fast flick
         * counts and a slow pull past the threshold does too. A flick upwards never dismisses.
         */
        fun shouldDismiss(dragPx: Float, velocity: Float, heightPx: Float, dismissDistancePx: Float): Boolean {
            val projected = dragPx + FernMotion.projectedDistance(velocity)
            return heightPx > 0f && velocity >= 0f && projected > min(dismissDistancePx, heightPx / 2f)
        }
    }
}

/**
 * Drags the sheet with a finger that lands on its own surface (the grabber, a header, content that cannot scroll).
 * Content that scrolls takes the gesture first and passes what it cannot use to [SheetMotion.dragConnection]. A
 * cancelled gesture settles the sheet back instead of releasing it, which `draggable` cannot tell apart from a
 * stop at zero velocity, and a pause before the lift leaves no speed to project from.
 */
fun Modifier.sheetDrag(motion: SheetMotion, enabled: Boolean = true): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(motion) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // The surface moves with the finger, so its own coordinates barely change during a flick: speed is
                // measured on the summed drag deltas, which are the finger's travel.
                val tracker = VelocityTracker()
                var travelled = 0f
                tracker.addPosition(down.uptimeMillis, Offset.Zero)
                val dragging = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    change.consume()
                    motion.startDrag()
                    travelled += overSlop
                    tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
                    motion.dragBy(overSlop)
                } ?: return@awaitEachGesture
                val lifted = verticalDrag(dragging.id) { change ->
                    val delta = change.positionChange().y
                    travelled += delta
                    tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
                    motion.dragBy(delta)
                    change.consume()
                }
                if (lifted) {
                    // The lift is a sample too: a pause before it must decay the speed to nothing.
                    currentEvent.changes.firstOrNull { it.id == dragging.id }
                        ?.let { tracker.addPosition(it.uptimeMillis, Offset(0f, travelled)) }
                    motion.endDrag(tracker.calculateVelocity().y)
                } else {
                    motion.cancelDrag()
                }
            }
        }
    }
