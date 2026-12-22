package com.fernwallet.creditcards

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.fernwallet.base.legacy.Theme
import com.fernwallet.creditcards.pay.PayCreditCardUi
import com.fernwallet.creditcards.pay.PayEvent
import com.fernwallet.creditcards.pay.PaySource
import com.fernwallet.creditcards.pay.PayState
import com.fernwallet.creditcards.ui.AmountLine
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.amount.AmountPrivacy
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.testing.PaparazziRenderTest
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** Hide balance on the credit card screens: what is owed must not show up on the Pay screen in any other form. */
class CreditCardPrivacyTest : PaparazziRenderTest() {
    private val today = LocalDate.of(2026, 3, 10)

    private fun state(amount: String = "", overpayment: BigDecimal? = null) = PayState(
        loading = false,
        notFound = false,
        cardName = "Travel card",
        currency = "EUR",
        outstanding = BigDecimal("4321.00"),
        remainingDue = BigDecimal("1234.56"),
        suggestedAmount = BigDecimal("1234.56"),
        minimumDueRemaining = null,
        sources = persistentListOf(PaySource(UUID(5, 1), "Salary", "EUR")),
        source = PaySource(UUID(5, 1), "Salary", "EUR"),
        amount = amount,
        sourceAmount = "",
        date = today,
        note = "",
        overpayment = overpayment,
        errors = emptySet(),
        today = today,
        saving = false,
        converting = false,
    )

    private fun SemanticsNode.words(): String {
        val text = config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
        return "$text|$description"
    }

    private fun SemanticsNode.shownText(): String =
        config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()

    /** Nodes that show dots and have no spoken replacement for them: TalkBack would read "bullet bullet...". */
    private fun List<SemanticsNode>.readAsDots(): List<String> = filter { node ->
        val spoken = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        "\u2022" in node.shownText() && (spoken == null || "\u2022" in spoken)
    }.map { it.shownText() }

    private fun List<SemanticsNode>.everything(): String = joinToString("\n") { it.words() }

    /** Renders the Pay screen with [privacy] and returns what is on it, and the events it sent. */
    private fun pay(
        privacy: AmountPrivacy,
        state: PayState,
        act: (List<SemanticsNode>) -> Unit = {},
    ): Pair<List<SemanticsNode>, List<PayEvent>> {
        val events = mutableListOf<PayEvent>()
        val nodes = renderSemanticNodes(whileLaidOut = act) {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalAmountPrivacy provides privacy) {
                    PayCreditCardUi(state = state, onEvent = { events += it })
                }
            }
        }
        return nodes to events
    }

    @Test
    fun `with Hide balance on the Pay screen shows no amount and does not fill one in`() {
        val (nodes, events) = pay(AmountPrivacy(hideBalance = true), state(overpayment = BigDecimal("77.77")))

        val all = nodes.everything()
        listOf("1,234", "4,321", "77.77").forEach { all.contains(it) shouldBe false }
        events.filterIsInstance<PayEvent.Amount>() shouldBe emptyList()
        // Every hidden figure on the screen, the chips included, is spoken as "Amount hidden".
        nodes.count { "\u2022" in it.shownText() } shouldBeGreaterThan 0
        nodes.readAsDots() shouldBe emptyList()
    }

    @Test
    fun `a hidden overpayment warning is spoken as Amount hidden, never as dots`() {
        val (nodes, _) = pay(AmountPrivacy(hideBalance = true), state(overpayment = BigDecimal("77.77")))

        val warning = nodes.map { it.words() }.single { it.contains("more than you owe") }
        warning.contains("Amount hidden") shouldBe true
        nodes.filter { it.words().contains("more than you owe") }.forEach {
            val spoken = it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            spoken?.contains("\u2022") shouldBe false
        }
    }

    @Test
    fun `a hidden quick amount shows the amount first instead of filling the field, and is never highlighted`() {
        val privacy = AmountPrivacy(hideBalance = true)
        // The typed amount equals the statement's: highlighting the chip would say what the hidden figure is.
        val (nodes, events) = pay(privacy, state(amount = "1234.56")) { all ->
            all.first { it.words().startsWith("Statement") }.config[SemanticsActions.OnClick].action?.invoke()
        }

        nodes.first { it.words().startsWith("Statement") }.config[SemanticsProperties.Selected] shouldBe false
        events.filterIsInstance<PayEvent.Amount>() shouldBe emptyList()
        privacy.peekingBalance shouldBe true
    }

    @Test
    fun `a hidden quick amount is spoken with its label, and is still a selectable button that can be tapped`() {
        val (nodes, _) = pay(AmountPrivacy(hideBalance = true), state())

        val chip = nodes.first { it.shownText().startsWith("Statement") }
        chip.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() shouldBe
            "Statement \u00b7 Amount hidden"
        chip.config.getOrNull(SemanticsProperties.Role) shouldBe Role.RadioButton
        chip.config.getOrNull(SemanticsProperties.Selected) shouldBe false
        (chip.config.getOrNull(SemanticsActions.OnClick) != null) shouldBe true
    }

    @Test
    fun `with nothing hidden the Pay screen fills in the statement amount and shows the figures`() {
        val (nodes, events) = pay(AmountPrivacy(), state(overpayment = BigDecimal("77.77")))

        nodes.everything().contains("1,234.56") shouldBe true
        nodes.everything().contains("77.77") shouldBe true
        events.filterIsInstance<PayEvent.Amount>().map { it.value } shouldBe listOf("1234.56")
    }

    @Test
    fun `a due date stays readable while the amounts around it are hidden`() {
        val nodes = renderSemanticNodes {
            FernWalletPreview(Theme.LIGHT) {
                CompositionLocalProvider(LocalAmountPrivacy provides AmountPrivacy(hideBalance = true)) {
                    Column {
                        AmountLine(label = "Due date", value = "15 Mar 2026", maskable = false)
                        AmountLine(label = "Remaining due", value = "1,234.56 EUR")
                    }
                }
            }
        }

        val all = nodes.everything()
        all.contains("15 Mar 2026") shouldBe true
        all.contains("1,234") shouldBe false
    }
}
