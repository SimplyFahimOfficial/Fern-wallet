package com.fernwallet.wallet.ui.theme.modal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.design.utils.rememberInteractionSource
import com.fernwallet.design.utils.thenIf
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.utils.bottomInsetHeight
import com.fernwallet.legacy.utils.bottomInsetPadding
import com.fernwallet.legacy.utils.consumeClicks
import com.fernwallet.legacy.utils.densityScope
import com.fernwallet.legacy.utils.hideKeyboard
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.component.dismissOnEscape
import com.fernwallet.wallet.ui.theme.components.ActionsRow
import com.fernwallet.wallet.ui.theme.components.CloseButton
import com.fernwallet.wallet.ui.theme.gradientCutBackgroundTop
import com.fernwallet.wallet.ui.theme.mediumBlur
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
const val DURATION_MODAL_ANIM = 200

/** The layer of a modal opened from a screen; one opened from inside another modal uses a higher one. */
const val DefaultModalLayer = 1000f
private const val ActionsRowLayerOffset = 100f

// Pull the sheet (or flick it so it would travel) this far down and releasing dismisses it.
private val DismissDistance = 160.dp
private val GrabberWidth = 32.dp
private val GrabberHeight = 4.dp
private val GrabberTop = 8.dp

/**
 * Bottom sheet used by every legacy modal.
 *
 * Motion: one spring-driven value moves the sheet, its actions row and the scrim together, so
 * they can never drift apart (the scrim used to fade for 400 ms while the sheet slid for 200 ms).
 * The sheet can be dragged down 1:1 with the finger once its content is scrolled to the top;
 * on release the flick's projected landing point decides between dismissing and settling back,
 * and the spring continues at the finger's velocity. Every animation starts from the value on
 * screen, so reopening mid-close (or grabbing mid-settle) never jumps.
 */
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun BoxScope.FernModal(
    id: UUID?,
    visible: Boolean,
    dismiss: () -> Unit,
    SecondaryActions: (@Composable () -> Unit)? = null,
    PrimaryAction: @Composable () -> Unit,
    scrollState: ScrollState? = rememberScrollState(),
    shiftIfKeyboardShown: Boolean = true,
    includeActionsRowPadding: Boolean = true,
    // False fades the close/primary row out, for a modal that needs the whole bottom edge (the icon picker's search).
    showActions: Boolean = true,
    // Draw order. A modal opened from inside another one needs a higher layer: the outer modal's close and save
    // row is above every sheet at the default layer, and would cover the inner modal's bottom edge.
    layer: Float = DefaultModalLayer,
    Content: @Composable ColumnScope.() -> Unit
) {
    val rootView = LocalView.current
    // The keyboard and navigation bar are followed frame by frame (read during layout) instead of
    // being chased with a 200 ms tween after the keyboard has already moved.
    val ime = WindowInsets.ime
    val navBarsOutsideKeyboard = WindowInsets.navigationBars.exclude(ime)

    val latestVisible by rememberUpdatedState(visible)
    val latestDismiss by rememberUpdatedState(dismiss)
    val scope = rememberCoroutineScope()
    val dismissDistancePx = with(LocalDensity.current) { DismissDistance.toPx() }
    val sheet = remember { SheetMotion(initiallyVisible = visible, scope = scope) }
    sheet.dismissDistancePx = dismissDistancePx
    sheet.isVisible = { latestVisible }
    sheet.onDismiss = {
        hideKeyboard(rootView)
        latestDismiss()
    }

    LaunchedEffect(visible) {
        sheet.animateVisibility(visible)
    }

    val onScreen by remember { derivedStateOf { sheet.progress.value > 0f } }

    if (visible || onScreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = sheet.scrimAlpha() }
                .background(mediumBlur())
                .testTag("modal_outside_blur")
                .clickable(
                    onClick = {
                        hideKeyboard(rootView)
                        dismiss()
                    },
                    enabled = visible
                )
                .zIndex(layer)
        )

        val grabberColor = UI.colors.gray

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { sheet.sheetHeightPx = it.height }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        // Read in the layout phase: moving the sheet never recomposes it.
                        placeable.placeRelative(0, sheet.offsetPx(placeable.height).roundToInt())
                    }
                }
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 24.dp)
                .background(FernTheme.palette[ColorToken.Elevated], UI.shapes.r2Top)
                .drawWithContent {
                    drawContent()
                    // Grabber: tells the user the sheet can be pulled down.
                    val size = Size(GrabberWidth.toPx(), GrabberHeight.toPx())
                    drawRoundRect(
                        color = grabberColor,
                        topLeft = Offset((this.size.width - size.width) / 2f, GrabberTop.toPx()),
                        size = size,
                        cornerRadius = CornerRadius(size.height / 2f),
                        alpha = GrabberAlpha,
                    )
                }
                .consumeClicks(rememberInteractionSource())
                .dismissOnEscape { sheet.onDismiss() }
                .nestedScroll(sheet.dragConnection)
                .thenIf(scrollState != null) {
                    verticalScroll(scrollState!!)
                }
                .zIndex(layer)
        ) {
            ModalBackHandling(
                modalId = id,
                visible = visible,
                dismiss = dismiss
            )

            Content()

            // Bottom padding: room for the actions row (and the navigation bar under it)...
            if (includeActionsRowPadding) {
                Spacer(Modifier.height(densityScope { sheet.actionsRowHeightPx.toDp() }))
                Spacer(Modifier.bottomInsetHeight(navBarsOutsideKeyboard))
            }

            // ...and for the keyboard, so focused fields scroll above it.
            if (shiftIfKeyboardShown) {
                Spacer(Modifier.bottomInsetHeight(ime))
            }
        }

        FadingActions(show = showActions) { fade ->
            ModalActionsRow(
                modifier = fade,
                layer = layer + ActionsRowLayerOffset,
                sheet = sheet,
                bottomInsets = ime.union(WindowInsets.navigationBars),
                onClose = {
                    hideKeyboard(rootView)
                    dismiss()
                },
                SecondaryActions = SecondaryActions,
                PrimaryAction = PrimaryAction
            )
        }
    }
}

