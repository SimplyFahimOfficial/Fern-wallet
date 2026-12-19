package com.fernwallet.disclaimer.composables

import com.fernwallet.ui.R
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.fernwallet.ui.component.FernBottomAction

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
