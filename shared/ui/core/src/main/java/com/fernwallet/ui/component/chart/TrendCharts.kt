@file:Suppress("MagicNumber", "ReturnCount")

package com.fernwallet.ui.component.chart

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import kotlin.math.abs

/** One line of [TrendLineChart], oldest value first. */
@Immutable
class ChartLine(val values: List<Double>, val color: Color, val strokeWidth: Dp = 2.dp)

/**
 * Values that move from the previous data to the new ones in [FernMotion.Duration.Medium] with the standard
 * easing (MOT-06): lines morph, bars grow from the baseline for a month that wasn't there. The two lists are
 * lined up by their latest value, so changing 6 months to 12 keeps the recent months in place. With "Remove
 * animations" (or the user's reduced motion) the new data is on screen at once, with no blank frame either way.
 *
 * A chart holds one with `remember { ChartMotion(values) }`, runs [ChartMotionEffect] and reads [current] while
 * drawing, so a frame of the motion redraws the chart without recomposing it.
 */
@Stable
class ChartMotion(initial: List<List<Double>>) {
    private var from by mutableStateOf(initial)
    private var target by mutableStateOf(initial)
    private val progress = Animatable(1f)

    /** The values to draw now. */
    fun current(): List<List<Double>> = lerpAll(from, target, progress.value)

    suspend fun moveTo(values: List<List<Double>>) {
        if (values == target) return
        // Start where the picture is now, so a change in the middle of a change doesn't jump.
        from = lerpAll(from, target, progress.value)
        target = values
        if (MotionPreferences.reduceMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, FernMotion.standard(FernMotion.Duration.Medium))
        }
    }
}

/** Moves [motion] to [values] whenever they change. */
@Composable
fun ChartMotionEffect(motion: ChartMotion, values: List<List<Double>>) {
    LaunchedEffect(values) { motion.moveTo(values) }
}

internal fun lerpAll(from: List<List<Double>>, to: List<List<Double>>, t: Float): List<List<Double>> =
    to.mapIndexed { line, new ->
        val old = from.getOrNull(line).orEmpty()
        List(new.size) { i ->
            // aligned on the latest value; what had no older value grows from zero
            val before = old.getOrNull(old.size - new.size + i) ?: 0.0
            before + (new[i] - before) * t
        }
    }

/**
 * Net worth, assets and liabilities over the months (NEW-03). Touch or drag picks a month ([onSelect]); the
 * caller shows that month's numbers next to it. For TalkBack the chart reads [summary] and offers
 * "previous" and "next" month as actions; the screen also lists every month as text.
 */
@Composable
fun TrendLineChart(
    lines: List<ChartLine>,
    xLabels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    summary: String,
    selectedDescription: String,
    previousLabel: String,
    nextLabel: String,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
) {
    val values = lines.map { it.values }
    val motion = remember { ChartMotion(values) }
    ChartMotionEffect(motion, values)
    val palette = FernTheme.palette
    val axis = palette[ColorToken.Outline]
    val text = palette[ColorToken.TextSecondary]
    val marker = palette[ColorToken.TextPrimary]
    val measurer = rememberTextMeasurer()
    val count = xLabels.size
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .chartSemantics(summary, selectedDescription, selected, count, previousLabel, nextLabel, onSelect)
            .pickMonth(count, startPadding = PlotStart, endPadding = PlotEnd, onSelect = onSelect),
    ) {
        val animated = motion.current()
        val all = animated.flatten()
        val high = maxOf(all.maxOrNull() ?: 0.0, 0.0)
        val low = minOf(all.minOrNull() ?: 0.0, 0.0)
        val span = (high - low).takeIf { it > 0 } ?: 1.0
        val left = PlotStart.toPx()
        val right = size.width - PlotEnd.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        fun x(i: Int) = if (count <= 1) (left + right) / 2 else left + (right - left) * i / (count - 1)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - low) / span)).toFloat()

        drawLine(axis, Offset(left, y(0.0)), Offset(right, y(0.0)), strokeWidth = 1.dp.toPx())
        label(measurer, format(high), text, Offset(0f, top - 6.dp.toPx()))
        if (low < 0) label(measurer, format(low), text, Offset(0f, bottom - 8.dp.toPx()))
        xTicks(measurer, xLabels, text, ::x, bottom + 4.dp.toPx())

        animated.forEachIndexed { index, values ->
            val line = lines.getOrNull(index) ?: return@forEachIndexed
            if (values.size == 1) {
                drawCircle(line.color, line.strokeWidth.toPx() * 1.5f, Offset(x(0), y(values[0])))
            } else {
                val path = Path()
                values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
                drawPath(path, line.color, style = Stroke(line.strokeWidth.toPx(), cap = StrokeCap.Round))
            }
        }
        if (selected in 0 until count) {
            drawLine(marker.copy(alpha = 0.4f), Offset(x(selected), top), Offset(x(selected), bottom), 1.dp.toPx())
            animated.forEachIndexed { index, values ->
                val color = lines.getOrNull(index)?.color ?: return@forEachIndexed
                values.getOrNull(selected)?.let { drawCircle(color, 5.dp.toPx(), Offset(x(selected), y(it))) }
            }
        }
    }
}

