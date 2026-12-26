package com.fernwallet.ui.notice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.fernwallet.base.ToastRequest
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.readableOn
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.design.system.motion.pressScale
import com.fernwallet.ui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

// Clears the bottom bar and its FAB on the main screen.
private val BottomClearance = 96.dp
private val PillHeight = 48.dp
private val PillMaxWidth = 560.dp
private const val ArrivalOpenDelayMillis = 180L
private const val CountdownTickMillis = 100L

private val Raleway = FontFamily(
    Font(R.font.raleway_bold, FontWeight.Bold),
    Font(R.font.raleway_extrabold, FontWeight.ExtraBold),
)

/**
 * Shows the notices of [controller] near the bottom of the screen, and the messages of [requests] (the
 * `Toaster`) through it. Place it once, above all screens, and only while the app is unlocked: while it is not
 * composed, `Toaster` falls back to system toasts.
 *
 * A notice arrives as a small circle with its status icon, then opens into a pill; a notice that takes over from
 * another changes the same pill in place (its width and height follow the new content on a spring, so a swipe or
 * a new message in the middle of it keeps its momentum). A failure shakes once and stays; other messages and
 * an Undo leave on their own after a timeout that accessibility services may lengthen, paused while it is
 * being dragged or the app is not in front. A pill can be flicked sideways to dismiss it.
 */
@Composable
fun NoticeHost(
    controller: NoticeController,
    requests: Flow<ToastRequest>,
    modifier: Modifier = Modifier,
) {
    // Only while the app is in front. Out of sight nobody reads a pill, and while this collects, Toaster sends here
    // instead of making a system toast: a failure in the background would be missed.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(controller, requests, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { controller.collect(requests) }
    }
    // Outlives each notice, so an Undo still runs to completion while its pill animates.
    val hostScope = rememberCoroutineScope()
    val rows = remember { mutableStateListOf<NoticeRow>() }
    val visible = remember(controller.notices) { controller.notices.visible() }
    // After composition: a notice that is gone stays, leaving, until its exit has played.
    LaunchedEffect(visible) {
        for (notice in visible) {
            val row = rows.firstOrNull { it.slot == notice.slot && !it.leaving }
            if (row == null) rows += NoticeRow(notice) else row.notice = notice
        }
        rows.filter { row -> !row.leaving && visible.none { it.slot == row.slot } }.forEach { it.leave() }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding() // above the keyboard, or an Undo expires unseen behind it
            .padding(start = 16.dp, end = 16.dp, bottom = BottomClearance),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (row in rows) {
            key(row) {
                LaunchedEffect(row) {
                    snapshotFlow { row.visibility.isIdle && !row.visibility.currentState }.first { it }
                    rows.remove(row)
                }
                AnimatedVisibility(
                    visibleState = row.visibility,
                    enter = expandVertically(FernMotion.Springs.morph()) +
                        fadeIn(FernMotion.standard(FernMotion.Duration.Short)),
                    exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)) +
                        shrinkVertically(FernMotion.Springs.surface()) +
                        slideOutVertically(FernMotion.Springs.surface()) { it / ExitDistanceDivisor },
                ) {
                    NoticePill(
                        notice = row.notice,
                        onTimeout = { controller.dismiss(row.notice) },
                        onDismiss = { controller.dismiss(row.notice) },
                        onUndo = { hostScope.launch { controller.undo(row.notice) } },
                    )
                }
            }
        }
    }
}

// A notice's place on screen, kept while its exit plays.
private class NoticeRow(first: Notice) {
    val slot = first.slot
    var notice by mutableStateOf(first)
    var leaving by mutableStateOf(false)
    val visibility = MutableTransitionState(false).apply { targetState = true }

    fun leave() {
        leaving = true
        visibility.targetState = false
    }
}

