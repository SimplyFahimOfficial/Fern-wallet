package com.fernwallet.ui.dialog

import android.view.WindowManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.ui.component.dismissOnEscape
import kotlinx.coroutines.launch

private const val EnterScale = 0.9f
private const val BackShrink = 0.1f
private const val ScrimAlpha = 0.4f

/**
 * Closing a [FernAlertDialog] from inside its content: plays the exit and then runs [after] (once, however many
 * times it is called while the exit plays). Use it for the buttons that end the dialog so they get the same exit as
 * a tap on the scrim. If [after] leaves the dialog composed, it comes back after the exit instead of staying invisible.
 */
fun interface DialogCloser {
    fun close(after: () -> Unit)
}

/**
 * A drop-in for Material's `AlertDialog` with Fern's motion: the card scales up from 90% while it fades in over a
 * scrim that fades with it, and leaves the same way. Back follows the gesture (the card shrinks) and a cancelled
 * back swipe springs it back without dismissing anything. A tap outside, Escape and back call [onDismissRequest]
 * once the exit has played; with "Remove animations" the exit is instant. Slots, colours and shape are the Material
 * ones, so a dialog looks as before.
 *
 * The button and [text] slots run with a [DialogCloser]: a button that ends the dialog calls `close { ... }` so its
 * action runs after the exit, like a tap outside. A button that keeps the dialog open (a "Clear" inside a form) just
 * acts. A body taller than the card scrolls (a large font, a small window), with the buttons staying in view; pass
 * [scrollBody] false when the body is a list that bounds its own height, because a lazy list cannot sit in a scroll.
 */
@Composable
fun FernAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable DialogCloser.() -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable DialogCloser.() -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable DialogCloser.() -> Unit)? = null,
    scrollBody: Boolean = true,
) {
    FernDialogHost(onDismissRequest) { closer ->
        DialogCard(title, text?.let { body -> @Composable { closer.body() } }, modifier, scrollBody) {
            dismissButton?.invoke(closer)
            confirmButton(closer)
        }
    }
}

/**
 * A confirmation: [title], [message], a cancel button and a confirm button. Both buttons play the exit before their
 * callback runs, and a second tap while it plays does nothing, so a destructive [onConfirm] runs at most once. A
 * [destructive] confirm is drawn in the error colour. Dismissing (outside, Escape, back, cancel) never calls
 * [onConfirm].
 */
@Composable
fun FernConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
) {
    // A confirmation is spent by its first tap, even if the caller keeps the dialog on screen afterwards.
    var spent by remember { mutableStateOf(false) }
    FernDialogHost(onDismiss) { closer ->
        DialogCard(
            modifier = modifier,
            title = { Text(title) },
            text = { Text(message) },
        ) {
            TextButton(onClick = { closer.close(onDismiss) }) { Text(dismissLabel) }
            TextButton(
                enabled = !spent,
                onClick = {
                    spent = true
                    closer.close(onConfirm)
                },
            ) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        }
    }
}

@Composable
private fun FernDialogHost(onDismissRequest: () -> Unit, content: @Composable (DialogCloser) -> Unit) {
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    val back = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    val closer = remember {
        DialogCloser { after ->
            if (!closing) {
                closing = true
                scope.launch {
                    shown.animateTo(0f, FernMotion.standard(FernMotion.Duration.Exit))
                    after()
                    // Still composed a frame later: the caller kept the dialog, so it comes back, not stays invisible.
                    withFrameNanos { }
                    withFrameNanos { }
                    closing = false
                    shown.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium))
                }
            }
        }
    }
    LaunchedEffect(Unit) { shown.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium)) }

    Dialog(
        onDismissRequest = { closer.close(latestDismiss) },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window?.setDimAmount(0f)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        PredictiveBackHandler(enabled = !closing) { events ->
            try {
                events.collect { back.snapTo(it.progress) }
                closer.close(latestDismiss)
            } finally {
                // Cancelled: spring back. Committed: the exit takes over (the card is leaving anyway).
                scope.launch { back.animateTo(0f, FernMotion.Springs.surface()) }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .dismissOnEscape { closer.close(latestDismiss) },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shown.value }
                    .background(Color.Black.copy(alpha = ScrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !closing,
                    ) { closer.close(latestDismiss) },
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
                    .padding(24.dp)
                    .graphicsLayer {
                        val scale = (EnterScale + (1f - EnterScale) * shown.value) * (1f - BackShrink * back.value)
                        scaleX = scale
                        scaleY = scale
                        alpha = shown.value
                    },
                contentAlignment = Alignment.Center,
            ) {
                content(closer)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogCard(
    title: (@Composable () -> Unit)?,
    text: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    scrollBody: Boolean = true,
    buttons: @Composable () -> Unit,
) {
    Surface(
        // Swallows taps so the scrim behind never sees them.
        modifier = modifier
            .widthIn(min = 280.dp, max = 560.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        tonalElevation = AlertDialogDefaults.TonalElevation,
    ) {
        Column(Modifier.padding(24.dp)) {
            title?.let {
                Box(Modifier.padding(bottom = 16.dp).semantics { heading() }) {
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.headlineSmall,
                        LocalContentColor provides AlertDialogDefaults.titleContentColor,
                        content = it,
                    )
                }
            }
            text?.let {
                // Capped by the card's height and scrolled when taller, so the buttons below never end up under it.
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .then(if (scrollBody) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(bottom = 24.dp),
                ) {
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                        LocalContentColor provides AlertDialogDefaults.textContentColor,
                        content = it,
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) { buttons() }
        }
    }
}
