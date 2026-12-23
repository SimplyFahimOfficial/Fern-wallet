@file:Suppress("MagicNumber")

package com.fernwallet.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Small controls drawn as glass lenses (plan 6.4: a control whose background is its own content draws its lens
 * and captures nothing). None of them animates an amount: they select, switch or confirm.
 */

private fun FernPalette.isDark(): Boolean = this[ColorToken.Background].isDarkTone()
private const val TrackBorderAlpha = 0.6f

/**
 * Two to five short choices in one pill; the lens slides to the choice, or follows a finger across them.
 * [selected] should be one of [options] (an unknown value shows the first one selected); [onSelect] must change it.
 * Enter, Space and the D-pad centre select the focused option, a screen reader's click does too. Choosing the option
 * that is already selected never calls [onSelect], from touch, keyboard or an accessibility click.
 */
@Composable
fun <T> LensSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    // Nothing to choose from: draw nothing rather than fail on the first touch.
    if (options.isEmpty()) return
    val palette = FernTheme.palette
    val index = options.indexOf(selected).coerceAtLeast(0)
    val state = rememberLensSelectionState(index)
    val dark = palette.isDark()
    val inset = 4.dp
    // The pointer paths already ignore the selected option; keyboard and accessibility clicks must too, because an
    // owner reacts to every call (a save, an undo entry), not only to a change.
    val selectIfChanged = { i: Int, option: T -> if (i != index) onSelect(option) }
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
                    .lensFocusable { selectIfChanged(i, option) }
                    // One node per option: "Month, radio button, selected" instead of an empty button next to a label.
                    .semantics(mergeDescendants = true) {
                        role = Role.RadioButton
                        this.selected = i == index
                        onClick {
                            selectIfChanged(i, option)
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
    val brushes = rememberGlassBrushes()
    var dragStartedChecked by remember { mutableStateOf(checked) }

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
        // Display only (a row around it is the control) or disabled: still say on or off, with no action.
        Modifier.semantics {
            toggleableState = ToggleableState(checked)
            if (onCheckedChange != null) disabled()
        }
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
                    dragStartedChecked = currentChecked
                    dragging = true
                },
                onDragStopped = { velocity ->
                    val signed = if (rtl) -velocity else velocity
                    val projected = dragFraction + FernMotion.projectedDistance(signed) / travelPx
                    // Changed from elsewhere while the finger was down: that newer value wins over this drag.
                    val on = if (currentChecked != dragStartedChecked) currentChecked else projected > SwitchOnThreshold
                    progress.snapTo(dragFraction)
                    dragging = false
                    commit(on)
                    releases++
                    progress.animateTo(if (on) 1f else 0f, FernMotion.Springs.selection(), signed / travelPx)
                },
            )
            // Merged with the focus target inside, so the keyboard and a screen reader meet one node.
            .semantics(mergeDescendants = true) {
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
                .then(if (interactive) Modifier.lensFocusable { commit(!currentChecked) } else Modifier)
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
                        brushes = brushes,
                    )
                }
        )
    }
}

private val KnobFill = Color.White.copy(alpha = 0.97f)

private const val MaxDayColumns = 7
private const val MinDayColumns = 1
private val DayCellHeight = 48.dp
private val DayCellPadding = 8.dp
private const val HeldDayGrow = 1.2f

/**
 * Pick a day of the month from a grid of up to 7 columns. A tap sends the lens to that day with the selection
 * spring; a long press picks it up and it follows the finger until release (a plain drag still scrolls the form
 * around it). Blank cells after the last day are not days: tapping one does nothing, and dragging over one keeps the
 * last real day under the finger. [onSelect] must change [selected]. [describe] is each day's spoken name. Enter,
 * Space and the D-pad centre pick the focused day. With no days the picker draws nothing.
 *
 * The number of columns follows the room: a cell is never narrower than a 48 dp touch target or than the widest day
 * ("30") in the current font with some air around it, so a narrow window or a large font gives fewer, wider
 * columns (down to one, in a window narrower than two cells) and more rows, never clipped or wrapped digits.
 */
@Composable
fun LensDayPicker(
    selected: Int?,
    days: Int,
    onSelect: (Int) -> Unit,
    describe: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    if (days <= 0) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = dayColumns(days = days, availableWidth = maxWidth)
        DayGrid(selected, days, columns, onSelect, describe)
    }
}

/** How many columns fit [availableWidth] with every day in one piece, between [MinDayColumns] and [MaxDayColumns]. */
@Composable
private fun dayColumns(days: Int, availableWidth: Dp): Int {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widestDay = remember(measurer, style, density, days) {
        (1..days).maxOf { measurer.measure(it.toString(), style, softWrap = false, maxLines = 1).size.width }
    }
    return with(density) {
        val cell = max(DayCellHeight.toPx(), widestDay + DayCellPadding.toPx())
        (availableWidth.toPx() / cell).toInt().coerceIn(MinDayColumns, MaxDayColumns)
    }
}

