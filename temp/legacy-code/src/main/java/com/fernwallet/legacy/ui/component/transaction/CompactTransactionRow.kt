package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.foundation.background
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
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.ui.component.account.LocalAccountColorsInTransactions
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.isNotNullOrBlank
import com.fernwallet.navigation.SharedKeys
import com.fernwallet.navigation.sharedContainer
import com.fernwallet.ui.R
import com.fernwallet.ui.component.FernTransactionRow
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.ui.theme.components.FernIcon

/** The gap above a compact row; the card's is 10 dp. */
internal val CompactRowTopPadding: Dp = 4.dp

/**
 * The compact density of a history row (DSN-03): the main facts of [TransactionCard], one line high. Same
 * amount, same colour rules, same shared container, click and return pulse. Upcoming and overdue items keep
 * their cards, which carry the Pay and Skip actions.
 *
 * What a row does NOT show, compared with the card (a choice the user makes with the Appearance switch, whose
 * text says so):
 * - the description and the tags;
 * - the category badge (its icon and colour) and the account chip (its icon, logo and colour; only a dot of the
 *   account colour is kept when "account colours" is on), and the two shortcuts they are: tapping the category
 *   opens its transactions, tapping the account opens its screen. Open the transaction to reach them;
 * - the gradient of a transfer's From and To chips (the line says "From → To");
 * - search highlighting in the description (the title is still highlighted), so a match found only in a
 *   description is not visible in the list.
 * An untitled row leads with its category name or time, as the card does.
 */
@Composable
fun CompactTransactionRow(
    baseData: AppBaseData,
    transaction: Transaction,
    highlight: String?,
    modifier: Modifier = Modifier,
    selection: RowSelection? = null,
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
            val converted = transaction.toAmount.toDouble().format(FernCurrency.getDecimalPlaces(toCurrency))
            "$route · $converted $toCurrency"
        } else {
            route
        }
    } else {
        // An untitled row already leads with its category, so the line below doesn't repeat it.
        listOfNotNull(account?.name ?: deleted, categoryName.takeIf { transaction.title.isNotNullOrBlank() })
            .joinToString(" · ")
    }

    val selectionLabels = SelectionLabels(
        stringResource(R.string.selection_select),
        stringResource(R.string.selection_selected),
        stringResource(R.string.selection_not_selected),
    )
    val accent = FernTheme.palette[ColorToken.Accent]

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = CompactRowTopPadding)
            .sharedContainer(SharedKeys.transaction(transaction.id), UI.shapes.r4)
            .clip(UI.shapes.r4)
            .selectableRow(selection, selectionLabels) {
                if (account != null) {
                    onClick(transaction)
                }
            }
            .background(UI.colors.medium, UI.shapes.r4)
            .background(selectedTint(selection, accent), UI.shapes.r4)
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
                FernIcon(
                    modifier = Modifier.background(style.gradient.asHorizontalBrush(), CircleShape),
                    icon = style.icon,
                    tint = style.iconTint,
                    // The only place the row says income, expense or transfer: the amount has no sign.
                    contentDescription = stringResource(
                        when (transaction.type) {
                            TransactionType.INCOME -> R.string.income
                            TransactionType.EXPENSE -> R.string.expense
                            TransactionType.TRANSFER -> R.string.transfer
                        }
                    ),
                )
            },
        )
    }
}

/**
 * Whether a history item is drawn as a compact row. Only transactions that happened: an unpaid (planned) one, which
 * Search can return, keeps its card because that is where its due date and its pay or skip actions are.
 */
fun usesCompactRow(compactSetting: Boolean, transaction: com.fernwallet.base.legacy.Transaction): Boolean =
    compactSetting && transaction.dateTime != null