/** Keeps [content] in the tree while it fades; the alpha is read when drawing, so a fade never recomposes the modal. */
@Composable
private fun FadingActions(show: Boolean, content: @Composable (Modifier) -> Unit) {
    val alpha = remember { Animatable(if (show) 1f else 0f) }
    LaunchedEffect(show) {
        // Coming back is quick (the user just picked something and wants Save), going away is the sheets' spring.
        val spec = when {
            MotionPreferences.reduceMotion -> snap<Float>()
            show -> FernMotion.Springs.press<Float>()
            else -> FernMotion.Springs.surface<Float>()
        }
        alpha.animateTo(if (show) 1f else 0f, spec)
    }
    val fading by remember { derivedStateOf { alpha.value > 0f } }
    if (show || fading) content(Modifier.graphicsLayer { this.alpha = alpha.value })
}

private const val GrabberAlpha = 0.4f

/**
 * Sheet position: [progress] (0 hidden, 1 shown) for opening and closing, plus [dragPx], how far
 * the user has pulled the sheet down. Both are read only in layout/draw lambdas.
 */
@Stable
private class SheetMotion(initiallyVisible: Boolean, private val scope: CoroutineScope) {
    val progress = Animatable(if (initiallyVisible) 1f else 0f)
    var dragPx by mutableFloatStateOf(0f)
        private set
    var sheetHeightPx by mutableIntStateOf(0)

    // Height of the actions row without the keyboard/nav-bar inset: the sheet reserves it at its bottom.
    var actionsRowHeightPx by mutableIntStateOf(0)
    var dismissDistancePx = 0f
    var isVisible: () -> Boolean = { initiallyVisible }
    var onDismiss: () -> Unit = {}
    private var settleJob: Job? = null

    fun offsetPx(height: Int): Float = height * (1f - progress.value) + dragPx

    fun scrimAlpha(): Float {
        val height = sheetHeightPx
        val dragFraction = if (height > 0) (dragPx / height).coerceIn(0f, 1f) else 0f
        return progress.value.coerceIn(0f, 1f) * (1f - dragFraction)
    }

    suspend fun animateVisibility(visible: Boolean) {
        if (visible) {
            if (dragPx != 0f) scope.launch { settleDrag(target = 0f, velocity = 0f) }
            progress.animateTo(1f, FernMotion.Springs.surface(), initialVelocity = progress.velocity)
        } else {
            progress.animateTo(0f, FernMotion.Springs.surface(), initialVelocity = progress.velocity)
            settleJob?.cancel()
            dragPx = 0f
        }
    }

    private fun grab() {
        settleJob?.cancel()
        settleJob = null
    }

    private suspend fun settleDrag(target: Float, velocity: Float) {
        animate(
            initialValue = dragPx,
            targetValue = target,
            initialVelocity = velocity,
            animationSpec = FernMotion.Springs.surface(),
        ) { value, _ -> dragPx = value }
    }