@Suppress("CyclomaticComplexMethod", "LongMethod", "ComplexCondition")
@Composable
private fun DayGrid(
    selected: Int?,
    days: Int,
    columns: Int,
    onSelect: (Int) -> Unit,
    describe: (Int) -> String,
) {
    val palette = FernTheme.palette
    val view = LocalView.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val dark = palette.isDark()
    val scope = rememberCoroutineScope()
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    val minRowHeight = with(androidx.compose.ui.platform.LocalDensity.current) { DayCellHeight.toPx() }
    val rows = (days + columns - 1) / columns
    // The grid's real size, not an assumed cell size: rows grow with the font size, and the lens and the touches
    // have to follow the cells that are drawn.
    val cellWidth = gridSize.width / columns.toFloat()
    val cellHeight = if (gridSize.height > 0) gridSize.height / rows.toFloat() else minRowHeight
    val centre = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val lift = remember { Animatable(0f) }
    var placed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragAt by remember { mutableStateOf(Offset.Zero) }
    var hovered by remember { mutableIntStateOf(0) }
    var dragStartedAt by remember { mutableStateOf<Int?>(null) }
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)

    fun centreOf(day: Int, width: Float, height: Float): Offset {
        val col = (day - 1) % columns
        val shown = if (rtl) columns - 1 - col else col
        return Offset((shown + 0.5f) * width, ((day - 1) / columns + 0.5f) * height)
    }

    // 0 for a blank cell (after the last day).
    fun dayAt(at: Offset): Int {
        val shown = (at.x / cellWidth).toInt().coerceIn(0, columns - 1)
        val col = if (rtl) columns - 1 - shown else shown
        val row = (at.y / cellHeight).toInt().coerceIn(0, rows - 1)
        return (row * columns + col + 1).takeIf { it <= days } ?: 0
    }

    LaunchedEffect(selected, gridSize, days) {
        val day = selected
        if (day != null && day in 1..days && cellWidth > 0f && !dragging) {
            val target = centreOf(day, cellWidth, cellHeight)
            if (placed) centre.animateTo(target, FernMotion.Springs.selection()) else centre.snapTo(target)
            placed = true
        } else if (day == null) {
            placed = false
        }
    }
    LaunchedEffect(dragging) {
        val spec = if (dragging) FernMotion.Springs.press<Float>() else FernMotion.Springs.release()
        lift.animateTo(if (dragging) 1f else 0f, spec)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { gridSize = it }
            .glassLens(
                fill = palette[ColorToken.Elevated],
                dark = dark,
                lift = { lift.value },
                rect = {
                    // The node's own size, not the measured state: the first frame is already right.
                    val drawCell = size.width / columns
                    val drawRow = size.height / rows
                    val day = selected
                    if (drawCell <= 0f || drawRow <= 0f || (day == null && !dragging) ||
                        (day != null && day !in 1..days && !dragging)
                    ) {
                        null
                    } else {
                        // Until first placed the spring sits at 0,0: use the day's own cell (no flash).
                        val c = when {
                            dragging -> dragAt
                            placed -> centre.value
                            else -> centreOf(day!!, drawCell, drawRow)
                        }
                        val base = min(drawCell, drawRow) - 8.dp.toPx()
                        val grow = 1f + (HeldDayGrow - 1f) * lift.value.coerceIn(0f, 1f)
                        val v = if (MotionPreferences.reduceMotion || dragging) {
                            0f
                        } else {
                            FernMotion.velocityStretch(centre.velocity.x + centre.velocity.y)
                        }
                        val alongX = abs(centre.velocity.x) >= abs(centre.velocity.y)
                        val w = base * grow * (if (alongX) 1f + v else 1f - 0.7f * v)
                        val h = base * grow * (if (alongX) 1f - 0.7f * v else 1f + v)
                        Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
                    }
                },
            )
            .pointerInput(days, columns, cellWidth, cellHeight, rtl) {
                detectTapGestures { at ->
                    val day = dayAt(at)
                    if (day != 0 && day != currentSelected) {
                        FernHaptics.detent(view)
                        currentOnSelect(day)
                    }
                }
            }
            .pointerInput(days, columns, cellWidth, cellHeight, rtl) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { at ->
                        dragAt = at.clampTo(gridSize.width.toFloat(), gridSize.height.toFloat())
                        // 0 while the finger is on a blank cell: nothing is picked until it reaches a real day.
                        hovered = dayAt(dragAt)
                        dragStartedAt = currentSelected
                        FernHaptics.gestureCommit(view)
                        scope.launch { centre.snapTo(dragAt) }
                        dragging = true
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragAt = change.position.clampTo(gridSize.width.toFloat(), gridSize.height.toFloat())
                        // A blank cell keeps the last real day under the finger.
                        val over = dayAt(dragAt)
                        if (over != 0 && over != hovered) {
                            hovered = over
                            FernHaptics.detent(view)
                        }
                    },
                    onDragEnd = {
                        val from = dragAt
                        val day = hovered
                        // Changed from elsewhere while the finger was down, or never reached a real day: this drag
                        // picks nothing and the lens goes back to where the selection is.
                        val keep = day == 0 || currentSelected != dragStartedAt
                        scope.launch {
                            centre.snapTo(from)
                            dragging = false
                            if (!keep && day != currentSelected) currentOnSelect(day)
                            val settleOn = if (keep) currentSelected else day
                            settleOn?.let {
                                centre.animateTo(centreOf(it, cellWidth, cellHeight), FernMotion.Springs.selection())
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            centre.snapTo(dragAt)
                            dragging = false
                            currentSelected?.let {
                                centre.animateTo(centreOf(it, cellWidth, cellHeight), FernMotion.Springs.selection())
                            }
                        }
                    },
                )
            },
    ) {
        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until columns) {
                    val day = row * columns + col + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = DayCellHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (day <= days) {
                            val description = describe(day)
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minWidth = DayCellHeight, minHeight = DayCellHeight)
                                    .lensFocusable { currentOnSelect(day) }
                                    .semantics(mergeDescendants = true) {
                                        role = Role.RadioButton
                                        this.selected = day == selected
                                        contentDescription = description
                                        onClick {
                                            currentOnSelect(day)
                                            true
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = day.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette[ColorToken.TextPrimary],
                                    // One line for every day, so every row has the same height (the touches and the
                                    // lens divide the grid into equal rows).
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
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
 * back. For something a stray tap must not trigger.
 *
 * Only a finger that is lifted past 90 % confirms, and only after a slide that covered the track by itself: every
 * gesture starts at the beginning, so what an earlier cancelled or short one left behind (the lens may still be
 * springing back) counts for nothing. A gesture the system cancels (a call, a parent taking the
 * touch, the screen turning off) never does, however far the lens had come: it springs back. Assistive services and
 * keyboards (Enter, Space, the D-pad centre) get one explicit action instead of the gesture; a disabled slide
 * exposes none. [onConfirm] runs once per slide; after a short hold the lens returns so a failed action can be
 * tried again.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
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
    val brushes = rememberGlassBrushes()
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var width by remember { mutableFloatStateOf(0f) }
    // Counts the finger gestures. What a gesture leaves to do afterwards (the spring back, the confirm) only runs
    // if no newer gesture has started, so an old one can never act on, or finish under, a new one.
    var gesture by remember { mutableIntStateOf(0) }
    val currentConfirm by rememberUpdatedState(onConfirm)
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thumb = with(density) { (SlideHeight - SlideInset * 2).toPx() }
    val travel = max(width - thumb - 2 * with(density) { SlideInset.toPx() }, 1f)

    fun confirm() {
        if (busy || !enabled) return
        busy = true
        scope.launch {
            try {
                FernHaptics.success(view)
                progress.animateTo(1f, FernMotion.Springs.surface())
                currentConfirm()
                delay(ConfirmHoldMillis)
                armed = false
                progress.animateTo(0f, FernMotion.Springs.surface())
            } finally {
                // Also when the action threw or this composition left: never stay busy or filled.
                busy = false
                armed = false
                withContext(NonCancellable) { progress.snapTo(0f) }
            }
        }
    }

    fun springBack() {
        val from = dragFraction
        val mine = gesture
        scope.launch {
            if (mine != gesture) return@launch
            progress.snapTo(from)
            dragging = false
            armed = false
            progress.animateTo(0f, FernMotion.Springs.release())
        }
    }

    // Every gesture starts at the beginning of the track, whatever the lens is doing: coming back from a cancelled or
    // too short slide, it is cut off and put at the start, so one slide has to cover the whole track by itself.
    fun startGesture() {
        gesture++
        dragFraction = 0f
        armed = false
        dragging = true
        scope.launch { progress.snapTo(0f) }
    }

    fun slideBy(delta: Float) {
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
            .lensFocusable(enabled) { confirm() }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (enabled) {
                    onClick(label) {
                        confirm()
                        true
                    }
                } else {
                    disabled()
                }
            }
            .then(
                if (!enabled || busy) {
                    Modifier
                } else {
                    // A real pointer release confirms; a cancellation only springs back (never confirms).
                    Modifier.pointerInput(travel, rtl) {
                        detectHorizontalDragGestures(
                            onDragStart = { startGesture() },
                            onDragEnd = {
                                if (dragFraction >= ConfirmAt) {
                                    val from = dragFraction
                                    val mine = gesture
                                    scope.launch {
                                        if (mine != gesture) return@launch
                                        progress.snapTo(from)
                                        dragging = false
                                        confirm()
                                    }
                                } else {
                                    springBack()
                                }
                            },
                            onDragCancel = { springBack() },
                            onHorizontalDrag = { change, delta ->
                                change.consume()
                                slideBy(delta)
                            },
                        )
                    }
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
                drawGlassLens(
                    lens,
                    fill = palette[ColorToken.Elevated],
                    dark = dark,
                    lift = if (dragging) 1f else 0f,
                    brushes = brushes,
                )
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
