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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.ui.R
import com.fernwallet.ui.component.dismissOnEscape
import kotlinx.coroutines.launch

private const val EnterScale = 0.9f
private const val BackShrink = 0.1f
private const val ScrimAlpha = 0.4f

/**
 * Ending a [FernAlertDialog] from inside its content. Only one of the two takes effect, and only once, however often
 * they are called: whatever comes first ends the dialog and the rest are ignored.
 */
interface DialogCloser {
    /**
     * A button that carries out a choice: [action] runs right now, at the tap, never after an animation, so it can't
     * be lost to one being cancelled (a rotation, leaving the screen) and nothing waits on one. The exit then plays
     * if the caller kept the dialog composed; one that removes it in [action] simply disappears.
     */
    fun close(action: () -> Unit)

    /** A cancel or close button: the exit plays, then the dialog reports its dismissal like a tap outside does. */
    fun dismiss()
}

/**
 * A drop-in for Material's `AlertDialog` with Fern's motion: the card scales up from 90% while it fades in over a
 * scrim that fades with it, and leaves the same way. Back follows the gesture (the card shrinks) and a cancelled
 * back swipe springs it back without dismissing anything. A tap outside, Escape and back call [onDismissRequest]
 * once the exit has played; with "Remove animations" the exit is instant. Slots, colours and shape are the Material
 * ones, so a dialog looks as before.
 *
 * The button and [text] slots run with a [DialogCloser]: a button that carries out a choice calls `close { ... }`
 * (the action runs at the tap, once), a cancel button calls `dismiss()` (the exit, then [onDismissRequest]). A
 * button that keeps the dialog open (a "Clear" inside a form) just acts. A body taller than the card scrolls (a
 * large font, a small window), with the buttons staying in view; pass [scrollBody] false when the body is a list
 * that bounds its own height, because a lazy list cannot sit in a scroll.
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
 * A confirmation: [title], [message], a cancel button and a confirm button. The confirm runs [onConfirm] at the tap
 * (never after an animation) and a second tap does nothing, so a destructive [onConfirm] runs exactly once even if
 * the caller keeps the dialog on screen. Cancel, a tap outside, Escape and back play the exit and then call
 * [onDismiss]; none of them ever calls [onConfirm]. A [destructive] confirm is drawn in the error colour.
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
            TextButton(onClick = closer::dismiss) { Text(dismissLabel) }
            TextButton(
                enabled = !spent,
                onClick = {
                    spent = true
                    closer.close(onConfirm)
                },
            ) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) FernTheme.palette.smallText(ColorToken.Overdue) else Color.Unspecified,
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
        object : DialogCloser {
            override fun close(action: () -> Unit) {
                if (closing) return
                closing = true
                action()
                scope.launch { leave() }
            }

            override fun dismiss() {
                if (closing) return
                closing = true
                // The report is made even if the exit is cut short (the screen is left, the device rotates).
                scope.launch { leave(report = true) }
            }

            suspend fun leave(report: Boolean = false) {
                try {
                    shown.animateTo(0f, FernMotion.standard(FernMotion.Duration.Exit))
                } finally {
                    if (report) latestDismiss()
                }
                // Still composed a frame later: the caller kept the dialog, so it comes back, not stays invisible.
                withFrameNanos { }
                withFrameNanos { }
                closing = false
                back.snapTo(0f)
                shown.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium))
            }
        }
    }
    LaunchedEffect(Unit) { shown.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium)) }

    Dialog(
        onDismissRequest = closer::dismiss,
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
                closer.dismiss()
            } finally {
                // Cancelled (also by a new swipe, which takes the card from where it is): spring back. Committed: the
                // card leaves shrunk instead of growing back as it goes.
                if (!closing) scope.launch { back.animateTo(0f, FernMotion.Springs.surface()) }
            }
        }
        val closeLabel = stringResource(R.string.close)
        Box(
            Modifier
                .fillMaxSize()
                .dismissOnEscape { closer.dismiss() },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shown.value }
                    .background(Color.Black.copy(alpha = ScrimAlpha))
                    // What a screen reader and a keyboard use to close the dialog, as the sheet's scrim does.
                    .semantics { contentDescription = closeLabel }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !closing,
                    ) { closer.dismiss() },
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
internal fun DialogCard(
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
