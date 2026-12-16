package com.ivy.legacy.ui.component.transaction

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

// The card's three arrangements that must reflow instead of cutting something off: the body row (icon, texts,
// amount), the amount with its currency, and a transfer's "from -> to" route. Each lays out on one line when it
// fits and on two when it does not, so no account name and no digit of an amount is ever hidden.

internal val BodyGap = 12.dp
private val MinTextWidth = 96.dp

/**
 * Icon on the left, the texts in the middle and the amount on the right, all centred on one line. An amount (or a
 * font size) that would leave the texts less than [MinTextWidth] moves the amount under them, still on the right.
 */
@Composable
internal fun TransactionBodyRow(
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    amount: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Box { icon() }
            Box { text() }
            Box { amount() }
        },
    ) { (iconM, textM, amountM), constraints ->
        val gap = BodyGap.roundToPx()
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val iconP = iconM.measure(loose)
        val amountP = amountM.measure(loose)
        val sideBySide = width - iconP.width - amountP.width - 2 * gap >= MinTextWidth.roundToPx()
        val textWidth = if (sideBySide) width - iconP.width - amountP.width - 2 * gap else width - iconP.width - gap
        val textP = textM.measure(Constraints(maxWidth = textWidth.coerceAtLeast(0)))
        val lineHeight = maxOf(iconP.height, textP.height, if (sideBySide) amountP.height else 0)
        val height = if (sideBySide) lineHeight else lineHeight + gap / 2 + amountP.height
        layout(width, height) {
            iconP.placeRelative(0, (lineHeight - iconP.height) / 2)
            textP.placeRelative(iconP.width + gap, (lineHeight - textP.height) / 2)
            if (sideBySide) {
                amountP.placeRelative(width - amountP.width, (lineHeight - amountP.height) / 2)
            } else {
                amountP.placeRelative(width - amountP.width, lineHeight + gap / 2)
            }
        }
    }
}

/**
 * [amount] and [currency] (one text each) on one baseline, a currency code smaller beside it. When they are wider
 * than the space they stack, the currency under the amount and both on the right; an amount wider than the space
 * itself continues on a second line, so every digit stays visible.
 */
@Composable
internal fun TransactionAmountLayout(
    amount: @Composable () -> Unit,
    currency: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier,
        content = {
            amount()
            currency()
        },
    ) { (amountM, currencyM), constraints ->
        val gap = 4.dp.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val currencyP = currencyM.measure(loose)
        val amountP = amountM.measure(loose)
        if (amountP.width + gap + currencyP.width <= constraints.maxWidth) {
            val baseline = maxOf(amountP[FirstBaseline], currencyP[FirstBaseline])
            val amountY = baseline - amountP[FirstBaseline]
            val currencyY = baseline - currencyP[FirstBaseline]
            layout(
                width = amountP.width + gap + currencyP.width,
                height = maxOf(amountY + amountP.height, currencyY + currencyP.height),
            ) {
                amountP.placeRelative(0, amountY)
                currencyP.placeRelative(amountP.width + gap, currencyY)
            }
        } else {
            val width = maxOf(amountP.width, currencyP.width)
            layout(width, amountP.height + currencyP.height) {
                amountP.placeRelative(width - amountP.width, 0)
                currencyP.placeRelative(width - currencyP.width, amountP.height)
            }
        }
    }
}

private val MinTransferName = 72.dp

// Which part of the route each child is, so the layout does not depend on their order.
private const val RouteFromIcon = "fromIcon"
private const val RouteFromName = "fromName"
private const val RouteArrow = "arrow"
private const val RouteToIcon = "toIcon"
private const val RouteToName = "toName"

/**
 * A transfer's route: [fromIcon] [fromName] [arrow] [toIcon] [toName]. The names share the width fairly (a short one
 * keeps all it needs, two long ones get half each) and wrap to two lines. If either would still be left with less
 * than [MinTransferName], the route takes two lines, "from" above "-> to", and each name gets nearly the whole width.
 */
