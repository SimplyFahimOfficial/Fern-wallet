package com.ivy.legacy.ui.component.transaction

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.design.api.LocalTimeConverter
import com.ivy.design.l0_system.UI
import com.ivy.design.system.appearance.ColorToken
import com.ivy.design.system.appearance.FernTheme
import com.ivy.design.system.appearance.get
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.ui.component.account.LocalAccountColorsInTransactions
import com.ivy.legacy.utils.format
import com.ivy.legacy.utils.isNotNullOrBlank
import com.ivy.navigation.SharedKeys
import com.ivy.navigation.sharedContainer
import com.ivy.ui.R
import com.ivy.ui.component.FernTransactionRow
import com.ivy.wallet.domain.data.IvyCurrency
import com.ivy.wallet.ui.theme.components.IvyIcon

/** The gap above a compact row; the card's is 10 dp. */
internal val CompactRowTopPadding: Dp = 4.dp

/**
 * The compact density of a history row (DSN-03): the same facts as [TransactionCard], one line high. Same
 * amount, same sign and colour rules, same shared container, click and return pulse. Upcoming and overdue items
 * keep their cards, which carry the Pay and Skip actions.
 */
@Composable
internal fun CompactTransactionRow(
    baseData: AppBaseData,
    transaction: Transaction,
    highlight: String?,
    modifier: Modifier = Modifier,
    onClick: (Transaction) -> Unit,
) {
    val account = remember(baseData.accounts, transaction.accountId) {
        baseData.accounts.find { it.id == transaction.accountId }
    }
    val toAccount = remember(baseData.accounts, transaction.toAccountId) {
        baseData.accounts.find { it.id == transaction.toAccountId }
    }
    val currency = account?.currency ?: baseData.baseCurrency
    val toCurrency = toAccount?.currency ?: baseData.baseCurrency
    val style = amountTypeStyle(
        transactionType = transaction.type,
        dueDate = with(LocalTimeConverter.current) { transaction.dueDate?.toLocalDateTime() },
        background = UI.colors.medium,
        palette = FernTheme.palette,
    )

    val mark = SpanStyle(
        background = FernTheme.palette[ColorToken.Accent].copy(alpha = HighlightAlpha),
        fontWeight = FontWeight.Black,
    )
    val untitled = untitledText(transaction, baseData.categories)
    val title = if (transaction.title.isNotNullOrBlank()) {
        highlightMatches(transaction.title!!, highlight, mark)
    } else {
        AnnotatedString(untitled.orEmpty())
    }

    val deleted = stringResource(R.string.deleted)
    val categoryName = category(transaction.categoryId, baseData.categories)?.name?.value
    val secondary = if (transaction.type == TransactionType.TRANSFER) {
        val route = "${account?.name ?: deleted} → ${toAccount?.name ?: deleted}"
        if (toCurrency != currency) {
            val converted = transaction.toAmount.toDouble().format(IvyCurrency.getDecimalPlaces(toCurrency))
            "$route · $converted $toCurrency"
        } else {
            route
        }
    } else {
        // An untitled row already leads with its category, so the line below doesn't repeat it.
        listOfNotNull(account?.name ?: deleted, categoryName.takeIf { transaction.title.isNotNullOrBlank() })
            .joinToString(" · ")
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = CompactRowTopPadding)
            .sharedContainer(SharedKeys.transaction(transaction.id), UI.shapes.r4)
            .clip(UI.shapes.r4)
            .clickable {
                if (account != null) {
                    onClick(transaction)
                }
            }
            .background(UI.colors.medium, UI.shapes.r4)
            .returnPulse(transaction.id)
            .testTag("transaction_card")
    ) {
        FernTransactionRow(
            title = title,
            secondary = secondary,
            amount = transaction.amount.toDouble().format(currency),
            currency = currency,
            amountColor = style.textColor,
            accountDot = if (LocalAccountColorsInTransactions.current) account?.primaryColor() else null,
            leading = {
                IvyIcon(
                    modifier = Modifier.background(style.gradient.asHorizontalBrush(), CircleShape),
                    icon = style.icon,
                    tint = style.iconTint,
                )
            },
        )
    }
}
