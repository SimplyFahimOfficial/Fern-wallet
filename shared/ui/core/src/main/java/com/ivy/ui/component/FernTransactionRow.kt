package com.ivy.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ivy.design.system.FernSpacing
import com.ivy.design.system.FernTypography
import com.ivy.design.system.appearance.ColorToken
import com.ivy.design.system.appearance.FernTheme
import com.ivy.design.system.appearance.get

/**
 * One line of a transaction history (DSN-03, the optional compact density): a leading mark, the title with one
 * muted line under it, and the amount at the end, right-aligned in tabular figures so amounts line up down the
 * list. The caller adds what makes it a list item (shape, background, click, shared container, swipe).
 *
 * @param secondary account and category, or "From -> To" for a transfer
 * @param accountDot the account's colour when the user asked for account colours on transactions
 */
@Composable
fun FernTransactionRow(
    title: AnnotatedString,
    secondary: String?,
    amount: String,
    currency: String,
    amountColor: Color,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    accountDot: Color? = null,
) {
    // At 150% font size and above the amount drops under the text: side by side it would squeeze the title down
    // to a few letters, and the amount must never be the part that is cut.
    val stacked = LocalDensity.current.fontScale >= StackedFontScale
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = RowMinHeight)
            .padding(horizontal = FernSpacing.m, vertical = FernSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(FernSpacing.m))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = title,
                style = FernTypography.b2.copy(
                    fontWeight = FontWeight.Bold,
                    color = FernTheme.palette[ColorToken.TextPrimary],
                ),
                maxLines = if (stacked) StackedTitleLines else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (secondary != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (accountDot != null) {
                        Box(Modifier.size(DotSize).background(accountDot, CircleShape))
                        Spacer(Modifier.width(FernSpacing.xs + 2.dp))
                    }
                    Text(
                        text = secondary,
                        style = FernTypography.c.copy(
                            fontWeight = FontWeight.Medium,
                            color = FernTheme.palette[ColorToken.TextSecondary],
                        ),
                        maxLines = if (stacked) StackedTitleLines else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (stacked) RowAmount(amount, currency, amountColor)
        }
        if (!stacked) {
            Spacer(Modifier.width(FernSpacing.s))
            RowAmount(amount, currency, amountColor)
        }
    }
}

@Composable
private fun RowAmount(amount: String, currency: String, color: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            modifier = Modifier.alignByBaseline().testTag("amount_currency_b1"),
            text = amount,
            style = FernTypography.nB2.copy(fontWeight = FontWeight.Bold, color = color),
            maxLines = 1,
        )
        Spacer(Modifier.width(FernSpacing.xs))
        Text(
            modifier = Modifier.alignByBaseline(),
            text = currency,
            style = FernTypography.nC.copy(fontWeight = FontWeight.Normal, color = color),
            maxLines = 1,
        )
    }
}

private const val StackedFontScale = 1.5f
private const val StackedTitleLines = 2

/** A row is at least this tall, which is also the touch target; the card it replaces is about twice that. */
private val RowMinHeight = 56.dp
private val DotSize = 8.dp