    private fun release(velocity: Float) {
        val height = sheetHeightPx.toFloat()
        val projected = dragPx + FernMotion.projectedDistance(velocity)
        val flickedUp = velocity < 0f
        val dismiss = height > 0f && !flickedUp && projected > min(dismissDistancePx, height / 2f)
        settleJob = scope.launch {
            if (dismiss) {
                // Hand the drag over to the closing spring, keeping the finger's velocity.
                progress.snapTo((1f - dragPx / height).coerceIn(0f, 1f))
                dragPx = 0f
                onDismiss()
                progress.animateTo(0f, FernMotion.Springs.surface(), initialVelocity = -velocity / height)
                // The caller didn't hide the modal (e.g. it can't be dismissed now): bring it back.
                if (isVisible()) progress.animateTo(1f, FernMotion.Springs.surface())
            } else {
                settleDrag(target = 0f, velocity = velocity)
            }
        }
    }

    val dragConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // Pushing back up first lifts the pulled-down sheet, then scrolls the content.
            if (source != NestedScrollSource.UserInput || available.y >= 0f || dragPx <= 0f) {
                return Offset.Zero
            }
            grab()
            val consumed = max(available.y, -dragPx)
            dragPx += consumed
            return Offset(0f, consumed)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Content is at its top and the finger keeps pulling down: the sheet follows 1:1.
            if (source != NestedScrollSource.UserInput || available.y <= 0f || !isVisible()) {
                return Offset.Zero
            }
            grab()
            dragPx += available.y
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (dragPx <= 0f) return Velocity.Zero
            release(available.y)
            return available
        }
    }
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
private fun ModalBackHandling(
    modalId: UUID?,
    visible: Boolean,
    dismiss: () -> Unit
) {
    AddModalBackHandling(
        modalId = modalId,
        visible = visible,
        action = {
            dismiss()
        }
    )
}

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun AddModalBackHandling(
    modalId: UUID?,
    visible: Boolean,
    action: () -> Unit
) {
    val latestAction by rememberUpdatedState(action)
    val nav = navigation()
    DisposableEffect(visible, modalId) {
        val unregister = if (visible && modalId != null) {
            nav.registerModalBack(modalId) { latestAction() }
        } else {
            null
        }
        onDispose { unregister?.invoke() }
    }
}

// The close/primary actions row. It belongs to the sheet, so it moves with the sheet's offset.
@Suppress("ParameterNaming")
@Composable
private fun ModalActionsRow(
    sheet: SheetMotion,
    bottomInsets: WindowInsets,
    layer: Float,

    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    SecondaryActions: (@Composable () -> Unit)? = null,
    PrimaryAction: @Composable () -> Unit
) {
    val fernContext = fernWalletCtx()
    val density = LocalDensity.current
    ActionsRow(
        modifier = modifier
            .onSizeChanged {
                sheet.actionsRowHeightPx = it.height - bottomInsets.getBottom(density)
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)

                val sheetOffset = sheet.offsetPx(sheet.sheetHeightPx)
                // Bottom-aligned; its bottom padding (below) lifts the buttons above the keyboard.
                val y = fernContext.screenHeight - placeable.height + sheetOffset

                layout(placeable.width, placeable.height) {
                    placeable.place(
                        0,
                        y.roundToInt()
                    )
                }
            }
            .gradientCutBackgroundTop(
                // Fades into the sheet, not the screen behind it.
                pure = FernTheme.palette[ColorToken.Elevated],
                density = LocalDensity.current,
                endY = 16.dp
            )
            .bottomInsetPadding(bottomInsets)
            .padding(top = 8.dp, bottom = 12.dp)
            // A sibling of the sheet's content, so Escape needs handling here too once focus is on a button.
            .dismissOnEscape { sheet.onDismiss() }
            .zIndex(layer)
    ) {
        Spacer(Modifier.width(24.dp))

        CloseButton(
            modifier = Modifier.testTag("modal_close_button"),
            onClick = onClose
        )

        SecondaryActions?.invoke()

        Spacer(Modifier.weight(1f))

        PrimaryAction()

        Spacer(Modifier.width(24.dp))
    }
}

@Preview
@Composable
private fun PreviewFernModal_minimal() {
    FernWalletPreview {
        FernModal(
            id = UUID.randomUUID(),
            visible = true,
            PrimaryAction = {
                ModalSave {
                }
            },
            dismiss = {}
        ) {
            Spacer(modifier = Modifier.height(20.dp))

            Text(
                modifier = Modifier.padding(horizontal = 24.dp),
                text = "My first Fern Modal"
            )

            ModalPreviewActionRowSpacer()
        }
    }
}

@Composable
fun ModalPreviewActionRowSpacer() {
    Spacer(Modifier.height(modalPreviewActionRowHeight()))
}

@Composable
fun modalPreviewActionRowHeight() = 80.dp
