package com.fernwallet.wallet.ui.theme.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.legacy.FernWalletComponentPreview
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Gradient
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import com.fernwallet.design.system.motion.pressScale

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun CloseButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CircleButton(
        modifier = modifier,
        icon = R.drawable.ic_dismiss,
        contentDescription = stringResource(R.string.close),
        onClick = onClick,
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun CircleButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = UI.colors.pure,
    borderColor: Color = UI.colors.medium,
    tint: Color? = UI.colors.pureInverse,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Icon(
        modifier = modifier
            .pressScale(interactionSource)
            .clip(CircleShape)
            .background(backgroundColor, CircleShape)
            .border(2.dp, borderColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            ) // enlarge click area
            .padding(6.dp),
        painter = painterResource(id = icon),
        contentDescription = contentDescription,
        tint = tint ?: Color.Unspecified,
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun CircleButtonFilled(
    @DrawableRes icon: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = UI.colors.medium,
    tint: Color? = UI.colors.pureInverse,
    clickAreaPadding: Dp = 8.dp,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Icon(
        modifier = modifier
            .pressScale(interactionSource)
            .clip(CircleShape)
            .background(backgroundColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            ) // enlarge click area
            .padding(clickAreaPadding),
        painter = painterResource(id = icon),
        contentDescription = contentDescription,
        tint = tint ?: Color.Unspecified,
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun CircleButtonFilledGradient(
    @DrawableRes icon: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    iconPadding: Dp = 8.dp,
    backgroundGradient: Gradient = Gradient.solid(UI.colors.medium),
    tint: Color? = UI.colors.pureInverse,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Icon(
        modifier = modifier
            .pressScale(interactionSource)
            .clip(CircleShape)
            .background(backgroundGradient.asHorizontalBrush(), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            ) // enlarge click area
            .padding(iconPadding),
        painter = painterResource(id = icon),
        contentDescription = contentDescription,
        tint = tint ?: Color.Unspecified,
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun BackButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CircleButton(
        modifier = modifier,
        icon = R.drawable.ic_back,
        contentDescription = stringResource(R.string.action_back),
        onClick = onClick,
    )
}

@Preview
@Composable
private fun PreviewCloseButton() {
    FernWalletComponentPreview {
        CloseButton {
        }
    }
}

@Preview
@Composable
private fun PreviewBackButton() {
    FernWalletComponentPreview {
        BackButton {
        }
    }
}

@Preview
@Composable
private fun PreviewCircleButtonFilled() {
    FernWalletComponentPreview {
        CircleButtonFilled(
            icon = R.drawable.ic_sort_by_alpha_24,
            contentDescription = stringResource(R.string.sort_by),
            onClick = {},
            clickAreaPadding = 12.dp,
        )
    }
}

@Preview
@Composable
private fun PreviewCircleButtonFilledGradient() {
    FernWalletComponentPreview {
        CircleButtonFilledGradient(
            icon = R.drawable.ic_sort_by_alpha_24,
            contentDescription = stringResource(R.string.sort_by),
            onClick = {},
            iconPadding = 12.dp,
        )
    }
}
