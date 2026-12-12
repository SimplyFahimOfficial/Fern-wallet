package com.ivy.design.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun windowInsets(): WindowInsetsCompat {
    val rootView = LocalView.current
    return WindowInsetsCompat.toWindowInsetsCompat(rootView.rootWindowInsets, rootView)
}

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun navigationBarInsets(): Insets = WindowInsets.navigationBars.toInsets()

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Composable
fun keyboardOnlyWindowInsets(): Insets = WindowInsets.ime.toInsets()

// Read through Compose's insets, which are observable: they follow rotation, split screen and the
// keyboard, where the root view's `rootWindowInsets` was only read when something else recomposed.
@Composable
private fun WindowInsets.toInsets(): Insets {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return Insets.of(
        getLeft(density, direction),
        getTop(density),
        getRight(density, direction),
        getBottom(density),
    )
}