/**
 * Income against expenses per month (NEW-03): two bars a month from one baseline, the same scale for both.
 * More than [FitMonths] months scroll sideways, starting at the latest. Tap picks a month, as in the line chart.
 */
@Composable
fun TrendBarChart(
    income: List<Double>,
    expenses: List<Double>,
    xLabels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    summary: String,
    selectedDescription: String,
    previousLabel: String,
    nextLabel: String,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
) {
    val values = listOf(income, expenses)
    val motion = remember { ChartMotion(values) }
    ChartMotionEffect(motion, values)
    val palette = FernTheme.palette
    val incomeColor = palette[ColorToken.Income]
    // Cash flow: money in is green and money out is red, whatever the calmer colour other charts use for expenses.
    val expenseColor = palette[ColorToken.Expense]
    val axis = palette[ColorToken.Outline]
    val text = palette[ColorToken.TextSecondary]
    val marker = palette[ColorToken.TextPrimary]
    val measurer = rememberTextMeasurer()
    val count = xLabels.size
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scrolls = count > FitMonths
        val width = if (scrolls) GroupWidth * count else maxWidth
        val scroll = rememberScrollState()
        LaunchedEffect(count, scrolls) { if (scrolls) scroll.scrollTo(scroll.maxValue) }
        Canvas(
            modifier = Modifier
                .then(if (scrolls) Modifier.horizontalScroll(scroll) else Modifier)
                .width(width)
                .height(height)
                .chartSemantics(summary, selectedDescription, selected, count, previousLabel, nextLabel, onSelect)
                .pickMonth(count, 0.dp, 0.dp, onSelect, drag = !scrolls, bars = true),
        ) {
            val animated = motion.current()
            val high = maxOf(animated.flatten().maxOrNull() ?: 0.0, 0.0).takeIf { it > 0 } ?: 1.0
            val top = 16.dp.toPx()
            val bottom = size.height - 24.dp.toPx()
            val slot = size.width / maxOf(count, 1)
            fun h(v: Double) = ((bottom - top) * (v / high)).toFloat()
            drawLine(axis, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())
            if (selected in 0 until count) {
                drawRect(marker.copy(alpha = 0.08f), Offset(slot * selected, top), Size(slot, bottom - top))
            }
            if (!scrolls || scroll.value == 0) label(measurer, format(high), text, Offset(2.dp.toPx(), 0f))
            val bar = minOf(slot * 0.32f, 14.dp.toPx())
            repeat(count) { i ->
                val centre = slot * i + slot / 2
                animated.getOrNull(0)?.getOrNull(i)?.let {
                    drawRect(incomeColor, Offset(centre - bar - 1.dp.toPx(), bottom - h(it)), Size(bar, h(it)))
                }
                animated.getOrNull(1)?.getOrNull(i)?.let {
                    drawRect(expenseColor, Offset(centre + 1.dp.toPx(), bottom - h(it)), Size(bar, h(it)))
                }
            }
            xTicks(
                measurer,
                xLabels,
                text,
                { slot * it + slot / 2 },
                bottom + 4.dp.toPx(),
                every = if (scrolls) 1 else null
            )
        }
    }
}

