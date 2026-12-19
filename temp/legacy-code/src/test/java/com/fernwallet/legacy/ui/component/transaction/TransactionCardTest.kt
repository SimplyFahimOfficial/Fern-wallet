package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.ui.graphics.Color
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.system.appearance.AppearancePreset
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.appearance.contrastRatio
import com.fernwallet.design.system.appearance.resolve
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.ui.testing.SemanticTestPalette
import io.kotest.assertions.withClue
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeGreaterThan as floatAbove
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Test
import java.time.Instant

/** The transaction card: time on the chip row's right edge, money colours on the amount and icon only. */
class TransactionCardTest : CardRenderTest() {
    private val darkPalette: FernPalette = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)

    @Test
    fun `the time ends on the amount's right edge and is centred on the account chip`() {
        listOf(
            transaction(title = "Groceries"),
            transaction(title = "Groceries", description = "Weekly shop, paid with the points of last month"),
            transaction(title = null),
        ).forEach { transaction ->
            val card = renderCard(transaction)
            withClue(transaction.title) {
                card["transaction_time"].right shouldBe (card["transaction_amount"].right plusOrMinus 1f)
                card["transaction_time"].center.y shouldBe (card["transaction_account_chip"].center.y plusOrMinus 1.5f)
            }
        }
    }

    @Test
    fun `a card without a title is not taller than it needs to be for its icon and amount`() {
        val untitled = renderCard(transaction(title = null))
        val titled = renderCard(transaction(title = "Groceries"))

        // The icon and the title share one line, so a title adds no height of its own over the bare card.
        (titled["transaction_card"].height - untitled["transaction_card"].height) shouldBeLessThanOrEqual 24f
    }

    @Test
    fun `a long account name, a long title and a large amount stay inside the card without overlapping`() {
        val long = Account(name = "An account with a really very long name indeed", color = 0xFF3F51B5.toInt())
        val longTransaction = transaction(
            title = "A very long title that goes on and on and on and on and on",
            description = "A long note ".repeat(12),
            amount = "123456789.12",
            from = long,
        )
        val card = renderCard(longTransaction, accounts = listOf(long))
        val outer = card["transaction_card"]

        // The card found the account: a missing one would show the short "Deleted" chip, so the chip of the long name
        // must be wider than that one, or this test would say nothing about the account name.
        val deleted = renderCard(longTransaction, accounts = emptyList())
        card["transaction_account_chip"].width floatAbove deleted["transaction_account_chip"].width
        listOf("transaction_time", "transaction_account_chip", "transaction_amount").forEach { tag ->
            withClue(tag) {
                card[tag].right shouldBeLessThanOrEqual outer.right
                outer.left shouldBeLessThanOrEqual card[tag].left
            }
        }
        // The chip leaves the time its own space.
        card["transaction_account_chip"].overlaps(card["transaction_time"]) shouldBe false
        card.showsAllOf("amount_currency_b1") shouldBe true
    }

    @Test
    fun `the time and a transfer keep their neutral colours while an expense is red`() {
        val expenseColor = darkPalette.colors.getValue(ColorToken.Expense)

        val expenseCard = renderCard(transaction())
        withClue("amount") { expenseCard.pixelsOf("transaction_amount", expenseColor) shouldBeGreaterThan MinPixels }
        withClue("time") { expenseCard.pixelsOf("transaction_time", expenseColor) shouldBe 0 }
        // The icon's disc is the expense colour too.
        withClue("icon") { expenseCard.pixelsOf("transaction_card", expenseColor) shouldBeGreaterThan 2 * MinPixels }

        val transferCard = renderCard(transaction(type = TransactionType.TRANSFER))
        withClue("transfer") { transferCard.pixelsOf("transaction_card", expenseColor) shouldBe 0 }
        transferCard["transaction_time"].right shouldBe (transferCard["transaction_amount"].right plusOrMinus 1f)
    }

    @Test
    fun `an income is green and a user's own expense colour wins over the default`() {
        val income = renderCard(transaction(type = TransactionType.INCOME))
        income.pixelsOf("transaction_amount", darkPalette.colors.getValue(ColorToken.Income)) shouldBeGreaterThan
            MinPixels

        val custom = SemanticTestPalette[ColorToken.Expense]
        val own = renderCard(transaction(), appearance = SemanticTestPalette.appearance)
        own.pixelsOf("transaction_amount", custom) shouldBeGreaterThan MinPixels
        own.pixelsOf("transaction_time", custom) shouldBe 0
    }

    @Test
    fun `the expense colour is a red in every preset in light and dark`() {
        AppearancePreset.entries.filter { it != AppearancePreset.System }.forEach { preset ->
            listOf(true, false).forEach { dark ->
                val color = AppearanceSettings.Default.copy(preset = preset).resolve(dark, trueBlack = false)
                    .colors.getValue(ColorToken.Expense)
                withClue("$preset dark=$dark") {
                    (color.red > color.green * 2f && color.red > color.blue * 2f) shouldBe true
                }
            }
        }
    }

    @Test
    fun `the arrow on a badge is white where white reads and dark on the default income green`() {
        listOf(true, false).forEach { dark ->
            val palette = AppearanceSettings.Default.resolve(dark, trueBlack = false)
            val expense = amountTypeStyle(TransactionType.EXPENSE, null, Color.Gray, palette)
            val income = amountTypeStyle(TransactionType.INCOME, null, Color.Gray, palette)

            withClue("expense dark=$dark") {
                expense.iconTint shouldBe Color.White
                contrastRatio(expense.iconTint, palette.colors.getValue(ColorToken.Expense)) shouldBeGreaterThanOrEqual
                    3f
            }
            withClue("income dark=$dark") {
                income.iconTint shouldNotBe Color.White
                contrastRatio(income.iconTint, palette.colors.getValue(ColorToken.Income)) shouldBeGreaterThanOrEqual
                    4.5f
            }
        }
    }

    @Test
    fun `the Pay button of a planned expense is not recoloured red, but follows the user's own expense colour`() {
        val planned = transaction().copy(dateTime = null, dueDate = Instant.now().plusSeconds(5 * 24 * 3600L))
        val expenseColor = darkPalette.colors.getValue(ColorToken.Expense)

        val default = renderCard(planned)
        withClue("default") { default.pixelsOf("transaction_card", expenseColor) shouldBe 0 }

        val custom = SemanticTestPalette[ColorToken.Expense]
        val own = renderCard(planned, appearance = SemanticTestPalette.appearance)
        // The button is a wide filled area, far more than the glyphs of an amount.
        withClue("own") { own.pixelsOf("transaction_card", custom) shouldBeGreaterThan 20 * MinPixels }
    }

    private companion object {
        const val MinPixels = 40
    }
}