@Composable
internal fun TransferRouteLayout(
    fromIcon: @Composable () -> Unit,
    fromName: @Composable () -> Unit,
    arrow: @Composable () -> Unit,
    toIcon: @Composable () -> Unit,
    toName: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.layoutId(RouteFromIcon)) { fromIcon() }
            Box(Modifier.layoutId(RouteFromName)) { fromName() }
            Box(Modifier.layoutId(RouteArrow)) { arrow() }
            Box(Modifier.layoutId(RouteToIcon)) { toIcon() }
            Box(Modifier.layoutId(RouteToName)) { toName() }
        },
    ) { measurables, constraints ->
        val fromIconM = measurables.first { it.layoutId == RouteFromIcon }
        val fromNameM = measurables.first { it.layoutId == RouteFromName }
        val arrowM = measurables.first { it.layoutId == RouteArrow }
        val toIconM = measurables.first { it.layoutId == RouteToIcon }
        val toNameM = measurables.first { it.layoutId == RouteToName }
        val startPad = 8.dp.roundToPx()
        val endPad = 20.dp.roundToPx()
        val iconGap = 4.dp.roundToPx()
        val midGap = 12.dp.roundToPx()
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val fromIconP = fromIconM.measure(loose)
        val toIconP = toIconM.measure(loose)
        val arrowP = arrowM.measure(loose)

        val fromNatural = fromNameM.maxIntrinsicWidth(Constraints.Infinity)
        val toNatural = toNameM.maxIntrinsicWidth(Constraints.Infinity)
        val fixed = startPad + endPad + fromIconP.width + toIconP.width + arrowP.width + 2 * iconGap + 2 * midGap
        val available = (width - fixed).coerceAtLeast(0)
        val half = available / 2
        val (fromWidth, toWidth) = when {
            fromNatural + toNatural <= available -> fromNatural to toNatural
            fromNatural <= half -> fromNatural to available - fromNatural
            toNatural <= half -> available - toNatural to toNatural
            else -> half to available - half
        }
        val minName = MinTransferName.roundToPx()
        val oneLine = fromWidth >= minOf(fromNatural, minName) && toWidth >= minOf(toNatural, minName)

        if (oneLine) {
            val fromP = fromNameM.measure(Constraints(maxWidth = fromWidth))
            val toP = toNameM.measure(Constraints(maxWidth = toWidth))
            val height = maxOf(fromIconP.height, toIconP.height, arrowP.height, fromP.height, toP.height)
            layout(fixed + fromP.width + toP.width, height) {
                var x = startPad
                fromIconP.placeRelative(x, (height - fromIconP.height) / 2)
                x += fromIconP.width + iconGap
                fromP.placeRelative(x, (height - fromP.height) / 2)
                x += fromP.width + midGap
                arrowP.placeRelative(x, (height - arrowP.height) / 2)
                x += arrowP.width + midGap
                toIconP.placeRelative(x, (height - toIconP.height) / 2)
                x += toIconP.width + iconGap
                toP.placeRelative(x, (height - toP.height) / 2)
            }
        } else {
            val fromP = fromNameM.measure(
                Constraints(maxWidth = (width - startPad - endPad - fromIconP.width - iconGap).coerceAtLeast(0))
            )
            val toStart = startPad + arrowP.width + midGap + toIconP.width + iconGap
            val toP = toNameM.measure(Constraints(maxWidth = (width - toStart - endPad).coerceAtLeast(0)))
            val firstHeight = maxOf(fromIconP.height, fromP.height)
            val secondHeight = maxOf(arrowP.height, toIconP.height, toP.height)
            val rowWidth = maxOf(
                startPad + fromIconP.width + iconGap + fromP.width + endPad,
                toStart + toP.width + endPad,
            )
            layout(rowWidth, firstHeight + secondHeight) {
                fromIconP.placeRelative(startPad, (firstHeight - fromIconP.height) / 2)
                fromP.placeRelative(startPad + fromIconP.width + iconGap, (firstHeight - fromP.height) / 2)
                arrowP.placeRelative(startPad, firstHeight + (secondHeight - arrowP.height) / 2)
                toIconP.placeRelative(
                    startPad + arrowP.width + midGap,
                    firstHeight + (secondHeight - toIconP.height) / 2,
                )
                toP.placeRelative(toStart, firstHeight + (secondHeight - toP.height) / 2)
            }
        }
    }
}

private const val TimeStackThreshold = 0.6f

/**
 * The card's top row: the chips on the left and [time] on the right, centred on each other. When the time would
 * leave the chips less than [TimeStackThreshold] of the width (a narrow screen, a large font) it drops to its own
 * line under them, still on the right edge, so the chips (or a transfer's two account names) keep the width.
 */
@Composable
internal fun TransactionHeaderLayout(
    chips: @Composable () -> Unit,
    time: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier,
        content = {
            Box { chips() }
            if (time != null) Box { time() }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = 8.dp.roundToPx()
        val timeP = measurables.getOrNull(1)?.measure(Constraints(maxWidth = width))
        val beside = timeP != null && width - timeP.width - gap >= width * TimeStackThreshold
        val chipsWidth = if (timeP == null || !beside) width else width - timeP.width - gap
        val chipsP = measurables[0].measure(Constraints(maxWidth = chipsWidth))
        when {
            timeP == null -> layout(width, chipsP.height) { chipsP.placeRelative(0, 0) }
            beside -> {
                val height = maxOf(chipsP.height, timeP.height)
                layout(width, height) {
                    chipsP.placeRelative(0, (height - chipsP.height) / 2)
                    timeP.placeRelative(width - timeP.width, (height - timeP.height) / 2)
                }
            }
            else -> layout(width, chipsP.height + gap / 2 + timeP.height) {
                chipsP.placeRelative(0, 0)
                timeP.placeRelative(width - timeP.width, chipsP.height + gap / 2)
            }
        }
    }
}
