package com.fernwallet.piechart

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.legacy.utils.drawColoredShadow
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Black
import com.fernwallet.wallet.ui.theme.Gradient
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.Green
import com.fernwallet.wallet.ui.theme.FernDark
import com.fernwallet.wallet.ui.theme.RedLight
import com.fernwallet.wallet.ui.theme.components.FernIcon
import com.fernwallet.wallet.ui.theme.toComposeColor
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.util.Locale
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

const val PIE_CHART_RADIUS_DP = 128

private const val DimmedAlpha = 0.15f
private const val FullCircle = 360f
private const val Percent = 100.0
private val SelectedLift = 6.dp

/** One category's wedge: [start] and [sweep] in degrees, clockwise from 12 o'clock. */
@Stable
internal class PieSlice(val key: Any, val category: Category?, val start: Float, val sweep: Float, val percent: Double)

/**
 * The wedges of [amounts] in the given order. Only finite amounts above zero count: a zero, negative or missing
 * amount has no share of a circle, and an empty or all-zero set gives no wedges at all (never a NaN angle).
 */
internal fun pieSlices(amounts: List<CategoryAmount>): List<PieSlice> {
    val positive = amounts.filter { it.amount.isFinite() && it.amount > 0.0 }
    val total = positive.sumOf { it.amount }
    if (total <= 0.0) return emptyList()
    var start = 0f
    return positive.map { item ->
        val share = item.amount / total
        val sweep = (FullCircle * share).toFloat()
        PieSlice(
            key = item.category?.id ?: NoCategoryKey,
            category = item.category,
            start = start,
            sweep = sweep,
            percent = share * Percent,
        ).also { start += sweep }
    }
}

private object NoCategoryKey

/**
 * A wedge as it is on screen at one instant: where it starts and how far it sweeps (degrees, clockwise from 12
 * o'clock), and how far the selection has lifted it off the centre ([dx], [dy] in pixels). Drawing and touch
 * both read these, so what a finger lands on is what was painted there.
 */
@Stable
internal class PieWedge(
    val slice: PieSlice,
    val start: Float,
    val sweep: Float,
    val dx: Float = 0f,
    val dy: Float = 0f,
)

internal fun PieSlice.asWedge(): PieWedge = PieWedge(this, start, sweep)

/**
 * The wedge a touch at [x], [y] (relative to the circle's centre, y down) lands on, or null outside every wedge.
 * A lifted wedge is tested at its lifted position, and where two overlap the one drawn last (on top) wins.
 * Angles are measured clockwise from 12 o'clock.
 */
internal fun pieHit(wedges: List<PieWedge>, x: Float, y: Float, radius: Float): PieWedge? =
    wedges.lastOrNull { wedge ->
        val px = x - wedge.dx
        val py = y - wedge.dy
        if (hypot(px, py) > radius) return@lastOrNull false
        var degrees = Math.toDegrees(atan2(py.toDouble(), px.toDouble())).toFloat() + QuarterTurn
        if (degrees < 0f) degrees += FullCircle
        degrees >= wedge.start && degrees < wedge.start + wedge.sweep
    }

private const val QuarterTurn = 90f

/**
 * The category pie, drawn with Compose: the wedges sweep in clockwise when it first appears, reshape when the
 * data changes, and the selected wedge lifts while the others dim. A tap on a wedge reports its category (null
 * for the unspecified one or for nothing). It describes itself for screen readers by name and percentage only,
 * never by amount, so hidden amounts stay hidden; each wedge is also a custom action that selects it. With
 * "Remove animations" everything is drawn in its final state.
 */
