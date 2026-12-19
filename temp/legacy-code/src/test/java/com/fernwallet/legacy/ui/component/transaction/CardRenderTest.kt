package com.fernwallet.legacy.ui.component.transaction

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import app.cash.paparazzi.DeviceConfig
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.account.LocalAccountColorsInTransactions
import com.fernwallet.ui.testing.PaparazziRenderTest
import kotlinx.collections.immutable.persistentListOf
import java.awt.image.BufferedImage
import java.math.BigDecimal
import java.time.Instant
import kotlin.math.abs

/** Renders one [TransactionCard] and reports where its tagged parts ended up and how their text was laid out. */
abstract class CardRenderTest(deviceConfig: DeviceConfig = DeviceConfig.PIXEL_6_PRO) :
    PaparazziRenderTest(deviceConfig) {

    protected val account = Account(name = "SLICE CC", color = 0xFF3F51B5.toInt())
    protected val savings = Account(name = "Savings", color = 0xFF009688.toInt())
    protected val noon: Instant = Instant.parse("2025-03-14T12:22:00Z")

    /** The frame is scaled down from the layout's pixels by [scale]. */
    protected class Rendered(
        val image: BufferedImage,
        val bounds: Map<String, Rect>,
        val texts: Map<String, TextLayoutResult>,
        val scale: Float,
    ) {
        operator fun get(tag: String): Rect = checkNotNull(bounds[tag]) { "no node tagged $tag" }

        fun text(tag: String): TextLayoutResult = checkNotNull(texts[tag]) { "no text tagged $tag" }

        /**
         * Every character of the text is drawn: no line ends in an ellipsis, the last line reaches the end of the
         * text, and the text is not wider than the space it was given.
         */
        fun showsAllOf(tag: String): Boolean = text(tag).let { layout ->
            (0 until layout.lineCount).none { layout.isLineEllipsized(it) } &&
                layout.getLineEnd(layout.lineCount - 1, visibleEnd = true) == layout.layoutInput.text.length &&
                layout.size.width <= layout.layoutInput.constraints.maxWidth
        }

        /** How many characters of the text show, before any ellipsis. */
        fun visibleCharacters(tag: String): Int = text(tag).let { it.getLineEnd(it.lineCount - 1, visibleEnd = true) }

        /** The colour drawn at ([x], [y]), in the layout's pixels. */
        fun colorAt(x: Float, y: Float): Color = Color(
            image.getRGB(
                (x * scale).toInt().coerceIn(0, image.width - 1),
                (y * scale).toInt().coerceIn(0, image.height - 1),
            )
        )

        /** Whether the pixel at ([x], [y]) is [color], to within what scaling the frame blurs. */
        fun isColorAt(x: Float, y: Float, color: Color): Boolean = colorAt(x, y).toArgb().let { drawn ->
            channelsClose(drawn, color.toArgb())
        }

        fun pixelsOf(tag: String, color: Color): Int {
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
    }

    protected fun renderCard(
        transaction: Transaction,
        appearance: AppearanceSettings = AppearanceSettings.Default,
        accounts: List<Account> = listOf(account, savings),
        theme: Theme = Theme.DARK,
        accountColors: Boolean = false,
    ): Rendered {
        val found = mutableMapOf<String, Rect>()
        val texts = mutableMapOf<String, TextLayoutResult>()
        var rootWidth = 0
        val image = render {
            FernWalletPreview(theme, appearance) {
                val view = LocalView.current
                Box(
                    Modifier.onGloballyPositioned {
                        rootWidth = view.width
                        Tags.forEach { tag -> view.node(tag)?.let { found[tag] = it.boundsInRoot } }
                        TextTags.forEach { tag ->
                            val results = mutableListOf<TextLayoutResult>()
                            view.node(tag)?.config?.getOrNull(SemanticsActions.GetTextLayoutResult)
                                ?.action?.invoke(results)
                            results.firstOrNull()?.let { texts[tag] = it }
                        }
                    }
                ) {
                    CompositionLocalProvider(LocalAccountColorsInTransactions provides accountColors) {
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
        }
        return Rendered(image, found, texts, image.width / rootWidth.toFloat())
    }

    protected fun transaction(
        title: String? = "Groceries",
        description: String? = null,
        amount: String = "86.40",
        type: TransactionType = TransactionType.EXPENSE,
        from: Account = account,
        to: Account = savings,
    ) = Transaction(
        accountId = from.id,
        toAccountId = if (type == TransactionType.TRANSFER) to.id else null,
        title = title,
        description = description,
        amount = BigDecimal(amount),
        toAmount = BigDecimal(amount),
        dateTime = noon,
        type = type,
    )

    private fun View.node(tag: String) = (this as? RootForTest)?.semanticsOwner
        ?.getAllSemanticsNodes(mergingEnabled = false)
        ?.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private companion object {
        val Tags = listOf(
            "transaction_card", "transaction_time", "transaction_account_chip", "transaction_amount",
            "amount_currency_b1", "transaction_currency", "transfer_route", "transfer_from_name", "transfer_to_name",
            "transaction_title", "transaction_type_icon", "transfer_from_icon", "transfer_arrow", "transfer_to_icon",
        )
        val TextTags = listOf(
            "amount_currency_b1",
            "transaction_currency",
            "transfer_from_name",
            "transfer_to_name",
            "transaction_title",
        )
        const val ColourTolerance = 24
    }
}
