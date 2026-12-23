package com.fernwallet.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.fernwallet.design.system.motion.FernMotion
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance

/** Deformation of a pressed card: a hint, not a squeeze. */
const val CardPressedScale = 0.985f
const val CardSquash = 0.02f

private const val SheenAlpha = 0.16f
private const val SheenRadiusFraction = 0.7f

/**
 * A soft highlight under the finger while a card is pressed: it appears where the touch landed, fades in with the
 * press and out with the release. It is one radial gradient drawn over the card's own content, with no backdrop
 * capture and nothing running while the card is at rest. The gradient is built once per touch; the fade only
 * changes the alpha it is drawn with.
 */
@Composable
fun Modifier.touchSheen(interactionSource: InteractionSource, color: Color = Color.White): Modifier {
    val strength = remember { Animatable(0f) }
    val state = remember { SheenState() }
    LaunchedEffect(interactionSource) {
        // The latest press or release wins at once: a fade still running for the last one is cancelled, so a quick
        // tap or a cancelled press never leaves the highlight trailing the finger or queues fades behind it. Only
        // presses count: a hover or focus event arriving mid-fade must not cancel it and leave the sheen on.
        interactionSource.interactions.filterIsInstance<PressInteraction>().collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    state.center = interaction.pressPosition
                    state.brush = null
                    strength.animateTo(1f, FernMotion.Springs.press())
                }

                is PressInteraction.Release, is PressInteraction.Cancel ->
                    strength.animateTo(0f, FernMotion.Springs.surface())
            }
        }
    }
    return drawWithContent {
        drawContent()
        val alpha = strength.value
        if (alpha > 0f) {
            val brush = state.brush ?: Brush.radialGradient(
                colors = listOf(color, Color.Transparent),
                center = state.center,
                radius = size.maxDimension * SheenRadiusFraction,
            ).also { state.brush = it }
            drawRect(brush, alpha = alpha * SheenAlpha)
        }
    }
}

private class SheenState {
    var center: Offset = Offset.Zero
    var brush: Brush? = null
}

/** One entry of a [FernContextMenu]: an action the screen already offers elsewhere. */
class ContextAction(val label: String, val onClick: () -> Unit)

/**
 * The menu a long press on a card opens. It scales and fades in from its anchor (Material's own popup
 * transition), closes on a tap outside, back or a choice, and every entry is reachable with a keyboard.
 */
@Composable
fun FernContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    actions: List<ContextAction>,
    modifier: Modifier = Modifier,
) {
    // Nothing is composed for a card that was never long-pressed; once opened it stays, so its exit can play.
    var opened by remember { mutableStateOf(false) }
    if (expanded) SideEffect { opened = true }
    if (!expanded && !opened) return
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, modifier = modifier) {
        actions.forEach { action ->
            DropdownMenuItem(
                text = { Text(action.label) },
                onClick = {
                    onDismiss()
                    action.onClick()
                },
            )
        }
    }
}
