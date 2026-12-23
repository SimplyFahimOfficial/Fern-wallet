package com.fernwallet.ui.sheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.fernwallet.design.system.motion.FernMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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

    /** The user committed to closing (flick, pull past the threshold, back, scrim tap); never a cancelled gesture. */
    var onDismiss: () -> Unit = {}
    private var settleJob: Job? = null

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
            progress.animateTo(1f, FernMotion.Springs.surface(), initialVelocity = progress.velocity)
        } else {
            progress.animateTo(0f, FernMotion.Springs.surface(), initialVelocity = progress.velocity)
            settleJob?.cancel()
            dragPx = 0f
        }
    }

    /**
     * Follows a predictive-back gesture ([fraction] is 0 at rest). A cancelled gesture (fraction back to 0)
     * springs the sheet back; a committed one lets the dismissal take over from where the finger left it.
     */
    suspend fun followBack(fraction: () -> Float) {
        snapshotFlow(fraction).collect { value ->
            if (value > 0f) {
                back.snapTo(value.coerceIn(0f, 1f))
            } else {
                back.animateTo(0f, FernMotion.Springs.surface())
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
                // Hand the drag over to the closing spring, keeping the finger's velocity.
                progress.snapTo((1f - dragPx / height).coerceIn(0f, 1f))
                dragPx = 0f
                onDismiss()
                progress.animateTo(0f, FernMotion.Springs.surface(), initialVelocity = -velocity / height)
                // The caller didn't hide the sheet (e.g. it can't be dismissed now): bring it back.
                if (isVisible()) progress.animateTo(1f, FernMotion.Springs.surface())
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