@Composable
internal fun NoticePill(
    notice: Notice,
    onTimeout: () -> Unit,
    onDismiss: () -> Unit,
    onUndo: () -> Unit,
) {
    val reduceMotion = MotionPreferences.reduceMotion
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val swipe = remember(scope) { SwipeDismissState(scope) }
    val accessibility = LocalAccessibilityManager.current
    val countdown = remember(notice.id) { Countdown(accessibleTimeout(accessibility, notice)) }
    CountdownEffect(countdown, notice.id, paused = swipe.dragging, onTimeout = onTimeout)

    // Arrives from below with a small overshoot, stretched a little while it is fast.
    val arrival = remember { Animatable(if (reduceMotion) 0f else 1f) }
    val density = LocalDensity.current
    val arrivalPx = with(density) { ArrivalOffset.toPx() }
    LaunchedEffect(Unit) { if (arrival.value != 0f) arrival.animateTo(0f, FernMotion.Springs.enter()) }
    // A circle with the status icon first, then the text and the action open out of it.
    var opened by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(Unit) {
        if (!opened) {
            delay(ArrivalOpenDelayMillis)
            opened = true
        }
    }
    // A failure swings once, with a haptic, when it arrives or when something becomes one.
    val shake = remember { Animatable(0f) }
    val view = LocalView.current
    LaunchedEffect(notice.type) {
        if (notice.type == NoticeType.Error) {
            FernHaptics.error(view)
            if (!reduceMotion) {
                shake.animateTo(
                    0f,
                    FernMotion.Springs.shake(),
                    initialVelocity = with(density) { ShakeKick.toPx() }
                )
            }
        }
    }

    val shape = RoundedCornerShape(PillHeight / 2)
    val dismissLabel = stringResource(R.string.notice_dismiss)
    val dismissAction = CustomAccessibilityAction(dismissLabel) {
        onDismiss()
        true
    }
    val textColor = colors.inverseOnSurface
    Row(
        modifier = Modifier
            .widthIn(max = PillMaxWidth)
            .graphicsLayer {
                val stretch = if (reduceMotion) 0f else FernMotion.velocityStretch(arrival.velocity * arrivalPx)
                translationY = arrival.value * arrivalPx
                translationX = shake.value
                alpha = 1f - arrival.value.coerceIn(0f, 1f) * ArrivalFade
                scaleY = 1f + stretch
                scaleX = 1f - CrossStretch * stretch
            }
            .swipeToDismiss(swipe, onDismiss)
            // Before the drawing modifiers, so the pill's background follows its size as it morphs.
            .animateContentSize(FernMotion.Springs.morph())
            .clip(shape)
            .background(colors.inverseSurface)
            .drawBehind {
                // Time left, for a notice that waits for an answer; the text alone is enough under reduced motion.
                val left = countdown.fraction()
                if (left > 0f && notice.hasAction && !reduceMotion) {
                    drawRect(
                        color = colors.inversePrimary.copy(alpha = CountdownAlpha),
                        topLeft = Offset(0f, size.height - CountdownHeight.toPx()),
                        size = Size(size.width * left, CountdownHeight.toPx()),
                    )
                }
            }
            .semantics {
                liveRegion = if (notice.type == NoticeType.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite
                customActions = listOf(dismissAction)
            }
            .defaultMinSize(minHeight = PillHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(PillHeight), contentAlignment = Alignment.Center) {
            NoticeIcon(notice.type, background = colors.inverseSurface)
        }
        AnimatedVisibility(
            visible = opened,
            // The pill's own size animation opens it; the content only fades in.
            enter = fadeIn(FernMotion.standard(FernMotion.Duration.Medium)),
            exit = fadeOut(FernMotion.standard(FernMotion.Duration.Short)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    modifier = Modifier.weight(1f, fill = false).padding(end = 16.dp, top = 6.dp, bottom = 6.dp),
                    targetState = notice.text ?: stringResource(notice.textRes),
                    transitionSpec = { roll() },
                    label = "notice_text",
                ) { text ->
                    Text(
                        text = if (notice.count > 1) {
                            stringResource(
                                R.string.notice_with_count,
                                text,
                                notice.count
                            )
                        } else {
                            text
                        },
                        style = TextStyle(
                            fontFamily = Raleway,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = textColor,
                        ),
                    )
                }
                if (notice.hasAction) {
                    NoticeAction(label = stringResource(notice.actionLabel), onClick = onUndo)
                } else if (notice.type == NoticeType.Error) {
                    // A failure doesn't leave by itself; a swipe is not the only way to dismiss it.
                    NoticeClose(tint = textColor, label = dismissLabel, onClick = onDismiss)
                }
            }
        }
    }
}

