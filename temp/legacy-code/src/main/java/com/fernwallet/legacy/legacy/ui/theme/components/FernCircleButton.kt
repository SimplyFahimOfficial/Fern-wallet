package com.fernwallet.wallet.ui.theme.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.legacy.FernWalletComponentPreview
import com.fernwallet.legacy.utils.drawColoredShadow
import com.fernwallet.design.utils.thenIf
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Gradient
import com.fernwallet.wallet.ui.theme.GradientFern
import com.fernwallet.wallet.ui.theme.GradientRed
import com.fernwallet.wallet.ui.theme.White
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import com.fernwallet.design.system.motion.pressScale

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun FernCircleButton(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    backgroundPadding: Dp = 0.dp,
    backgroundGradient: Gradient = GradientFern,
    horizontalGradient: Boolean = true,
    contentDescription: String? = null,
    tint: Color = White,
    enabled: Boolean = true,
    hasShadow: Boolean = true,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    FernIcon(
        modifier = modifier
            .pressScale(interactionSource)
            .thenIf(enabled && hasShadow) {
                drawColoredShadow(
                    color = backgroundGradient.startColor,
                    borderRadius = 0.dp,
                    shadowRadius = 16.dp,
                    offsetX = 0.dp,
                    offsetY = 8.dp
                )
            }
            .clip(UI.shapes.rFull)
            .background(
                brush = if (enabled) {
                    if (horizontalGradient) {
                        backgroundGradient.asHorizontalBrush()
                    } else {
                        backgroundGradient.asVerticalBrush()
                    }
                } else {
                    SolidColor(UI.colors.gray)
                },
                shape = UI.shapes.rFull
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(all = backgroundPadding),
        icon = icon,
        tint = tint,
        // What the button does (it used to announce every icon button as "circle button").
        contentDescription = contentDescription
    )
}

@Preview
@Composable
private fun PreviewFernCircleButton_Enabled() {
    FernWalletComponentPreview {
        FernCircleButton(
            icon = R.drawable.ic_delete,
            backgroundGradient = GradientRed,
            tint = White
        ) {
        }
    }
}

@Preview
@Composable
private fun PreviewFernCircleButton_Disabled() {
    FernWalletComponentPreview {
        FernCircleButton(
            icon = R.drawable.ic_delete,
            backgroundGradient = GradientRed,
            enabled = false,
            tint = White
        ) {
        }
    }
}