@Composable
fun PieChart(
    type: TransactionType,
    categoryAmounts: ImmutableList<CategoryAmount>,
    selectedCategory: SelectedCategory?,
    modifier: Modifier = Modifier,
    onCategoryClick: (Category?) -> Unit = {}
) {
    val slices = remember(categoryAmounts) { pieSlices(categoryAmounts.sortedByDescending { it.amount }) }
    val colors = remember(slices) {
        slices.associate { it.key to (it.category?.color?.value?.toComposeColor() ?: Gray) }
    }
    val selectedKey: Any? = selectedCategory?.category?.id
    val unspecified = stringResource(R.string.unspecified)
    val labels = remember(slices, unspecified) {
        slices.map { "${it.category?.name?.value ?: unspecified} ${percentText(it.percent)}" }
    }
    val summary = remember(labels) { labels.joinToString(", ") }
    val latestClick by rememberUpdatedState(onCategoryClick)

    // Starts finished and sweeps in from the first effect, so a screenshot or preview shows the whole chart.
    val entry = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        if (!MotionPreferences.reduceMotion) {
            entry.snapTo(0f)
            entry.animateTo(1f, FernMotion.standard(FernMotion.Duration.Max))
        }
    }

    // The wedges ease from where they were to where the new data puts them.
    val morph = remember { Animatable(1f) }
    val layout = remember { PieLayout(slices) }
    LaunchedEffect(slices) {
        layout.retarget(slices, morph.value)
        morph.snapTo(0f)
        morph.animateTo(1f, FernMotion.Springs.surface())
    }

    // The selection dims the others and lifts its wedge, easing from the previous selection.
    val select = remember { Animatable(1f) }
    val selection = remember { PieSelection(selectedKey) }
    LaunchedEffect(selectedKey) {
        selection.retarget(selectedKey)
        select.snapTo(0f)
        select.animateTo(1f, FernMotion.standard(FernMotion.Duration.Short))
    }

    val lift = with(LocalDensity.current) { SelectedLift.toPx() }
    val latestLift by rememberUpdatedState(lift)

    // What is painted right now, for the drawing and for a touch alike.
    fun displayed(): List<PieWedge> =
        layout.wedges(morph.value, FullCircle * entry.value, selection, select.value, latestLift)
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size((PIE_CHART_RADIUS_DP * 2).dp)
                .drawColoredShadow(
                    color = Black,
                    alpha = if (UI.colors.isLight) 0.05f else 0.5f,
                    offsetY = 32.dp,
                    shadowRadius = 48.dp
                )
                .clip(CircleShape)
                .background(
                    brush = Gradient(
                        UI.colors.medium,
                        UI.colors.pure
                    ).asVerticalBrush(),
                    shape = CircleShape
                )
                .padding(all = 16.dp)
                // One summary for the chart. Every category is its own node below: a single node holds fewer than
                // 32 custom actions, and a chart can have any number of categories.
                .semantics { contentDescription = summary }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val radius = size.width / 2f
                        val hit = pieHit(displayed(), tap.x - radius, tap.y - size.height / 2f, radius)
                        latestClick(hit?.slice?.category)
                    }
                },
        ) {
            val diameter = Size(size.minDimension, size.minDimension)
            for (wedge in displayed()) {
                val key = wedge.slice.key
                drawArc(
                    color = colors[key]?.copy(alpha = selection.alpha(key, select.value)) ?: Gray,
                    startAngle = wedge.start - QuarterTurn,
                    sweepAngle = wedge.sweep,
                    useCenter = true,
                    topLeft = Offset(wedge.dx, wedge.dy),
                    size = diameter,
                )
            }
        }

        CategoryNodes(slices, labels, selectedKey, latestClick)

        FernIcon(
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .background(UI.colors.medium)
                .padding(all = 20.dp),
            icon = if (type == TransactionType.INCOME) R.drawable.ic_income else R.drawable.ic_expense,
            tint = Gray
        )
    }
}

private fun percentText(percent: Double): String = String.format(Locale.getDefault(), "%.1f%%", percent)

