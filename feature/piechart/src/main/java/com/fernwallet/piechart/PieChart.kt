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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.animation.core.animate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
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

    // Sweeps in from nothing, so the first frame is already empty and nothing flashes whole before it. With "Remove
    // animations", and in a preview or screenshot (no time to animate), the whole chart is there from the start.
    val still = MotionPreferences.reduceMotion || LocalInspectionMode.current
    val entry = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { entry.animateTo(1f, FernMotion.standard(FernMotion.Duration.Max)) }

    // New data eases the wedges from what is on screen to where it puts them. Each change starts from the
    // displayed state (also when one arrives mid-way), and nothing runs once they have landed.
    val layout = remember { PieLayout(slices) }
    LaunchedEffect(slices) {
        if (layout.retarget(slices)) {
            animate(0f, 1f, animationSpec = FernMotion.Springs.surface()) { value, _ -> layout.progress = value }
            layout.progress = 1f
            layout.settle()
        }
    }

    // The selection dims the others and lifts its wedge, easing from whatever the last selection had reached.
    val selection = remember { PieSelection(selectedKey) }
    LaunchedEffect(selectedKey) {
        if (selection.retarget(selectedKey, slices.map { it.key })) {
            animate(0f, 1f, animationSpec = FernMotion.standard(FernMotion.Duration.Short)) { value, _ ->
                selection.progress = value
            }
            selection.progress = 1f
        }
    }

    val lift = with(LocalDensity.current) { SelectedLift.toPx() }
    val latestLift by rememberUpdatedState(lift)

    // What is painted right now, for a touch (the drawing walks the same wedges without building a list).
    fun displayed(): List<PieWedge> =
        layout.wedges(FullCircle * entry.value.coerceIn(0f, 1f), selection, latestLift)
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
            val visible = FullCircle * entry.value.coerceIn(0f, 1f)
            for (i in 0 until layout.layoutFrame()) {
                val start = layout.start(i)
                val sweep = (visible - start).coerceIn(0f, layout.sweep(i))
                if (sweep <= 0f) continue
                val key = layout.slice(i).key
                val raise = selection.lift(key) * latestLift
                val middle = Math.toRadians((start + sweep / 2f - QuarterTurn).toDouble())
                drawArc(
                    color = colors[key]?.copy(alpha = selection.alpha(key)) ?: Gray,
                    startAngle = start - QuarterTurn,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = Offset(cos(middle).toFloat() * raise, sin(middle).toFloat() * raise),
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
 * The wedges being drawn and where each came from, so new data eases from what was on screen. [progress] (0..1) is
 * the running change; it and the wedges it moves between are snapshot state that is only read while drawing, so a
 * frame of the animation never recomposes the chart.
 *
 * The wedges always tile the circle. Each one eases its sweep and its rank (its place in the order around the
 * circle), and every frame lays them out one after another in rank order, so their sweeps add up to a full turn
 * at every moment: no wedge overlaps another and no part of the chart is left blank. A wedge that leaves shrinks
 * to nothing instead of vanishing, a new one grows from nothing, and when two categories swap places they trade
 * positions as their ranks cross. Whatever drives [progress], an overshooting spring included, is held to 0..1 and
 * a sweep never goes below zero, so no wedge ever has a negative or runaway angle.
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
        fun sweep(t: Float): Float = (fromSweep + (toSweep - fromSweep) * t).coerceAtLeast(0f)
    }

    private var entries: Array<Entry> by mutableStateOf(
        Array(initial.size) { Entry(initial[it], it.toFloat(), it.toFloat(), initial[it].sweep, initial[it].sweep) }
    )

    /** How far the running change has got; written by the animation, held to 0..1 when read. */
    var progress: Float by mutableFloatStateOf(1f)

    // Scratch for the frame being drawn. Drawing is on one thread, and a frame allocates nothing.
    private var order = IntArray(0)
    private var starts = FloatArray(0)
    private var sweeps = FloatArray(0)

    /**
     * Starts easing to [next] from what is displayed now (also when a change is already running). Returns false when
     * nothing moves, so no animation runs for a recomposition that changed nothing.
     */
    fun retarget(next: List<PieSlice>): Boolean {
        val t = progress.coerceIn(0f, 1f)
        val current = entries
        val unchanged = current.size == next.size && next.indices.all { i ->
            val e = current[i]
            e.slice.key == next[i].key && e.toSweep == next[i].sweep && e.toRank == i.toFloat() &&
                e.fromRank == e.toRank && e.fromSweep == e.toSweep
        }
        if (unchanged) return false
        val shown = current.associateBy { it.slice.key }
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
        val leaving = current
            .filter { it.slice.key !in nextKeys && it.sweep(t) > MinSweep }
            .map { Entry(it.slice, it.rank(t), it.rank(t), it.sweep(t), 0f) }
        // Both change together, so no frame draws the new wedges at the old progress.
        Snapshot.withMutableSnapshot {
            entries = (kept + leaving).toTypedArray()
            progress = 0f
        }
        return true
    }

    /** The change has landed: wedges that left are dropped, so later frames lay out only what is there. */
    fun settle() {
        entries = entries
            .filter { it.toSweep > 0f }
            .map { Entry(it.slice, it.toRank, it.toRank, it.toSweep, it.toSweep) }
            .toTypedArray()
    }

    /**
     * Lays out the frame at the current [progress] into scratch and returns how many wedges it has. Read them with
     * [slice], [start] and [sweep]; they tile the circle in rank order.
     */
    fun layoutFrame(at: Float = progress): Int {
        val list = entries
        val t = at.coerceIn(0f, 1f)
        if (order.size < list.size) {
            order = IntArray(list.size)
            starts = FloatArray(list.size)
            sweeps = FloatArray(list.size)
        }
        // Insertion sort by rank, then by final rank: the list is short and almost sorted from frame to frame.
        for (i in list.indices) {
            var j = i
            while (j > 0 && before(list[i], list[order[j - 1]], t)) {
                order[j] = order[j - 1]
                j--
            }
            order[j] = i
        }
        var start = 0f
        for (position in list.indices) {
            val sweep = list[order[position]].sweep(t)
            starts[position] = start
            sweeps[position] = sweep
            start += sweep
        }
        return list.size
    }

    fun slice(position: Int): PieSlice = entries[order[position]].slice
    fun start(position: Int): Float = starts[position]
    fun sweep(position: Int): Float = sweeps[position]

    /** Every wedge at [t], tiling the circle in rank order. */
    fun arrange(t: Float): List<PieWedge> = List(layoutFrame(t)) { PieWedge(slice(it), start(it), sweep(it)) }

    /**
     * What is painted, as a list for a touch: the arranged wedges cut to the [visible] part of the circle (the first
     * sweep-in), each lifted by [lift] pixels in proportion to how selected it is. Empty wedges are left out.
     */
    fun wedges(visible: Float, selection: PieSelection, lift: Float): List<PieWedge> {
        val result = ArrayList<PieWedge>(entries.size)
        for (i in 0 until layoutFrame()) {
            val sweep = (visible - start(i)).coerceIn(0f, sweep(i))
            if (sweep <= 0f) continue
            val raise = selection.lift(slice(i).key) * lift
            val middle = Math.toRadians((start(i) + sweep / 2f - QuarterTurn).toDouble())
            result += PieWedge(slice(i), start(i), sweep, cos(middle).toFloat() * raise, sin(middle).toFloat() * raise)
        }
        return result
    }

    private fun before(a: Entry, b: Entry, t: Float): Boolean {
        val ra = a.rank(t)
        val rb = b.rank(t)
        return ra < rb || ra == rb && a.toRank < b.toRank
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

/**
 * Which wedge is selected, and how far the dimming and the lift have eased towards it. A new selection starts from
 * what each wedge shows at that moment, so changing it mid-way never jumps. Snapshot state, read while drawing.
 */
@Stable
internal class PieSelection(initial: Any?) {
    private class Target(val selected: Any?, val fromAlpha: Map<Any, Float>, val fromLift: Map<Any, Float>)

    private var target: Target by mutableStateOf(Target(initial, emptyMap(), emptyMap()))

    /** How far the running change has got; written by the animation, held to 0..1 when read. */
    var progress: Float by mutableFloatStateOf(1f)

    private fun alphaOf(selected: Any?, key: Any): Float = if (selected == null || selected == key) 1f else DimmedAlpha
    private fun liftOf(selected: Any?, key: Any): Float = if (selected == key) 1f else 0f

    /**
     * Moves to [next] from what the wedges of [keys] show now. Returns false when the selection is the one already
     * shown (or on its way), so no animation runs for it.
     */
    fun retarget(next: Any?, keys: Collection<Any>): Boolean {
        if (next == target.selected) return false
        val shownAlpha = keys.associateWith { alpha(it) }
        val shownLift = keys.associateWith { lift(it) }
        Snapshot.withMutableSnapshot {
            target = Target(next, shownAlpha, shownLift)
            progress = 0f
        }
        return true
    }

    fun alpha(key: Any): Float {
        val now = target
        val to = alphaOf(now.selected, key)
        val from = now.fromAlpha[key] ?: to
        return from + (to - from) * progress.coerceIn(0f, 1f)
    }

    fun lift(key: Any): Float {
        val now = target
        val to = liftOf(now.selected, key)
        val from = now.fromLift[key] ?: to
        return from + (to - from) * progress.coerceIn(0f, 1f)
    }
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
