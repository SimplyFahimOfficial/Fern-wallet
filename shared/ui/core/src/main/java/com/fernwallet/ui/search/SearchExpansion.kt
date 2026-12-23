package com.fernwallet.ui.search

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import kotlin.math.roundToInt

/** A collapsed search is a circle this size: Android's minimum touch target. */
val SearchIconSize = 48.dp

/**
 * 0 while a search is just its icon, 1 once it is the full field. It starts collapsed and springs open (the
 * sheets' own spring) when the search appears, so the field grows out of its icon; [expanded] false closes it
 * again. With "Remove animations" it is open at once. Read it in layout or draw only: it changes every frame.
 */
@Composable
fun rememberSearchExpansion(expanded: Boolean = true): Animatable<Float, *> {
    // Starts open and is pulled back to the icon by the first effect: a screenshot or a preview, which never runs
    // effects, shows the field, while the app plays the expansion before the first frame is drawn.
    val progress = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(expanded) {
        if (first[0]) {
            first[0] = false
            if (expanded && !MotionPreferences.reduceMotion) progress.snapTo(0f)
        }
        progress.animateTo(if (expanded) 1f else 0f, FernMotion.Springs.surface())
    }
    return progress
}

/**
 * Sizes the field between [collapsed] wide and the width it is offered. The child is laid out at the animated
 * width, so the field's own content is clipped by it rather than reflowed.
 */
fun Modifier.searchWidth(progress: () -> Float, collapsed: Dp = SearchIconSize): Modifier =
    layout { measurable, constraints ->
        val full = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
        val start = collapsed.roundToPx().coerceAtMost(full)
        val width = (start + (full - start) * progress().coerceIn(0f, 1f)).roundToInt()
        val placeable = measurable.measure(
            Constraints(
                minWidth = width,
                maxWidth = width,
                minHeight = constraints.minHeight,
                maxHeight = constraints.maxHeight,
            )
        )
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }

/** Fades what sits next to the search icon in with the expansion, from [from] to 1 (drawn, never recomposed). */
fun Modifier.searchFade(progress: () -> Float, from: Float = 0.4f): Modifier = graphicsLayer {
    val p = ((progress() - from) / (1f - from)).coerceIn(0f, 1f)
    alpha = p
}
