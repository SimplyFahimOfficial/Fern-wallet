package com.fernwallet.legacy.utils

import android.annotation.SuppressLint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.fernwallet.navigation.LocalHostScreen
import com.fernwallet.navigation.navigation
import androidx.compose.ui.semantics.Role

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun windowInsets(): WindowInsetsCompat {
    val rootView = LocalView.current
    return WindowInsetsCompat.toWindowInsetsCompat(rootView.rootWindowInsets, rootView)
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun statusBarInset(): Int = WindowInsets.statusBars.getTop(LocalDensity.current)

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun navigationBarInset(): Int {
    return navigationBarInsets().bottom
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun navigationBarInsets(): Insets =
    WindowInsets.navigationBars.toInsets(LocalDensity.current, LocalLayoutDirection.current)

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun keyboardOnlyWindowInsets(): Insets =
    WindowInsets.ime.toInsets(LocalDensity.current, LocalLayoutDirection.current)

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun <T> densityScope(densityScope: @Composable Density.() -> T): T {
    return with(LocalDensity.current) { densityScope() }
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@SuppressLint("ComposableNaming")
@Composable
fun onScreenStart(
    cleanUp: () -> Unit = {},
    start: () -> Unit
) {
    val latestStart by rememberUpdatedState(start)
    val latestCleanup by rememberUpdatedState(cleanUp)
    DisposableEffect(LocalHostScreen.current ?: navigation().currentScreen) {
        latestStart()
        onDispose { latestCleanup() }
    }
}

@Composable
fun rememberInteractionSource(): MutableInteractionSource = remember { MutableInteractionSource() }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun Modifier.consumeClicks(interactionSource: MutableInteractionSource) =
    clickableNoIndication(interactionSource) {
        // consume click
    }

/**
 * A click without ripple. Pass [role] whenever the element is a real control, so screen readers
 * announce what it is ("Button", "Checkbox"); leave it null only for click-swallowing backdrops.
 */
@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun Modifier.clickableNoIndication(
    interactionSource: MutableInteractionSource,
    role: Role? = null,
    onClick: () -> Unit
): Modifier {
    return this.clickable(
        interactionSource = interactionSource,
        onClick = onClick,
        role = role,
        indication = null
    )
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun Modifier.drawColoredShadow(
    color: Color,
    alpha: Float = 0.15f,
    borderRadius: Dp = 0.dp,
    shadowRadius: Dp = 16.dp,
    offsetX: Dp = 0.dp,
    offsetY: Dp = 8.dp
) = this.drawBehind {
    val transparentColor = android.graphics.Color.toArgb(color.copy(alpha = 0.0f).value.toLong())
    val shadowColor = android.graphics.Color.toArgb(color.copy(alpha = alpha).value.toLong())
    this.drawIntoCanvas {
        val paint = Paint()
        val frameworkPaint = paint.nativePaint
        frameworkPaint.color = transparentColor
        frameworkPaint.setShadowLayer(
            shadowRadius.toPx(),
            offsetX.toPx(),
            offsetY.toPx(),
            shadowColor
        )
        it.drawRoundRect(
            0f,
            0f,
            this.size.width,
            this.size.height,
            borderRadius.toPx(),
            borderRadius.toPx(),
            paint
        )
    }
}

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
fun selectEndTextFieldValue(text: String?) = TextFieldValue(
    text = text ?: "",
    selection = TextRange(text?.length ?: 0)
)

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun Dp.toDensityPx() = densityScope { toPx() }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun Int.toDensityDp() = densityScope { toDp() }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun Float.toDensityDp() = densityScope { toDp() }

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Suppress("SwallowedException")
fun openUrl(uriHandler: UriHandler, url: String) {
    // Compose's UriHandler throws when no app can handle the URL; never crash for that.
    try {
        uriHandler.openUri(url)
    } catch (e: android.content.ActivityNotFoundException) {
        timber.log.Timber.w(e, "No app can open URL")
    } catch (e: IllegalArgumentException) {
        timber.log.Timber.w(e, "No app can open URL")
    }
}

// Read through Compose's insets, which are observable: they follow rotation, split screen and the
// keyboard, where the root view's `rootWindowInsets` was only read when something else recomposed.
private fun WindowInsets.toInsets(density: Density, direction: LayoutDirection): Insets {
    return Insets.of(
        getLeft(density, direction),
        getTop(density),
        getRight(density, direction),
        getBottom(density),
    )
}
