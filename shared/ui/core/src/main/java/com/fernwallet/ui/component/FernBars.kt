package com.fernwallet.ui.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fernwallet.ui.R

/**
 * The top bar of a pushed screen (DSN-02): the back arrow at the start, the title next to it, optional actions at
 * the end. System back and predictive back stay the primary exit; this is the visible one, always in the same
 * place. Colours and type come from the theme, so the user's palette applies.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FernTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        modifier = modifier,
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_chrome_arrow_back),
                    contentDescription = stringResource(R.string.action_back),
                )
            }
        },
        actions = actions,
    )
}

/**
 * The one primary action of a screen, full width at the bottom (DSN-02), in the user's accent colour. Disabled
 * until the screen can accept it; the 48 dp height is the touch target.
 */
@Composable
fun FernBottomAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = onClick,
    ) {
        Text(text)
    }
}
