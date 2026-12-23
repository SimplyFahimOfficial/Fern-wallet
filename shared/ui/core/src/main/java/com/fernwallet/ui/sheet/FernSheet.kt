package com.fernwallet.ui.sheet

import android.view.WindowManager
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.R
import com.fernwallet.ui.component.dismissOnEscape
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val DismissDistance = 160.dp
private val GrabberWidth = 32.dp
private val GrabberHeight = 4.dp
private val GrabberTop = 8.dp
private val SheetTopGap = 24.dp
private val SheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
private val Scrim = Color.Black.copy(alpha = 0.4f)
private const val GrabberAlpha = 0.4f

/** The point a sheet shrinks around under a back gesture. */
val BottomCentre = TransformOrigin(0.5f, 1f)

/**
 * The bottom sheet for everything that is not the legacy `FernModal`: one implementation of the drag, the
 * spring settle, the scrim and predictive back, so every sheet in the app moves the same way.
 *
 * Compose it while the sheet should be shown, like a Material sheet. A tap on the scrim, Escape, back and a
 * pull (or flick) down all close it with the sheet's own spring and call [onDismissRequest] once it is gone.
 * A cancelled gesture (a pull released short of the threshold, a back swipe aborted) only springs back and
 * never calls it. Content below the status bar scrolls under the sheet's drag through nested scrolling, the
 * sheet rises above the keyboard and clears the navigation bar, and the window keeps the focus of the screen
 * behind until it closes.
 *
 * @param containerColor opaque by default: financial content and forms are never see-through.
 */
@Composable
fun FernSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = FernTheme.palette[ColorToken.Elevated],
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    val motion = remember { SheetMotion(initiallyVisible = false, scope = scope) }
    var closing by remember { mutableStateOf(false) }
    var backFraction by remember { mutableFloatStateOf(0f) }
    motion.dismissDistancePx = with(LocalDensity.current) { DismissDistance.toPx() }
    motion.isVisible = { !closing }

    // Closes at once from whichever gesture committed (no wait for a recomposition), and only once. This is the
    // sheet's single exit: a drag release hands over to it and never animates the sheet's progress itself.
    val close = remember {
        {
            if (!closing) {
                closing = true
                scope.launch {
                    motion.animateVisibility(false)
                    latestDismiss()
                    // Still here a frame later: the caller kept the sheet, so it comes back, not stays invisible.
                    withFrameNanos { }
                    withFrameNanos { }
                    closing = false
                    motion.animateVisibility(true)
                }
            }
        }
    }
    motion.onDismiss = close

    LaunchedEffect(Unit) { motion.animateVisibility(true) }
    LaunchedEffect(Unit) { motion.followBack { backFraction } }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            // Back and outside taps are handled below, so a cancelled gesture can't dismiss.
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
                events.collect { backFraction = it.progress }
                // Committed: the dismissal continues from the shrunken sheet.
                close()
            } finally {
                backFraction = 0f
            }
        }
        val grabber = FernTheme.palette[ColorToken.Outline]
        val closeLabel = stringResource(R.string.sheet_close)
        Box(
            Modifier
                .fillMaxSize()
                .dismissOnEscape { close() },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = motion.scrimAlpha() }
                    .background(Scrim)
                    // What a screen reader and a keyboard use to close the sheet, as Material's sheets offer.
                    .semantics { contentDescription = closeLabel }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !closing,
                        onClick = close,
                    ),
            )
            Column(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val scale = motion.backScale()
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = BottomCentre
                    }
                    .onSizeChanged { motion.sheetHeightPx = it.height }
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            // Read in the layout phase: moving the sheet never recomposes it.
                            placeable.placeRelative(0, motion.offsetPx(placeable.height).roundToInt())
                        }
                    }
                    .statusBarsPadding()
                    .padding(top = SheetTopGap)
                    .background(containerColor, SheetShape)
                    .drawWithContent {
                        drawContent()
                        val size = Size(GrabberWidth.toPx(), GrabberHeight.toPx())
                        drawRoundRect(
                            color = grabber,
                            topLeft = Offset((this.size.width - size.width) / 2f, GrabberTop.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(size.height / 2f),
                            alpha = GrabberAlpha,
                        )
                    }
                    // Swallows taps so the scrim behind never sees them.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    // The grabber and content that cannot scroll are dragged directly; scrolling content hands its
                    // overscroll to the nested connection below, so the two never both move the sheet.
                    .draggable(
                        state = motion.dragState,
                        orientation = Orientation.Vertical,
                        enabled = !closing,
                        onDragStarted = { motion.startDrag() },
                        onDragStopped = { velocity -> motion.endDrag(velocity) },
                    )
                    .nestedScroll(motion.dragConnection)
                    .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
                    .imePadding()
                    .padding(top = GrabberTop + GrabberHeight + 8.dp),
                content = content,
            )
        }
    }
}