/**
 * The wedges being drawn and where each came from, so new data eases from what was on screen. Plain fields, read
 * while drawing: the morph's own animated value is what invalidates the drawing.
 *
 * The wedges always tile the circle. Each one eases its sweep and its rank (its place in the order around the
 * circle), and every frame lays them out one after another in rank order, so their sweeps add up to a full turn
 * at every moment: no wedge overlaps another and no part of the chart is left blank. A wedge that leaves shrinks
 * to nothing instead of vanishing, a new one grows from nothing, and when two categories swap places they trade
 * positions as their ranks cross (the arcs stay a partition; they are never dragged through each other).
 */
@Stable
internal class PieLayout(initial: List<PieSlice>) {
    private class Entry(
        val slice: PieSlice,
        val fromRank: Float,
        val toRank: Float,
        val fromSweep: Float,
        val toSweep: Float,
    ) {
        fun rank(t: Float): Float = fromRank + (toRank - fromRank) * t
        fun sweep(t: Float): Float = fromSweep + (toSweep - fromSweep) * t
    }

    private var entries: List<Entry> = initial.mapIndexed { i, s ->
        Entry(s, i.toFloat(), i.toFloat(), s.sweep, s.sweep)
    }

    /** [t] is how far the running morph had got; the next one starts from what that showed. */
    fun retarget(next: List<PieSlice>, t: Float) {
        val shown = entries.associateBy { it.slice.key }
        val kept = next.mapIndexed { i, slice ->
            val old = shown[slice.key]
            Entry(
                slice = slice,
                fromRank = old?.rank(t) ?: i.toFloat(),
                toRank = i.toFloat(),
                fromSweep = old?.sweep(t) ?: 0f,
                toSweep = slice.sweep,
            )
        }
        val nextKeys = next.mapTo(HashSet()) { it.key }
        val leaving = entries
            .filter { it.slice.key !in nextKeys && it.sweep(t) > MinSweep }
            .map { Entry(it.slice, it.rank(t), it.rank(t), it.sweep(t), 0f) }
        entries = kept + leaving
    }

    /** Every wedge at morph position [t], tiling the circle in rank order. */
    fun arrange(t: Float): List<PieWedge> {
        var start = 0f
        return entries
            .sortedWith(compareBy<Entry> { it.rank(t) }.thenBy { it.toRank })
            .map { entry ->
                val sweep = entry.sweep(t)
                PieWedge(entry.slice, start, sweep).also { start += sweep }
            }
    }

    /**
     * What is painted: [arrange]d wedges cut to the [visible] part of the circle (the first sweep-in), each lifted
     * by [lift] pixels in proportion to how selected it is. Wedges with nothing to draw are left out.
     */
    fun wedges(t: Float, visible: Float, selection: PieSelection, select: Float, lift: Float): List<PieWedge> =
        arrange(t).mapNotNull { wedge ->
            val sweep = (visible - wedge.start).coerceIn(0f, wedge.sweep)
            if (sweep <= 0f) return@mapNotNull null
            val raise = selection.lift(wedge.slice.key, select) * lift
            val middle = Math.toRadians((wedge.start + sweep / 2f - QuarterTurn).toDouble())
            PieWedge(wedge.slice, wedge.start, sweep, cos(middle).toFloat() * raise, sin(middle).toFloat() * raise)
        }

    private companion object {
        const val MinSweep = 0.01f
    }
}

/**
 * One node per category, so a screen reader reaches every wedge (name and percentage only, never an amount) and
 * selects it with its click. Each sits at the wedge's centre as a minimum-size touch target; touch itself is
 * handled by the chart's own tap, these only describe it.
 */
