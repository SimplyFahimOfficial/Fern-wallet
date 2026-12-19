package com.fernwallet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The widest the app's content gets, on any window. Sheets inside it are narrower still. */
val ContentMaxWidth = 600.dp

/**
 * On wide windows (tablets, foldables, landscape, split screen; Android 16 ignores the portrait lock
 * there) the app stays a phone-width column in the middle. Everything inside measures against that
 * column, so no screen or sheet stretches or clips (DSN-08, step 1). On a phone it is the whole window.
 */
@Composable
fun CenteredContentColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxHeight()
                .widthIn(max = ContentMaxWidth)
                .align(Alignment.TopCenter)
        ) {
            content()
        }
    }
}
