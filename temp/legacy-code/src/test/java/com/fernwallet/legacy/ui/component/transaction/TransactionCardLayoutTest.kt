package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.cash.paparazzi.DeviceConfig
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.base.model.TransactionType
import com.fernwallet.legacy.datamodel.Account
import io.kotest.assertions.withClue
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual as intAtLeast
import io.kotest.matchers.ints.shouldBeLessThanOrEqual as intAtMost
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith

/** Where a render test puts the card: a 320 dp or a 411 dp wide phone, at the system's font sizes. */
enum class CardScreen(val widthPx: Int, val fontScale: Float) {
    Narrow(widthPx = 1120, fontScale = 1f),
    NarrowLargeFont(widthPx = 1120, fontScale = 2f),
    Wide(widthPx = 1440, fontScale = 1f),
    Wide15(widthPx = 1440, fontScale = 1.5f),
    WideLargeFont(widthPx = 1440, fontScale = 2f),
}

/**
 * Whatever the width, the font size, the amount or the account names: an amount and its currency are always complete,
 * and both accounts of a transfer can be told apart. A very long account name wraps to two lines and then ends in an
 * ellipsis on purpose (the card does not grow without limit), but enough of it stays to know which account it is.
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
    fun `an amount that does not fit moves under the title, which keeps the full width and stays complete`() {
        val title = "Rent for the flat"
        val wide = renderCard(transaction(title = title, amount = "9999999999999.99"))
        val short = renderCard(transaction(title = title, amount = "86.40"))

        withClue(screen.name) {
            // The amount is complete and ends on the time's right edge, which is the card's inner right edge.
            wide.showsAllOf("amount_currency_b1") shouldBe true
            wide.inside("transaction_amount")
            wide["transaction_amount"].right shouldBe (wide["transaction_time"].right plusOrMinus 1f)

            // The title is complete in both cases (it may take several lines, never an ellipsis).
            wide.showsAllOf("transaction_title") shouldBe true
            short.showsAllOf("transaction_title") shouldBe true

            // Placement: under the title and the icon, not beside them.
            wide["transaction_amount"].top shouldBeGreaterThanOrEqual wide["transaction_title"].bottom
            wide["transaction_amount"].top shouldBeGreaterThanOrEqual wide["transaction_type_icon"].bottom

            // The title keeps the width beside the icon, up to the card's inner right edge, so it takes no more
            // lines than when the short amount shares its row.
            wide["transaction_title"].left shouldBe (short["transaction_title"].left plusOrMinus 1f)
            wide["transaction_title"].right shouldBeLessThanOrEqual wide["transaction_time"].right
            wide.text("transaction_title").lineCount intAtMost short.text("transaction_title").lineCount

            // A short amount never draws over the title: beside it, centred on the icon's line, when that leaves the
            // title its room (a large font on a narrow screen does not), else under it like the long one.
            short["transaction_title"].overlaps(short["transaction_amount"]) shouldBe false
            val beside = short["transaction_amount"].top < short["transaction_title"].bottom
            if (beside) {
                short["transaction_title"].right shouldBeLessThanOrEqual short["transaction_amount"].left
                short["transaction_amount"].center.y shouldBe
                    (short["transaction_type_icon"].center.y plusOrMinus 1.5f)
            }
            // On the wider screen there is room for 86.40 beside the title, at either font size.
            if (screen == CardScreen.WideLargeFont || screen == CardScreen.Wide15) beside shouldBe true
        }
    }

    @Test
    fun `each account of a transfer sits on its own colour, in one row and when the route takes two lines`() {
        assertRouteColours(
            from = Account(name = "Revolut Business Euro Savings Account", color = Light.toArgb()),
            to = Account(name = "Interactive Brokers Margin Account", color = Dark.toArgb()),
            fromColor = Light,
            toColor = Dark,
        )
    }

    @Test
    fun `a short name before a long one keeps the arrow and both names on their own colours`() {
        assertRouteColours(
            from = Account(name = "Cash", color = Light.toArgb()),
            to = Account(name = "Interactive Brokers Margin Account", color = Dark.toArgb()),
            fromColor = Light,
            toColor = Dark,
            oneRowOn = CardScreen.Wide,
        )
    }

    @Test
    fun `a long name before a short one, with the colours reversed, keeps every part readable`() {
        assertRouteColours(
            from = Account(name = "Revolut Business Euro Savings Account", color = Dark.toArgb()),
            to = Account(name = "Cash", color = Light.toArgb()),
            fromColor = Dark,
            toColor = Light,
            oneRowOn = CardScreen.Wide,
        )
    }

    @Test
    fun `two short names on a dark and a light colour keep every part readable`() {
        assertRouteColours(
            from = Account(name = "Cash", color = Dark.toArgb()),
            to = Account(name = "Bank", color = Light.toArgb()),
            fromColor = Dark,
            toColor = Light,
        )
    }

    /**
     * The colour drawn behind each part of the route is the one its ink was chosen for. In one row: the "from" icon,
     * the "from" name and the arrow are on [fromColor] and the "to" icon and name on [toColor], wherever the
     * measured names put them. In two rows: the first row is [fromColor], the second [toColor]. A route that must
     * be one row on [oneRowOn] is checked to be.
     */
    private fun assertRouteColours(
        from: Account,
        to: Account,
        fromColor: Color,
        toColor: Color,
        oneRowOn: CardScreen? = null,
    ) {
        val card = renderCard(
            transaction(type = TransactionType.TRANSFER, from = from, to = to),
            accounts = listOf(from, to),
            accountColors = true,
        )
        val route = card["transfer_route"]
        val fromName = card["transfer_from_name"]
        val toName = card["transfer_to_name"]
        val twoLines = toName.top >= fromName.bottom
        // Above the text, inside the route: only the background is there (and past its rounded corners).
        val topEdge = route.top + EdgeInset

        withClue("${screen.name}, two lines = $twoLines") {
            if (screen == oneRowOn) twoLines shouldBe false
            if (screen == CardScreen.NarrowLargeFont && from.name.length > 20 && to.name.length > 20) {
                twoLines shouldBe true
            }
            if (twoLines) {
                // First line all "from", second all "to": each name and icon is read on its own account's colour.
                val x = route.right - EndInset
                card.isColorAt(x, fromName.center.y, fromColor) shouldBe true
                card.isColorAt(x, toName.center.y, toColor) shouldBe true
                card.isColorAt(route.left + StartInset, fromName.center.y, fromColor) shouldBe true
                card.isColorAt(route.left + StartInset, toName.center.y, toColor) shouldBe true
            } else {
                mapOf(
                    "from icon" to (card["transfer_from_icon"].center.x to fromColor),
                    "from name" to (fromName.center.x to fromColor),
                    "arrow" to (card["transfer_arrow"].center.x to fromColor),
                    "to icon" to (card["transfer_to_icon"].center.x to toColor),
                    "to name" to (toName.center.x to toColor),
                ).forEach { (part, where) ->
                    withClue(part) { card.isColorAt(where.first, topEdge, where.second) shouldBe true }
                }
                // The names and the arrow keep their order, so the colour change fits between the arrow and the
                // "to" icon.
                card["transfer_arrow"].right shouldBeLessThanOrEqual card["transfer_to_icon"].left
                fromName.right shouldBeLessThanOrEqual card["transfer_arrow"].left
            }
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
        val Light = Color(0xFFFFEB3B)
        val Dark = Color(0xFF0D1B3E)

        // Layout pixels in from the route's edges that are past its rounded corners and its icons.
        const val StartInset = 20f
        const val EndInset = 12f
        const val EdgeInset = 8f
    }
}
