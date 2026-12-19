package com.fernwallet.wallet.ui.theme.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import com.fernwallet.design.system.motion.FernHaptics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.legacy.FernWalletComponentPreview
import com.fernwallet.legacy.utils.springBounce
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.Green

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun FernSwitch(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    // null: the switch only shows its state and takes no touches (a parent row is the control).
    onEnabledChange: ((checked: Boolean) -> Unit)?
) {
    val view = LocalView.current
    val color by animateColorAsState(
        targetValue = if (enabled) Green else Gray,
        animationSpec = springBounce()
    )

    Row(
        modifier = modifier
            .width(40.dp)
            .clip(UI.shapes.rFull)
            .border(2.dp, color, UI.shapes.rFull)
            // Announced as a switch with its on/off state (it was an unlabeled button).
            .then(
                if (onEnabledChange != null) {
                    Modifier.toggleable(value = enabled, role = Role.Switch) { checked ->
                        FernHaptics.toggle(view, on = checked)
                        onEnabledChange(checked)
                    }
                } else {
                    Modifier
                }
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val weightStart by animateFloatAsState(
            targetValue = if (enabled) 1f else 0f,
            animationSpec = springBounce()
        )

        Spacer(Modifier.width(4.dp))

        if (weightStart > 0) {
            Spacer(Modifier.weight(weightStart))
        }

        // Circle
        Spacer(
            modifier = Modifier
                .size(16.dp)
                .background(color, CircleShape)
        )

        val weightEnd = 1f - weightStart
        if (weightEnd > 0) {
            Spacer(Modifier.weight(weightEnd))
        }

        Spacer(Modifier.width(4.dp))
    }
}

@Preview
@Composable
private fun PreviewFernSwitch() {
    FernWalletComponentPreview {
        var enabled by remember {
            mutableStateOf(false)
        }

        FernSwitch(enabled = enabled) {
            enabled = it
        }
    }
}
