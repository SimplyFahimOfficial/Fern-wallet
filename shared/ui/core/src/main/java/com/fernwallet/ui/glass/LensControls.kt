@file:Suppress("MagicNumber")

package com.fernwallet.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Small controls drawn as glass lenses (plan 6.4: a control whose background is its own content draws its lens
 * and captures nothing). None of them animates an amount: they select, switch or confirm.
 */

private fun FernPalette.isDark(): Boolean = this[ColorToken.Background].isDarkTone()
private const val TrackBorderAlpha = 0.6f

/** Two to five short choices in one pill; the lens slides to the choice, or follows a finger across them. */
@Composable
fun <T> LensSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val palette = FernTheme.palette
    val index = options.indexOf(selected).coerceAtLeast(0)
    val state = rememberLensSelectionState(index)
    val dark = palette.isDark()
    val inset = 4.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .lensTrack(state)
            .background(palette[ColorToken.Card], CircleShape)
            .border(1.dp, palette[ColorToken.Outline].copy(alpha = TrackBorderAlpha), CircleShape)
            .glassLens(
                fill = palette[ColorToken.Elevated],
                dark = dark,
                lift = { state.lift.value },
                rect = { state.rect(size.height, inset.toPx()) },
            )
            .lensSelectable(state, index, options.size, { onSelect(options[it]) }),
    ) {
        options.forEachIndexed { i, option ->
            val text = label(option)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .lensSegment(state, i, options.size)
                    // One node per option: "Month, radio button, selected" instead of an empty button next to a label.
                    .semantics(mergeDescendants = true) {
                        role = Role.RadioButton
                        this.selected = i == index
                        onClick {
                            onSelect(option)
                            true
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette[ColorToken.TextPrimary],
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

private val SwitchTrackWidth = 52.dp
private val SwitchTrackHeight = 32.dp
private val SwitchKnob = 24.dp
private val SwitchInset = 4.dp
private const val HeldKnobWidth = 1.45f
private const val HeldKnobHeight = 1.15f
private const val SwitchOnThreshold = 0.5f

/**
 * An on/off switch whose knob is a glass lens: it swells while held, follows a finger across the track and
 * stretches a little with its speed. With a null [onCheckedChange] it only shows the state (a row around it
 * does the toggling), like Material's Switch.
 */
@Suppress("CyclomaticComplexMethod", "LongMethod")
@Composable
fun LensSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = FernTheme.palette
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = palette.isDark()
    val progress = remember { Animatable(if (checked) 1f else 0f) }
    val lift = remember { Animatable(0f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var releases by remember { mutableIntStateOf(0) }
    val currentChecked by rememberUpdatedState(checked)
    val currentChange by rememberUpdatedState(onCheckedChange)
    val interactive = onCheckedChange != null && enabled

    LaunchedEffect(checked, releases) {
        if (!dragging) progress.animateTo(if (checked) 1f else 0f, FernMotion.Springs.selection())
    }
    val held = pressed || dragging
    LaunchedEffect(held) {
        lift.animateTo(if (held) 1f else 0f, if (held) FernMotion.Springs.press() else FernMotion.Springs.release())
    }

    val trackOff = palette[ColorToken.Elevated]
    val trackOn = palette[ColorToken.Accent]
    val outline = palette[ColorToken.Outline]
    val travelPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        (SwitchTrackWidth - SwitchInset * 2 - SwitchKnob).toPx()
    }

    fun commit(value: Boolean) {
        if (value == currentChecked) return
        FernHaptics.toggle(view, value)
        currentChange?.invoke(value)
    }

    val gestures = if (!interactive) {
        Modifier
    } else {
        val drag = rememberDraggableState { delta ->
            dragFraction = (dragFraction + (if (rtl) -delta else delta) / travelPx).coerceIn(0f, 1f)
        }
        Modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        commit(!currentChecked)
                        releases++
                    },
                )
            }
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                onDragStarted = {
                    dragFraction = progress.value.coerceIn(0f, 1f)
                    dragging = true
                },
                onDragStopped = { velocity ->
                    val signed = if (rtl) -velocity else velocity
                    val projected = dragFraction + FernMotion.projectedDistance(signed) / travelPx
                    val on = projected > SwitchOnThreshold
                    progress.snapTo(dragFraction)
                    dragging = false
                    commit(on)
                    releases++
                    progress.animateTo(if (on) 1f else 0f, FernMotion.Springs.selection(), signed / travelPx)
                },
            )
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                onClick {
                    commit(!currentChecked)
                    true
                }
            }
    }

    Box(
        modifier = modifier
            .then(if (interactive) Modifier.minimumInteractiveComponentSize() else Modifier)
            .then(gestures),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(SwitchTrackWidth, SwitchTrackHeight)
                .drawBehind {
                    val p = (if (dragging) dragFraction else progress.value).coerceIn(0f, 1f)
                    val radius = size.height / 2f
                    drawRoundRect(
                        color = lerp(trackOff, trackOn, p),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                    )
                    drawRoundRect(
                        color = outline.copy(alpha = 0.7f * (1f - p)),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                        style = Stroke(1.dp.toPx()),
                    )
                    val heldNow = lift.value.coerceIn(0f, 1f)
                    val stretch = if (MotionPreferences.reduceMotion || dragging) {
                        0f
                    } else {
                        FernMotion.velocityStretch(progress.velocity * travelPx)
                    }
                    val knobW = SwitchKnob.toPx() * (1f + (HeldKnobWidth - 1f) * heldNow) * (1f + stretch)
                    val knobH = SwitchKnob.toPx() * (1f + (HeldKnobHeight - 1f) * heldNow) * (1f - 0.7f * stretch)
                    val start = SwitchInset.toPx() + SwitchKnob.toPx() / 2f
                    val cx = start + travelPx * (if (rtl) 1f - p else p)
                    drawGlassLens(
                        rect = Rect(
                            cx - knobW / 2f,
                            size.height / 2f - knobH / 2f,
                            cx + knobW / 2f,
                            size.height / 2f + knobH / 2f
                        ),
                        fill = KnobFill,
                        dark = dark,
                        lift = heldNow,
                    )
                }
        )
    }
}

