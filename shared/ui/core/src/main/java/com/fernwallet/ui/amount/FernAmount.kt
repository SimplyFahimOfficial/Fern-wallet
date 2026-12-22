package com.fernwallet.ui.amount

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * An amount and its currency (DSN-04): the amount first in [amountStyle], then the currency code, lighter, in
 * [currencyStyle] (the same style at normal weight unless given). The text is already formatted, with
 * [AmountFormat] or the short form, so every screen shows it the same way.
 *
 * When [hidden] the amount is [HiddenAmount] (the currency stays) and [onReveal], if given, shows it for a moment.
 */
@Composable
fun FernAmount(
    amount: String,
    currency: String,
    amountStyle: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    amountModifier: Modifier = Modifier,
    currencyStyle: TextStyle = amountStyle,
    hidden: Boolean = false,
    onReveal: (() -> Unit)? = null,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            modifier = if (hidden) amountModifier.hiddenAmount(onReveal) else amountModifier,
            text = if (hidden) HiddenAmount else amount,
            style = amountStyle.copy(color = color),
        )
        Spacer(Modifier.width(4.dp))
        Text(text = currency, style = currencyStyle.copy(color = color, fontWeight = FontWeight.Normal))
    }
}
