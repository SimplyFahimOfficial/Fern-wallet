package com.fernwallet.ui.component

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * A space as tall as the on-screen keyboard (INT-07). It follows the keyboard's own animation frame by frame,
 * read in the layout phase, instead of chasing it afterwards with a timed animation.
 */
@Composable
fun ImeSpacer(modifier: Modifier = Modifier) {
    Spacer(modifier.windowInsetsBottomHeight(WindowInsets.ime))
}

/**
 * Escape on a hardware keyboard closes what the focus is in, like back (INT-07). Handled before the focused field
 * sees it, on key up so a held key doesn't close several things in turn.
 */
fun Modifier.dismissOnEscape(onDismiss: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    if (event.key != Key.Escape) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyUp) onDismiss()
    true
}
