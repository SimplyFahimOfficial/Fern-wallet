package com.fernwallet.design.system.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How much a pressed control shrinks. Small enough to read as "pressed", not as "moving". */
const val PressedScale = 0.97f

/**
 * Shrinks the element while [interactionSource] reports a press and springs it back on release.
 *
 * Pass the same [InteractionSource] to `clickable`/`selectable`. The scale lives in a graphics
 * layer, so pressing only redraws the element: no recomposition, no relayout. A new press or
 * release re-targets the running spring from its current value and velocity, so rapid taps never
 * jump. Put it before `clip`/`background`/shadow so the whole control scales together.
 *
 * @param squash how much the pressed element also widens and flattens (0 = plain shrink, 0.06 = liquid): the
 * width grows and the height shrinks by that fraction of the press depth, so a floating glass control looks
 * pushed down, not just smaller. Ignored with "Remove animations" (see [MotionPreferences.reduceMotion]).
 * @param elevation resting shadow, lowered while pressed (the surface "goes down" under the
 * finger). 0 = no shadow. [shape] is the shadow's outline.
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = PressedScale,
    elevation: Dp = 0.dp,
    shape: Shape = RectangleShape,
    squash: Float = 0f,
): Modifier = this then PressScaleElement(interactionSource, pressedScale, elevation, shape, squash)

private data class PressScaleElement(
    val interactionSource: InteractionSource,
    val pressedScale: Float,
    val elevation: Dp,
    val shape: Shape,
    val squash: Float,
) : ModifierNodeElement<PressScaleNode>() {
    override fun create(): PressScaleNode = PressScaleNode(interactionSource, pressedScale, elevation, shape, squash)

    override fun update(node: PressScaleNode) {
        node.pressedScale = pressedScale
        node.elevation = elevation
        node.shape = shape
        node.squash = squash
        if (node.interactionSource != interactionSource) {
            node.interactionSource = interactionSource
            node.observe()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressScale"
        properties["pressedScale"] = pressedScale
        properties["elevation"] = elevation
    }
}

private class PressScaleNode(
    var interactionSource: InteractionSource,
    var pressedScale: Float,
    var elevation: Dp,
    var shape: Shape,
    var squash: Float,
) : Modifier.Node(), LayoutModifierNode {
    private val scale = Animatable(1f)
    private var observeJob: Job? = null

    override fun onAttach() {
        observe()
    }

    fun observe() {
        if (!isAttached) return
        observeJob?.cancel()
        observeJob = coroutineScope.launch {
            // A node reused by a lazy list may have been detached mid-press.
            scale.snapTo(1f)
            val presses = mutableListOf<PressInteraction.Press>()
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses += interaction
                    is PressInteraction.Release -> presses -= interaction.press
                    is PressInteraction.Cancel -> presses -= interaction.press
                }
                val pressed = presses.isNotEmpty()
                launch {
                    scale.animateTo(
                        targetValue = if (pressed) pressedScale else 1f,
                        animationSpec = if (pressed) FernMotion.Springs.press() else FernMotion.Springs.release(),
                    )
                }
            }
        }
    }

    override fun onDetach() {
        observeJob = null
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val value = scale.value
                // 0 at rest, 1 fully pressed; the spring's overshoot past rest never inverts the squash.
                val depth = if (pressedScale >= 1f) 0f else ((1f - value) / (1f - pressedScale)).coerceIn(0f, 1f)
                val squashAmount = if (MotionPreferences.reduceMotion) 0f else squash * depth
                scaleX = value * (1f + squashAmount)
                scaleY = value * (1f - squashAmount)
                if (elevation > 0.dp) {
                    shadowElevation = elevation.toPx() * (1f - PressedElevationDrop * depth)
                    this.shape = this@PressScaleNode.shape
                }
            }
        }
    }
}

// A pressed surface keeps a third of its shadow: lower, not gone.
private const val PressedElevationDrop = 2f / 3f
