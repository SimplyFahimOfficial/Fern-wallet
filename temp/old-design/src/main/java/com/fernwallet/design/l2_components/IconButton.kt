package com.fernwallet.design.l2_components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.design.R
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.White
import com.fernwallet.design.l1_buildingBlocks.FernIcon
import com.fernwallet.design.l1_buildingBlocks.data.Background
import com.fernwallet.design.l1_buildingBlocks.data.background
import com.fernwallet.design.l1_buildingBlocks.data.clipBackground
import com.fernwallet.design.utils.FernComponentPreview
import com.fernwallet.design.utils.padding

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun IconButton(
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int,
    iconTint: Color = White,
    background: Background = Background.Solid(
        color = UI.colors.primary,
        shape = CircleShape,
        padding = padding(all = 8.dp)
    ),
    onClick: () -> Unit
) {
    FernIcon(
        modifier = modifier
            .clipBackground(background)
            .clickable {
                onClick()
            }
            .background(background),
        icon = icon,
        tint = iconTint
    )
}

@Preview
@Composable
private fun Preview() {
    FernComponentPreview {
        IconButton(
            icon = R.drawable.ic_baseline_add_24
        ) {
        }
    }
}
