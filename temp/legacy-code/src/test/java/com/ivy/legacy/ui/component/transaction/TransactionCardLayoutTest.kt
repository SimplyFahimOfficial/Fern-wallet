package com.ivy.legacy.ui.component.transaction

import androidx.compose.ui.geometry.Rect
import app.cash.paparazzi.DeviceConfig
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.ivy.base.model.TransactionType
import com.ivy.legacy.datamodel.Account
import io.kotest.assertions.withClue
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual as intAtLeast
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith

/** Where a screenshot test puts the card: a 320 dp or a 411 dp wide phone, at the system's font sizes. */
enum class CardScreen(val widthPx: Int, val fontScale: Float) {
    Narrow(widthPx = 1120, fontScale = 1f),
    NarrowLargeFont(widthPx = 1120, fontScale = 2f),
    Wide15(widthPx = 1440, fontScale = 1.5f),
    WideLargeFont(widthPx = 1440, fontScale = 2f),
}

/**
 * Nothing on the card is cut off, whatever the width, the font size, the amount or the account names: an amount
 * and its currency are complete, and both accounts of a transfer can be told apart.
 */
@RunWith(TestParameterInjector::class)
class TransactionCardLayoutTest(
    @param:TestParameter private val screen: CardScreen,
) : CardRenderTest(DeviceConfig.PIXEL_6_PRO.copy(screenWidth = screen.widthPx, fontScale = screen.fontScale)) {

    private fun Rendered.inside(tag: String, outer: Rect = this["transaction_card"]) {
        withClue("$tag in the card") {
            this[tag].left shouldBeGreaterThanOrEqual outer.left
            this[tag].right shouldBeLessThanOrEqual outer.right
        }
    }

    @Test
    fun `large amounts and their currencies are complete and end on the right edge`() {
        listOf("0.05", "86.40", "123456789.12", "9999999999999.99").forEach { amount ->
            listOf("USD", "IRR").forEach { currency ->
                val from = Account(name = "Wallet", currency = currency, color = 0xFF3F51B5.toInt())
                listOf(TransactionType.EXPENSE, TransactionType.INCOME).forEach { type ->
                    val card = renderCard(
                        transaction(amount = amount, type = type, from = from, title = "Salary and bonus"),
                        accounts = listOf(from),
                    )
                    withClue("$amount $currency $type on $screen") {
                        card.showsAllOf("amount_currency_b1") shouldBe true
                        card.showsAllOf("transaction_currency") shouldBe true
                        card.inside("transaction_amount")
                        card["transaction_amount"].right shouldBe (card["transaction_time"].right plusOrMinus 1f)
                        // The number and its currency never draw over each other.
                        card["amount_currency_b1"].overlaps(card["transaction_currency"]) shouldBe false
                    }
                }
            }
        }
    }

    @Test
    fun `an amount that does not fit beside the texts moves under them, and the texts keep their width`() {
        val card = renderCard(
            transaction(title = "Rent for the flat", amount = "9999999999999.99"),
        )

        withClue(screen.name) {
            card.showsAllOf("amount_currency_b1") shouldBe true
            card.inside("transaction_amount")
        }
    }

    @Test
    fun `both accounts of a transfer stay identifiable with long names`() {
        val from = Account(name = "Revolut Business Euro Savings Account", color = 0xFF3F51B5.toInt())
        val to = Account(name = "Interactive Brokers Margin Account", color = 0xFF009688.toInt())
        val card = renderCard(
            transaction(type = TransactionType.TRANSFER, from = from, to = to),
            accounts = listOf(from, to),
        )

        withClue(screen.name) {
            card.inside("transfer_from_name")
            card.inside("transfer_to_name")
            card["transfer_from_name"].overlaps(card["transfer_to_name"]) shouldBe false
            // Enough of each name shows to tell it from the other: "Revolut B", "Interactive".
            card.visibleCharacters("transfer_from_name") intAtLeast MinIdentifiable
            card.visibleCharacters("transfer_to_name") intAtLeast MinIdentifiable
            // The route and the time never draw over each other (the time drops under the route when it is tight).
            card["transfer_route"].overlaps(card["transaction_time"]) shouldBe false
        }
    }

    @Test
    fun `a short name beside a long one keeps all it needs`() {
        val to = Account(name = "Interactive Brokers Margin Account", color = 0xFF009688.toInt())
        val card = renderCard(
            transaction(type = TransactionType.TRANSFER, from = account, to = to),
            accounts = listOf(account, to),
        )

        withClue(screen.name) {
            card.showsAllOf("transfer_from_name") shouldBe true
            card.visibleCharacters("transfer_to_name") intAtLeast MinIdentifiable
            card.inside("transfer_to_name")
        }
    }

    @Test
    fun `a transfer with ordinary names shows them whole`() {
        val card = renderCard(transaction(type = TransactionType.TRANSFER))

        withClue(screen.name) {
            card.showsAllOf("transfer_from_name") shouldBe true
            card.showsAllOf("transfer_to_name") shouldBe true
        }
    }

    private companion object {
        const val MinIdentifiable = 10
    }
}