@Composable
private fun CategoryNodes(
    slices: List<PieSlice>,
    labels: List<String>,
    selectedKey: Any?,
    onSelect: (Category?) -> Unit,
) {
    val radius = with(LocalDensity.current) { PIE_CHART_RADIUS_DP.dp.toPx() }
    val target = with(LocalDensity.current) { NodeSize.roundToPx() }
    // Neighbouring tiny wedges would round to the same spot. Equal-size nodes at the same bounds hide one another from
    // accessibility traversal (a node fully covered by a later sibling is dropped), so each takes the next free pixel.
    val spots = remember(slices, radius, target) {
        val taken = HashSet<IntOffset>()
        slices.map { slice ->
            val middle = Math.toRadians((slice.start + slice.sweep / 2f - QuarterTurn).toDouble())
            var x = (radius + cos(middle) * radius * NodeRadiusFraction - target / 2f).roundToInt()
            val y = (radius + sin(middle) * radius * NodeRadiusFraction - target / 2f).roundToInt()
            while (!taken.add(IntOffset(x, y))) x++
            IntOffset(x, y)
        }
    }
    Box(Modifier.size((PIE_CHART_RADIUS_DP * 2).dp)) {
        slices.forEachIndexed { index, slice ->
            val spot = spots[index]
            Spacer(
                Modifier
                    .offset { spot }
                    .size(NodeSize)
                    .semantics {
                        contentDescription = labels[index]
                        role = Role.Button
                        selected = slice.key == selectedKey
                        onClick(label = labels[index]) {
                            onSelect(slice.category)
                            true
                        }
                    },
            )
        }
    }
}

private val NodeSize = 48.dp
private const val NodeRadiusFraction = 0.55f

/** Which wedge is selected, now and before, to ease the dimming and the lift between the two. */
@Stable
internal class PieSelection(private var current: Any?) {
    private var previous: Any? = current

    fun retarget(next: Any?) {
        previous = current
        current = next
    }

    private fun alphaOf(selected: Any?, key: Any): Float = if (selected == null || selected == key) 1f else DimmedAlpha
    private fun liftOf(selected: Any?, key: Any): Float = if (selected == key) 1f else 0f

    fun alpha(key: Any, t: Float): Float = alphaOf(previous, key) + (alphaOf(current, key) - alphaOf(previous, key)) * t
    fun lift(key: Any, t: Float): Float = liftOf(previous, key) + (liftOf(current, key) - liftOf(previous, key)) * t
}

@Preview
@Composable
private fun Preview() {
    com.fernwallet.legacy.FernWalletComponentPreview {
        Column(
            Modifier.fillMaxSize()
        ) {
            Spacer(Modifier.weight(1f))

            PieChart(
                type = TransactionType.EXPENSE,
                categoryAmounts = persistentListOf(
                    CategoryAmount(
                        category = Category(
                            name = NotBlankTrimmedString.unsafe("Bills"),
                            color = ColorInt(Green.toArgb()),
                            icon = null,
                            id = CategoryId(UUID.randomUUID()),
                            orderNum = 0.0,
                            ),
                        amount = 791.0
                    ),
                    CategoryAmount(
                        category = Category(
                            name = NotBlankTrimmedString.unsafe("Shisha"),
                            color = ColorInt(Green.toArgb()),
                            icon = null,
                            id = CategoryId(UUID.randomUUID()),
                            orderNum = 0.0,
                            ),
                        amount = 411.93
                    ),
                    CategoryAmount(
                        category = Category(
                            name = NotBlankTrimmedString.unsafe("Food & Drink"),
                            color = ColorInt(FernDark.toArgb()),
                            icon = null,
                            id = CategoryId(UUID.randomUUID()),
                            orderNum = 0.0,
                        ),
                        amount = 260.03
                    ),
                    CategoryAmount(
                        category = Category(
                            name = NotBlankTrimmedString.unsafe("Gifts"),
                            color = ColorInt(RedLight.toArgb()),
                            icon = null,
                            id = CategoryId(UUID.randomUUID()),
                            orderNum = 0.0,
                        ),
                        amount = 160.0
                    ),
                    CategoryAmount(
                        category = null,
                        amount = 497.0
                    ),
                ),
                selectedCategory = null
            )

            Spacer(Modifier.weight(1f))
        }
    }
}
