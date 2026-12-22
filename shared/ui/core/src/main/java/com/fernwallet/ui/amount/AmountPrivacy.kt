package com.fernwallet.ui.amount

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.fernwallet.ui.R
import kotlinx.coroutines.delay

/** What a hidden amount shows, on every screen. The same four dots whatever the amount, so its length never leaks. */
const val HiddenAmount = "••••"

/**
 * A sentence for a screen reader: each [HiddenAmount] says [spoken] ("Amount hidden", from `R.string.amount_hidden`)
 * instead of four bullet characters. Not composable on purpose: it returns a value, so it would not be skippable.
 */
fun String.withSpokenMask(spoken: String): String = replace(HiddenAmount, spoken)

/** For a Text whose content is or contains [HiddenAmount]: the screen reader says [spoken] instead of the dots. */
fun Modifier.spokenMask(text: String, spoken: String): Modifier =
    if (HiddenAmount in text) semantics { contentDescription = text.withSpokenMask(spoken) } else this

private const val RevealMillis = 5_000L

/**
 * The "Hide balance" and "Hide income" settings as the screens see them, plus the tap that shows a
 * hidden amount for five seconds (the same peek Home has always had).
 *
 * This is the only place a peek lives: Home, Insights, Reports, charts and the credit card screens all read it, so
 * a tap on a hidden amount anywhere shows every protected figure of its kind everywhere, and they hide together.
 *
 * Ask the three `...Hidden` properties, never the settings: they already account for a peek. A screen
 * that shows a number derived from a protected one must hide it too ([netHidden], or the balance for
 * "left to spend"), otherwise subtracting the visible part reveals the hidden one.
 *
 * Ordinary transactions are not protected: only balances and period income are.
 */
@Stable
class AmountPrivacy(val hideBalance: Boolean = false, val hideIncome: Boolean = false) {
    internal var balanceRevealed by mutableStateOf(false)
    internal var incomeRevealed by mutableStateOf(false)

    /** A balance, or a value from which it can be worked out (an account's total, what is left to spend). */
    val balanceHidden: Boolean get() = hideBalance && !balanceRevealed

    /** The income of a period. */
    val incomeHidden: Boolean get() = hideIncome && !incomeRevealed

    /** Income minus expenses: with income or the balance hidden, this would show the missing part. */
    val netHidden: Boolean get() = balanceHidden || incomeHidden

    fun revealBalance() {
        if (hideBalance) balanceRevealed = true
    }

    fun revealIncome() {
        if (hideIncome) incomeRevealed = true
    }

    fun revealNet() {
        revealBalance()
        revealIncome()
    }

    /** True while a hidden balance is being shown for a moment. */
    val peekingBalance: Boolean get() = hideBalance && balanceRevealed

    /** True while a hidden income is being shown for a moment. */
    val peekingIncome: Boolean get() = hideIncome && incomeRevealed

    /** Ends a peek at once: the same state as before the tap. */
    fun concealAll() {
        balanceRevealed = false
        incomeRevealed = false
    }
}

// Nothing is hidden outside the app (previews, tests); RootActivity provides the real one.
val LocalAmountPrivacy = staticCompositionLocalOf { AmountPrivacy() }

/**
 * Provides [AmountPrivacy] to [content]. A new instance (so no peek survives) is made whenever a setting
 * changes. The peek ends by itself after five seconds.
 */
@Composable
fun ProvideAmountPrivacy(hideBalance: Boolean, hideIncome: Boolean, content: @Composable () -> Unit) {
    val privacy = remember(hideBalance, hideIncome) { AmountPrivacy(hideBalance, hideIncome) }
    LaunchedEffect(privacy.balanceRevealed) {
        if (privacy.balanceRevealed) {
            delay(RevealMillis)
            privacy.balanceRevealed = false
        }
    }
    LaunchedEffect(privacy.incomeRevealed) {
        if (privacy.incomeRevealed) {
            delay(RevealMillis)
            privacy.incomeRevealed = false
        }
    }
    CompositionLocalProvider(LocalAmountPrivacy provides privacy, content = content)
}

/**
 * For the text that shows [HiddenAmount]: TalkBack says "Amount hidden" instead of reading four dots. With
 * [onReveal] it is also a button that shows the amount for five seconds.
 */
fun Modifier.hiddenAmount(onReveal: (() -> Unit)? = null): Modifier =
    this.then(HiddenAmountElement(onReveal)).let { if (onReveal != null) it.clickable(onClick = onReveal) else it }

private data class HiddenAmountElement(val onReveal: (() -> Unit)?) : ModifierNodeElement<HiddenAmountNode>() {
    override fun create(): HiddenAmountNode = HiddenAmountNode(onReveal)

    override fun update(node: HiddenAmountNode) {
        node.onReveal = onReveal
    }
}

// Not a composable modifier, so the text it is on can still be skipped. The strings are read when semantics are built.
private class HiddenAmountNode(var onReveal: (() -> Unit)?) :
    Modifier.Node(),
    SemanticsModifierNode,
    CompositionLocalConsumerModifierNode {
    override val shouldClearDescendantSemantics: Boolean get() = true

    override fun SemanticsPropertyReceiver.applySemantics() {
        val context = currentValueOf(LocalContext)
        contentDescription = context.getString(R.string.amount_hidden)
        onReveal?.let { reveal ->
            role = Role.Button
            onClick(label = context.getString(R.string.show_amount)) {
                reveal()
                true
            }
        }
    }
}