// The old text leaves upwards and the new one rises into its place; the pill's own size follows on a spring.
private fun roll(): ContentTransform {
    val short = FernMotion.Duration.Short
    val medium = FernMotion.Duration.Medium
    return ContentTransform(
        targetContentEnter = slideInVertically(FernMotion.standard(medium)) { it / RollDistanceDivisor } +
            fadeIn(FernMotion.standard(medium)),
        initialContentExit = slideOutVertically(FernMotion.standard(short)) { -it / RollDistanceDivisor } +
            fadeOut(FernMotion.standard(short)),
        sizeTransform = SizeTransform(clip = false) { _, _ -> FernMotion.standard(0) },
    )
}

@Composable
private fun NoticeAction(label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .padding(end = 6.dp)
            .pressScale(interactionSource)
            .clip(CircleShape)
            .background(colors.primary)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = Raleway,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                color = colors.onPrimary,
            ),
        )
    }
}

@Composable
private fun NoticeClose(tint: Color, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(PillHeight)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            // The cross is drawn, so it has no text: this is the name TalkBack reads (the label is the action).
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tint, Offset.Zero, Offset(size.width, size.height), stroke.width, stroke.cap)
            drawLine(tint, Offset(size.width, 0f), Offset(0f, size.height), stroke.width, stroke.cap)
        }
    }
}

/**
 * The status icon: a ring, then the glyph, each drawn on when the notice arrives or changes kind.
 * Loading is an arc that turns; with "Remove animations" everything is drawn complete and still.
 */
@Composable
private fun NoticeIcon(type: NoticeType, background: Color) {
    val palette = FernTheme.palette
    val color = when (type) {
        NoticeType.Success -> palette[ColorToken.Income]
        NoticeType.Error -> palette[ColorToken.Overdue]
        NoticeType.Warning -> palette[ColorToken.Upcoming]
        NoticeType.Info -> palette[ColorToken.Accent]
        NoticeType.Loading -> MaterialTheme.colorScheme.inverseOnSurface
    }.readableOn(background) // a status colour is a graphic: 3:1 against the pill
    val reduceMotion = MotionPreferences.reduceMotion
    val progress = remember(type) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(type) {
        if (progress.value < 1f) progress.animateTo(1f, FernMotion.standard(IconDrawMillis))
    }
    val spin = remember { Animatable(0f) }
    LaunchedEffect(type) {
        if (type == NoticeType.Loading && !reduceMotion) {
            while (true) spin.animateTo(spin.value + FullTurn, FernMotion.linear(SpinMillis))
        }
    }
    Canvas(Modifier.size(IconSize)) {
        val stroke = Stroke(width = 2.2f * size.width / IconGrid, cap = StrokeCap.Round)
        val unit = size.width / IconGrid
        val ring = (progress.value / RingShare).coerceIn(0f, 1f)
        val glyph = ((progress.value - RingShare) / (1f - RingShare)).coerceIn(0f, 1f)
        if (type == NoticeType.Loading) {
            drawArc(
                color,
                startAngle = spin.value - QuarterTurn,
                sweepAngle = LoadingSweep,
                useCenter = false,
                topLeft = Offset(RingInset * unit, RingInset * unit),
                size = Size(RingSize * unit, RingSize * unit),
                style = stroke
            )
        } else {
            drawArc(
                color,
                startAngle = -QuarterTurn,
                sweepAngle = FullTurn * ring,
                useCenter = false,
                topLeft = Offset(RingInset * unit, RingInset * unit),
                size = Size(RingSize * unit, RingSize * unit),
                style = stroke
            )
            glyphPaths(type, unit).forEach { drawPartial(it, glyph, color, stroke) }
        }
    }
}

// Each glyph is a few strokes on the icon's 24 x 24 grid: x0, y0, x1, y1, ... A zero-length stroke is a dot.
private val Glyphs: Map<NoticeType, List<FloatArray>> = mapOf(
    NoticeType.Success to listOf(floatArrayOf(7.9f, 12.4f, 10.9f, 15.4f, 16.2f, 9.4f)),
    NoticeType.Error to listOf(floatArrayOf(9f, 9f, 15f, 15f), floatArrayOf(15f, 9f, 9f, 15f)),
    NoticeType.Warning to listOf(floatArrayOf(12f, 7.5f, 12f, 13f), floatArrayOf(12f, 16.3f, 12f, 16.4f)),
    NoticeType.Info to listOf(floatArrayOf(12f, 8f, 12f, 8.1f), floatArrayOf(12f, 11f, 12f, 16.5f)),
)