private val PlotStart = 44.dp
private val PlotEnd = 12.dp
private val GroupWidth = 40.dp

/** Up to this many months the bars share the screen width; beyond it they scroll. */
const val FitMonths = 12

private fun Modifier.chartSemantics(
    summary: String,
    selectedDescription: String,
    selected: Int,
    count: Int,
    previousLabel: String,
    nextLabel: String,
    onSelect: (Int) -> Unit,
): Modifier = semantics {
    contentDescription = summary
    stateDescription = selectedDescription
    customActions = listOf(
        CustomAccessibilityAction(previousLabel) {
            if (selected > 0) onSelect(selected - 1)
            selected > 0
        },
        CustomAccessibilityAction(nextLabel) {
            if (selected < count - 1) onSelect(selected + 1)
            selected < count - 1
        },
    )
}

/** Tap, or drag along, to choose the nearest month. [bars]: every month owns an equal slot of the width. */
private fun Modifier.pickMonth(
    count: Int,
    startPadding: Dp,
    endPadding: Dp,
    onSelect: (Int) -> Unit,
    drag: Boolean = true,
    bars: Boolean = false,
): Modifier = this
    .pointerInput(count, bars) {
        detectTapGestures { onSelect(monthAt(it.x, size.width, count, startPadding.toPx(), endPadding.toPx(), bars)) }
    }
    .pointerInput(count, bars, drag) {
        if (drag) {
            detectHorizontalDragGestures { change, _ ->
                onSelect(monthAt(change.position.x, size.width, count, startPadding.toPx(), endPadding.toPx(), bars))
            }
        }
    }

internal fun monthAt(x: Float, width: Int, count: Int, startPadding: Float, endPadding: Float, bars: Boolean): Int {
    if (count <= 1) return 0
    if (bars) return (x / (width / count.toFloat())).toInt().coerceIn(0, count - 1)
    val left = startPadding
    val right = width - endPadding
    if (right <= left) return 0
    return ((x - left) / ((right - left) / (count - 1)) + 0.5f).toInt().coerceIn(0, count - 1)
}

private fun DrawScope.label(measurer: TextMeasurer, text: String, color: Color, at: Offset): Unit =
    drawText(measurer, text, at, TextStyle(fontSize = 11.sp, color = color))

/** The first, last and a few between, so no two labels touch. */
private fun DrawScope.xTicks(
    measurer: TextMeasurer,
    labels: List<String>,
    color: Color,
    x: (Int) -> Float,
    y: Float,
    every: Int? = null,
) {
    if (labels.isEmpty()) return
    val step = every ?: maxOf(1, Math.ceil(labels.size * 44.dp.toPx() / size.width.toDouble()).toInt())
    for (i in labels.indices.reversed()) {
        if ((labels.size - 1 - i) % step != 0) continue
        val layout = measurer.measure(labels[i], TextStyle(fontSize = 11.sp, color = color))
        val left = (x(i) - layout.size.width / 2f).coerceIn(0f, maxOf(0f, size.width - layout.size.width))
        drawText(layout, topLeft = Offset(left, y))
    }
}

/** 1.2k, 3.4M: amounts short enough for an axis. */
fun compactAmount(value: Double): String {
    val magnitude = abs(value)
    val (scaled, suffix) = when {
        magnitude >= 1_000_000_000 -> value / 1_000_000_000 to "B"
        magnitude >= 1_000_000 -> value / 1_000_000 to "M"
        magnitude >= 1_000 -> value / 1_000 to "k"
        else -> value to ""
    }
    val text = if (abs(scaled) >= 100 || suffix.isEmpty()) "%.0f".format(scaled) else "%.1f".format(scaled)
    return text.removeSuffix(".0") + suffix
}
