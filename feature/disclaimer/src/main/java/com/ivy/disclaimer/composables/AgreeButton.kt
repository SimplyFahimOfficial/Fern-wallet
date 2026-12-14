package com.ivy.disclaimer.composables

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ivy.ui.component.FernBottomAction

@Composable
fun AgreeButton(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    FernBottomAction(
        modifier = modifier,
        text = "I accept and agree",
        enabled = enabled,
        onClick = onClick,
    )
}
