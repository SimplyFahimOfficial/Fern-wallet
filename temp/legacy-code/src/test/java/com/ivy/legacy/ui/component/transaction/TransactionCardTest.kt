package com.ivy.legacy.ui.component.transaction

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import com.ivy.base.legacy.Theme
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.design.system.appearance.AppearancePreset
import com.ivy.design.system.appearance.AppearanceSettings
import com.ivy.design.system.appearance.ColorToken
import com.ivy.design.system.appearance.resolve
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.datamodel.Account
import com.ivy.ui.testing.PaparazziRenderTest
import com.ivy.ui.testing.SemanticTestPalette
import io.kotest.assertions.withClue
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import java.awt.image.BufferedImage
import java.math.BigDecimal
import java.time.Instant
import kotlin.math.abs

/** The transaction card: time on the chip row's right edge, money colours on the amount and icon only. */
class TransactionCardTest : PaparazziRenderTest() {
    private val account = Account(name = "SLICE CC", color = 0xFF3F51B5.toInt())
    private val transfer = Account(name = "Savings", color = 0xFF009688.toInt())
    private val noon: Instant = Instant.parse("2025-03-14T12:22:00Z")

    // The frame is scaled down from the layout's pixels by [scale].
    private class Rendered(val image: BufferedImage, val bounds: Map<String, Rect>, val scale: Float) {
        operator fun get(tag: String): Rect = checkNotNull(bounds[tag]) { "no node tagged $tag" }
    }

    private fun renderCard(
        transaction: Transaction,
        appearance: AppearanceSettings = AppearanceSettings.Default,
        accounts: List<Account> = listOf(account, transfer),
        theme: Theme = Theme.DARK,
    ): Rendered {
        val found = mutableMapOf<String, Rect>()
        var rootWidth = 0
        val image = render {
            IvyWalletPreview(theme, appearance) {
                val view = LocalView.current
                Box(
                    Modifier.onGloballyPositioned {
                        rootWidth = view.width
                        Tags.forEach { tag -> view.boundsOf(tag)?.let { found[tag] = it } }
                    }
                ) {
                    TransactionCard(
                        baseData = AppBaseData(
                            baseCurrency = "USD",
                            categories = persistentListOf(),
                            accounts = persistentListOf(*accounts.toTypedArray()),
                        ),
                        transaction = transaction,
                        onPayOrGet = {},
                        onClick = {},
                    )
                }
            }
        }
        return Rendered(image, found, image.width / rootWidth.toFloat())
    }

    private fun expense(
        title: String? = "Groceries",
        description: String? = null,
        amount: String = "86.40",
        type: TransactionType = TransactionType.EXPENSE,
    ) = Transaction(
        accountId = account.id,
        toAccountId = if (type == TransactionType.TRANSFER) transfer.id else null,
        title = title,
        description = description,
        amount = BigDecimal(amount),
        toAmount = BigDecimal(amount),
        dateTime = noon,
        type = type,
    )

    @Test
    fun `the time ends on the amount's right edge and is centred on the account chip`() {
        listOf(
            expense(title = "Groceries"),
            expense(title = "Groceries", description = "Weekly shop, paid with the points of last month"),
            expense(title = null),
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
        val untitled = renderCard(expense(title = null))
        val titled = renderCard(expense(title = "Groceries"))

        // The icon and the title share one line, so a title adds no height of its own over the bare card.
        (titled["transaction_card"].height - untitled["transaction_card"].height) shouldBeLessThanOrEqual 24f
    }

    @Test
    fun `a long account name, a long title and a large amount stay inside the card without overlapping`() {
        val card = renderCard(
            expense(
                title = "A very long title that goes on and on and on and on and on",
                description = "A long note ".repeat(12),
                amount = "123456789.12",
            ),
            accounts = listOf(
                Account(name = "An account with a really very long name indeed", color = 0xFF3F51B5.toInt()),
            ),
        )
        val outer = card["transaction_card"]

        listOf("transaction_time", "transaction_account_chip", "transaction_amount").forEach { tag ->
            withClue(tag) {
                (card[tag].right) shouldBeLessThanOrEqual outer.right
                (outer.left) shouldBeLessThanOrEqual card[tag].left
            }
        }
        // The chip leaves the time its own space.
        card["transaction_account_chip"].right shouldBeLessThanOrEqual card["transaction_time"].left
    }

    @Test
    fun `the time and a transfer keep their neutral colours while an expense is red`() {
        val palette = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)
        val expenseColor = palette.colors.getValue(ColorToken.Expense)

        val expenseCard = renderCard(expense())
        withClue("amount") { expenseCard.pixelsOf("transaction_amount", expenseColor) shouldBeGreaterThan MinPixels }
        withClue("time") { expenseCard.pixelsOf("transaction_time", expenseColor) shouldBe 0 }
        // The icon's disc is the expense colour too.
        withClue("icon") { expenseCard.pixelsOf("transaction_card", expenseColor) shouldBeGreaterThan 2 * MinPixels }

        val transferCard = renderCard(expense(type = TransactionType.TRANSFER))
        withClue("transfer") { transferCard.pixelsOf("transaction_card", expenseColor) shouldBe 0 }
        withClue("transfer time") {
            transferCard.pixelsOf("transaction_time", palette.colors.getValue(ColorToken.Transfer)) shouldBe 0
        }
        transferCard["transaction_time"].right shouldBe (transferCard["transaction_amount"].right plusOrMinus 1f)
    }

    @Test
    fun `an income is green and a user's own expense colour wins over the default`() {
        val palette = AppearanceSettings.Default.resolve(dark = true, trueBlack = false)
        val income = renderCard(expense(type = TransactionType.INCOME))
        income.pixelsOf("transaction_amount", palette.colors.getValue(ColorToken.Income)) shouldBeGreaterThan MinPixels

        val custom = SemanticTestPalette[ColorToken.Expense]
        val own = renderCard(expense(), appearance = SemanticTestPalette.appearance)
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

    private fun Rendered.pixelsOf(tag: String, color: Color): Int {
        val area = this[tag]
        val target = color.toArgb()
        var count = 0
        for (y in (area.top * scale).toInt()..(area.bottom * scale).toInt().coerceAtMost(image.height - 1)) {
            for (x in (area.left * scale).toInt()..(area.right * scale).toInt().coerceAtMost(image.width - 1)) {
                if (channelsClose(image.getRGB(x, y), target)) count++
            }
        }
        return count
    }

    // Scaling blends the edges of glyphs, so "the colour" is anything this close to it.
    private fun channelsClose(a: Int, b: Int): Boolean = (0..2).all { i ->
        abs(((a shr (8 * i)) and 0xFF) - ((b shr (8 * i)) and 0xFF)) <= ColourTolerance
    }

    private fun View.boundsOf(tag: String): Rect? = (this as? RootForTest)?.semanticsOwner
        ?.getAllSemanticsNodes(mergingEnabled = false)
        ?.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        ?.boundsInRoot

    private companion object {
        val Tags = listOf("transaction_card", "transaction_time", "transaction_account_chip", "transaction_amount")
        const val MinPixels = 40
        const val ColourTolerance = 24
    }
}