private fun glyphPaths(type: NoticeType, unit: Float): List<Path> = Glyphs[type].orEmpty().map { points ->
    Path().apply {
        moveTo(points[0] * unit, points[1] * unit)
        for (i in 2 until points.size step 2) lineTo(points[i] * unit, points[i + 1] * unit)
    }
}

// Draws the first [fraction] of [path]'s length.
private fun DrawScope.drawPartial(path: Path, fraction: Float, color: Color, stroke: Stroke) {
    if (fraction <= 0f) return
    val measure = PathMeasure().apply { setPath(path, false) }
    val part = Path()
    measure.getSegment(0f, measure.length * fraction, part, startWithMoveTo = true)
    drawPath(part, color, style = stroke)
}

/** The time a notice has left, counted by the clock (not an animation, which "Remove animations" would end at once). */
@Stable
private class Countdown(val total: Long) {
    var left by mutableLongStateOf(total)

    /** 1 when it starts, 0 when it ends; read while drawing, so it never recomposes. */
    fun fraction(): Float = if (total == 0L) 0f else (left.toFloat() / total).coerceIn(0f, 1f)
}

/** Runs [countdown] and calls [onTimeout] when it ends. Stops while [paused] and while the app is not in front. */
@Composable
private fun CountdownEffect(countdown: Countdown, key: Long, paused: Boolean, onTimeout: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestTimeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(key, paused) {
        if (countdown.total == 0L || paused) return@LaunchedEffect
        // Not in front (another app, the screen off): nobody can read it, so the time doesn't run.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (countdown.left > 0) {
                delay(CountdownTickMillis)
                countdown.left -= CountdownTickMillis
            }
            latestTimeout()
        }
    }
}

// How long a notice stays; accessibility services may ask for longer. 0 = until dismissed.
private fun accessibleTimeout(accessibility: AccessibilityManager?, notice: Notice): Long =
    if (notice.timeoutMillis == 0L) {
        0L
    } else {
        accessibility?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = notice.timeoutMillis,
            containsIcons = true,
            containsText = true,
            containsControls = notice.hasAction,
        ) ?: notice.timeoutMillis
    }

// Horizontal offset of a swipe-dismissable element and the width it travels to leave.
private class SwipeDismissState(scope: CoroutineScope) {
    val offsetX = Animatable(0f)
    var widthPx = 0f
    var dragging by mutableStateOf(false)
    val drag = DraggableState { delta ->
        scope.launch { offsetX.snapTo(offsetX.value + delta) }
    }
}

// Follows a horizontal drag 1:1 and fades as it travels. On release the flick's projected
// landing point decides: past half the width it leaves (keeping the finger's velocity) and
// onDismissed runs; otherwise it springs back.
private fun Modifier.swipeToDismiss(
    state: SwipeDismissState,
    onDismissed: () -> Unit,
): Modifier = this
    .onSizeChanged { state.widthPx = it.width.toFloat() }
    .graphicsLayer {
        val width = state.widthPx
        translationX = state.offsetX.value
        val travelled = if (width > 0f) abs(state.offsetX.value) / width else 0f
        alpha = (1f - travelled).coerceIn(0f, 1f)
    }
    .draggable(
        orientation = Orientation.Horizontal,
        state = state.drag,
        onDragStarted = { state.dragging = true },
        onDragStopped = { velocity ->
            state.dragging = false
            val width = state.widthPx
            val projected = state.offsetX.value + FernMotion.projectedDistance(velocity)
            if (width > 0f && abs(projected) > width / 2f) {
                val direction = if (projected > 0f) 1f else -1f
                state.offsetX.animateTo(direction * width, FernMotion.Springs.surface(), velocity)
                onDismissed()
            } else {
                state.offsetX.animateTo(0f, FernMotion.Springs.surface(), velocity)
            }
        },
    )

private val ArrivalOffset = 48.dp
private val ShakeKick = 220.dp // per second
private val IconSize = 24.dp
private val CountdownHeight = 3.dp
private const val CountdownAlpha = 0.6f
private const val IconGrid = 24f
private const val RingInset = 3f
private const val RingSize = 18f
private const val ArrivalFade = 0.6f
private const val CrossStretch = 0.7f
private const val RollDistanceDivisor = 3
private const val ExitDistanceDivisor = 4
private const val IconDrawMillis = 350
private const val RingShare = 0.6f
private const val FullTurn = 360f
private const val QuarterTurn = 90f
private const val LoadingSweep = 100f
private const val SpinMillis = 800
