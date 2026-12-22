package com.fernwallet.wallet.ui.theme.wallet

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.fernwallet.design.l0_system.UI
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.shortenAmount
import com.fernwallet.legacy.utils.shouldShortAmount
import com.fernwallet.ui.amount.FernAmount

// The old names of FernAmount (DSN-04): the amount first, the currency after it and lighter.

@SuppressLint("ComposeModifierMissing")
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun AmountCurrencyB2Row(
    amount: Double,
    currency: String,
    amountFontWeight: FontWeight = FontWeight.ExtraBold,
    textColor: Color = UI.colors.pureInverse,
    hidden: Boolean = false,
) {
    FernAmount(
        amount = amount.format(currency),
        currency = currency,
        amountStyle = UI.typo.nB2.copy(fontWeight = amountFontWeight),
        color = textColor,
        hidden = hidden,
    )
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun AmountCurrencyB1Row(
    amount: Double,
    currency: String,
    amountFontWeight: FontWeight = FontWeight.Bold,
    textColor: Color = UI.colors.pureInverse,
    hidden: Boolean = false,
) {
    AmountCurrencyB1(
        amount = amount,
        currency = currency,
        amountFontWeight = amountFontWeight,
        textColor = textColor,
        hidden = hidden,
    )
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun AmountCurrencyB1(
    amount: Double,
    currency: String,
    amountFontWeight: FontWeight = FontWeight.Bold,
    textColor: Color = UI.colors.pureInverse,
    shortenBigNumbers: Boolean = false,
    hidden: Boolean = false,
    onReveal: (() -> Unit)? = null,
) {
    val shortAmount = shortenBigNumbers && shouldShortAmount(amount)
    FernAmount(
        amount = if (shortAmount) shortenAmount(amount) else amount.format(currency),
        currency = currency,
        amountStyle = UI.typo.nB1.copy(fontWeight = amountFontWeight),
        color = textColor,
        amountModifier = Modifier.testTag("amount_currency_b1"),
        hidden = hidden,
        onReveal = onReveal,
    )
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun AmountCurrencyH1(
    amount: Double,
    currency: String,
    textColor: Color = UI.colors.pureInverse
) {
    FernAmount(
        amount = amount.format(currency),
        currency = currency,
        amountStyle = UI.typo.nH1.copy(fontWeight = FontWeight.Bold),
        currencyStyle = UI.typo.nH2,
        color = textColor,
    )
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun AmountCurrencyH2Row(
    amount: Double,
    currency: String,
    textColor: Color = UI.colors.pureInverse
) {
    FernAmount(
        amount = amount.format(currency),
        currency = currency,
        amountStyle = UI.typo.nH2.copy(fontWeight = FontWeight.Bold),
        currencyStyle = UI.typo.b1,
        color = textColor,
    )
}

@SuppressLint("ComposeModifierMissing")
@Composable
fun AmountCurrencyCaption(
    amount: Double,
    currency: String,
    amountFontWeight: FontWeight = FontWeight.ExtraBold,
    textColor: Color = UI.colors.pureInverse
) {
    FernAmount(
        amount = amount.format(currency),
        currency = currency,
        amountStyle = UI.typo.nC.copy(fontWeight = amountFontWeight),
        color = textColor,
    )
}
