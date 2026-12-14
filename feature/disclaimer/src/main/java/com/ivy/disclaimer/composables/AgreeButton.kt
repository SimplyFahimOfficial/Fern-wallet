package com.ivy.disclaimer.composables

import com.ivy.ui.R
import androidx.compose.ui.res.stringResource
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
        text = stringResource(R.string.disclaimer_agree),
        enabled = enabled,
        onClick = onClick,
    )
}
