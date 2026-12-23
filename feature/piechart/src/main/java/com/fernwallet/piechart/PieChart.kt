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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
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
 * The wedge a touch at [x], [y] (relative to the circle's centre, y down) lands on, or null outside the circle or
 * on no wedge. Angles are measured clockwise from 12 o'clock.
 */
internal fun pieHit(slices: List<PieSlice>, x: Float, y: Float, radius: Float): PieSlice? {
    if (hypot(x, y) > radius) return null
    var degrees = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat() + QuarterTurn
    if (degrees < 0f) degrees += FullCircle
    return slices.firstOrNull { degrees >= it.start && degrees < it.start + it.sweep }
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
                .semantics {
                    contentDescription = labels.joinToString(", ")
                    customActions = slices.mapIndexed { index, slice ->
                        CustomAccessibilityAction(labels[index]) {
                            latestClick(slice.category)
                            true
                        }
                    }
                }
                .pointerInput(slices) {
                    detectTapGestures { tap ->
                        val radius = size.width / 2f
                        latestClick(pieHit(slices, tap.x - radius, tap.y - size.height / 2f, radius)?.category)
                    }
                },
        ) {
            val visible = FullCircle * entry.value
            val diameter = Size(size.minDimension, size.minDimension)
            for (slice in layout.targets) {
                val start = layout.start(slice, morph.value)
                val sweep = (visible - start).coerceIn(0f, layout.sweep(slice, morph.value))
                if (sweep <= 0f) continue
                val raise = selection.lift(slice.key, select.value) * lift
                val middle = Math.toRadians((start + sweep / 2f - QuarterTurn).toDouble())
                drawArc(
                    color = colors[slice.key]?.copy(alpha = selection.alpha(slice.key, select.value)) ?: Gray,
                    startAngle = start - QuarterTurn,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = Offset(cos(middle).toFloat() * raise, sin(middle).toFloat() * raise),
                    size = diameter,
                )
            }
        }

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
 */
@Stable
internal class PieLayout(initial: List<PieSlice>) {
    var targets: List<PieSlice> = initial
        private set
    private var from = HashMap<Any, FloatArray>()

    /** [t] is how far the running morph had got; the next one starts from what that showed. */
    fun retarget(next: List<PieSlice>, t: Float) {
        val shown = HashMap<Any, FloatArray>(targets.size)
        for (old in targets) shown[old.key] = floatArrayOf(start(old, t), sweep(old, t))
        from = shown
        targets = next
    }

    fun start(slice: PieSlice, t: Float): Float =
        from[slice.key]?.let { it[0] + (slice.start - it[0]) * t } ?: slice.start

    // A wedge that wasn't there grows from nothing.
    fun sweep(slice: PieSlice, t: Float): Float =
        from[slice.key]?.let { it[1] + (slice.sweep - it[1]) * t } ?: (slice.sweep * t)
}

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