private val KnobFill = Color.White.copy(alpha = 0.97f)

private const val DayColumns = 7
private val DayCellHeight = 48.dp
private const val HeldDayGrow = 1.2f

/**
 * Pick a day of the month from a 7-column grid. A tap sends the lens to that day with the selection spring; a
 * long press picks it up and it follows the finger until release (a plain drag still scrolls the form around it).
 * [onSelect] must change [selected]. [describe] is each day's spoken name.
 */
@Suppress("CyclomaticComplexMethod", "LongMethod")
@Composable
fun LensDayPicker(
    selected: Int?,
    days: Int,
    onSelect: (Int) -> Unit,
    describe: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    val palette = FernTheme.palette
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = palette.isDark()
    val scope = rememberCoroutineScope()
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    val cellHeight = with(androidx.compose.ui.platform.LocalDensity.current) { DayCellHeight.toPx() }
    val cellWidth = gridSize.width / DayColumns.toFloat()
    val rows = (days + DayColumns - 1) / DayColumns
    val centre = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val lift = remember { Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    var hovered by remember { mutableIntStateOf(0) }
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)

    fun centreOf(day: Int, width: Float = cellWidth): Offset {
        val col = (day - 1) % DayColumns
        val shown = if (rtl) DayColumns - 1 - col else col
        return Offset((shown + 0.5f) * width, ((day - 1) / DayColumns + 0.5f) * cellHeight)
    }

    fun dayAt(at: Offset): Int {
        val shown = (at.x / cellWidth).toInt().coerceIn(0, DayColumns - 1)
        val col = if (rtl) DayColumns - 1 - shown else shown
        val row = (at.y / cellHeight).toInt().coerceIn(0, rows - 1)
        return (row * DayColumns + col + 1).coerceAtMost(days)
    }

    LaunchedEffect(selected, gridSize, days) {
        val day = selected
        if (day != null && cellWidth > 0f && !dragging) {
            if (placed) {
                centre.animateTo(
                    centreOf(day),
                    FernMotion.Springs.selection()
                )
            } else {
                centre.snapTo(centreOf(day))
            }
            placed = true
        } else if (day == null) {
            placed = false
        }
    }
    LaunchedEffect(dragging) {
        lift.animateTo(
            if (dragging) 1f else 0f,
            if (dragging) FernMotion.Springs.press() else FernMotion.Springs.release()
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { gridSize = it }
            .glassLens(
                fill = palette[ColorToken.Elevated],
                dark = dark,
                lift = { lift.value },
                rect = {
                    // The node's own width, not the measured state: the first frame is already right.
                    val drawCell = size.width / DayColumns
                    if (drawCell <= 0f || (selected == null && !dragging)) {
                        null
                    } else {
                        // Until first placed the spring sits at 0,0: use the day's own cell (no flash).
                        val c = when {
                            dragging -> dragAt
                            placed -> centre.value
                            else -> centreOf(selected!!, size.width / DayColumns)
                        }
                        val base = min(drawCell, cellHeight) - 8.dp.toPx()
                        val grow = 1f + (HeldDayGrow - 1f) * lift.value.coerceIn(0f, 1f)
                        val v = if (MotionPreferences.reduceMotion || dragging) {
                            0f
                        } else {
                            FernMotion.velocityStretch(
                            centre.velocity.x + centre.velocity.y
                        )
                        }
                        val alongX = abs(centre.velocity.x) >= abs(centre.velocity.y)
                        val w = base * grow * (if (alongX) 1f + v else 1f - 0.7f * v)
                        val h = base * grow * (if (alongX) 1f - 0.7f * v else 1f + v)
                        Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
                    }
                },
            )
            .pointerInput(days, cellWidth, rtl) {
                detectTapGestures { at ->
                    val day = dayAt(at)
                    if (day != currentSelected) {
                        FernHaptics.detent(view)
                        currentOnSelect(day)
                    }
                }
            }
            .pointerInput(days, cellWidth, rtl) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { at ->
                        dragAt = at.clampTo(gridSize.width.toFloat(), cellHeight * rows)
                        hovered = dayAt(dragAt)
                        FernHaptics.gestureCommit(view)
                        scope.launch { centre.snapTo(dragAt) }
                        dragging = true
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragAt = change.position.clampTo(gridSize.width.toFloat(), cellHeight * rows)
                        val over = dayAt(dragAt)
                        if (over != hovered) {
                            hovered = over
                            FernHaptics.detent(view)
                        }
                    },
                    onDragEnd = {
                        val from = dragAt
                        scope.launch {
                            centre.snapTo(from)
                            dragging = false
                            if (hovered != currentSelected) currentOnSelect(hovered)
                            centre.animateTo(centreOf(hovered), FernMotion.Springs.selection())
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            centre.snapTo(dragAt)
                            dragging = false
                            currentSelected?.let { centre.animateTo(centreOf(it), FernMotion.Springs.selection()) }
                        }
                    },
                )
            },
    ) {
        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until DayColumns) {
                    val day = row * DayColumns + col + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = DayCellHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (day <= days) {
                            val description = describe(day)
                            Text(
                                text = day.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = palette[ColorToken.TextPrimary],
                                modifier = Modifier.semantics {
                                    role = Role.RadioButton
                                    this.selected = day == selected
                                    contentDescription = description
                                    onClick {
                                        currentOnSelect(day)
                                        true
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Offset.clampTo(width: Float, height: Float): Offset =
    Offset(x.coerceIn(0f, width), y.coerceIn(0f, height))

private val SlideHeight = 56.dp
private val SlideInset = 4.dp
private const val ConfirmAt = 0.9f
private const val ConfirmHoldMillis = 700L

/**
 * Drag the lens to the end to run one deliberate action ([modifier] sets the width); let go early and it springs
 * back. For something a stray tap must not trigger. Assistive services get a normal click action instead of
 * the gesture.
 * [onConfirm] runs once per slide; after a short hold the lens returns so a failed action can be tried again.
 */
@Suppress("LongMethod")
@Composable
fun SlideToConfirm(
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = FernTheme.palette[ColorToken.Accent],
) {
    val palette = FernTheme.palette
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = palette.isDark()
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var width by remember { mutableFloatStateOf(0f) }
    val currentConfirm by rememberUpdatedState(onConfirm)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumb = with(density) { (SlideHeight - SlideInset * 2).toPx() }
    val travel = max(width - thumb - 2 * with(density) { SlideInset.toPx() }, 1f)

    fun confirm() {
        if (busy || !enabled) return
        busy = true
        scope.launch {
            FernHaptics.success(view)
            progress.animateTo(1f, FernMotion.Springs.surface())
            currentConfirm()
            delay(ConfirmHoldMillis)
            armed = false
            progress.animateTo(0f, FernMotion.Springs.surface())
            busy = false
        }
    }

    val drag = rememberDraggableState { delta ->
        dragFraction = (dragFraction + (if (rtl) -delta else delta) / travel).coerceIn(0f, 1f)
        val past = dragFraction >= ConfirmAt
        if (past != armed) {
            armed = past
            if (past) FernHaptics.gestureCommit(view) else FernHaptics.detent(view)
        }
    }
    val track = color.copy(alpha = 0.16f)
    val ink = palette[ColorToken.TextPrimary]
    Box(
        modifier = modifier
            .height(SlideHeight)
            .onSizeChanged { width = it.width.toFloat() }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                onClick(label) {
                    confirm()
                    true
                }
            }
            .then(
                if (!enabled) {
                    Modifier
                } else {
                    Modifier.draggable(
                        state = drag,
                        orientation = Orientation.Horizontal,
                        enabled = !busy,
                        onDragStarted = {
                            dragFraction = progress.value.coerceIn(0f, 1f)
                            armed = false
                            dragging = true
                        },
                        onDragStopped = {
                            progress.snapTo(dragFraction)
                            dragging = false
                            if (dragFraction >= ConfirmAt) {
                                confirm()
                            } else {
                                progress.animateTo(0f, FernMotion.Springs.release())
                            }
                        },
                    )
                }
            )
            .drawBehind {
                val p = (if (dragging) dragFraction else progress.value).coerceIn(0f, 1f)
                val radius = size.height / 2f
                val corner = androidx.compose.ui.geometry.CornerRadius(radius)
                drawRoundRect(track, cornerRadius = corner)
                val inset = SlideInset.toPx()
                // The node's own width, not the measured state, so the first frame already has the thumb at its start.
                val drawTravel = max(size.width - thumb - inset * 2, 1f)
                val offset = drawTravel * (if (rtl) 1f - p else p)
                val left = inset + offset
                // The filled part grows with the thumb, from the start edge to the thumb's far edge.
                val fillEdge = if (rtl) left else 0f
                val fillWidth = if (rtl) size.width - left else left + thumb
                drawRoundRect(color.copy(alpha = 0.28f), Offset(fillEdge, 0f), Size(fillWidth, size.height), corner)
                val lens = Rect(left, inset, left + thumb, inset + thumb)
                drawGlassLens(lens, fill = palette[ColorToken.Elevated], dark = dark, lift = if (dragging) 1f else 0f)
                val mid = lens.center
                val reach = thumb * 0.14f
                val dir = if (rtl) -1f else 1f
                val stroke = 2.dp.toPx()
                drawLine(
                    ink,
                    Offset(mid.x - reach * dir, mid.y - reach * 1.3f),
                    Offset(mid.x + reach * dir, mid.y),
                    stroke,
                    StrokeCap.Round
                )
                drawLine(
                    ink,
                    Offset(mid.x + reach * dir, mid.y),
                    Offset(mid.x - reach * dir, mid.y + reach * 1.3f),
                    stroke,
                    StrokeCap.Round
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = ink,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .padding(horizontal = SlideHeight)
                .graphicsLayer {
                    // The label fades out as the lens reaches it, so it is never read through the thumb.
                    alpha = 1f - ((if (dragging) dragFraction else progress.value) * 1.6f).coerceIn(0f, 1f)
                },
        )
    }
}
