package com.fernwallet.ui.glass

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get

/**
 * Keyboard and D-pad support for a lens control: it takes focus (Tab and the arrow keys move between items),
 * shows a ring while focused and runs [onActivate] on Enter, the D-pad centre or Space.
 *
 * Touch stays with the lens gestures of the container and a screen reader uses the semantics click, so none of
 * the three can fire the same selection twice: this adds no pointer handling and no click semantics of its own.
 * The ring is a pill (or a circle for a square item), like every lens.
 */
@Composable
fun Modifier.lensFocusable(enabled: Boolean = true, onActivate: () -> Unit): Modifier {
    val activate by rememberUpdatedState(onActivate)
    var focused by remember { mutableStateOf(false) }
    val ring = FernTheme.palette[ColorToken.Accent]
    return this
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { event ->
            if (!enabled || event.key !in ActivationKeys) {
                false
            } else {
                if (event.type == KeyEventType.KeyUp) activate()
                true
            }
        }
        .focusable(enabled)
        .drawWithContent {
            drawContent()
            if (focused) {
                val width = 2.dp.toPx()
                drawRoundRect(
                    color = ring,
                    topLeft = Offset(width / 2f, width / 2f),
                    size = Size(size.width - width, size.height - width),
                    cornerRadius = CornerRadius(size.minDimension / 2f),
                    style = Stroke(width),
                )
            }
        }
}

private val ActivationKeys = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)
