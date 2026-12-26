package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.getValue
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.legacy.ui.component.account.AccountMark
import com.fernwallet.legacy.ui.component.account.LocalAccountColorsInTransactions
import com.fernwallet.legacy.ui.component.account.primaryColors
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.LegacyTag
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.design.api.LocalTimeConverter
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.api.LocalTimeProvider
import com.fernwallet.design.l0_system.BlueLight
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.FernText
import com.fernwallet.design.l1_buildingBlocks.SpacerHor
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.utils.capitalizeLocal
import com.fernwallet.legacy.utils.dateNowUTC
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.isNotNullOrBlank
import com.fernwallet.legacy.utils.timeNowUTC
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.appearance.expenseInk
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.onBadge
import com.fernwallet.design.system.appearance.readableOn
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.SharedKeys
import com.fernwallet.navigation.TransactionsScreen
import com.fernwallet.navigation.sharedContainer
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.ui.time.TimeFormatter
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.ui.theme.Blue
import com.fernwallet.wallet.ui.theme.Gradient
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.Green
import com.fernwallet.wallet.ui.theme.GreenDark
import com.fernwallet.wallet.ui.theme.FernDark
import com.fernwallet.wallet.ui.theme.Orange
import com.fernwallet.wallet.ui.theme.components.ItemIconSDefaultIcon
import com.fernwallet.wallet.ui.theme.components.FernButton
import com.fernwallet.wallet.ui.theme.components.FernIcon
import com.fernwallet.wallet.ui.theme.findContrastTextColor
import com.fernwallet.wallet.ui.theme.gradientExpenses
import com.fernwallet.wallet.ui.theme.gradientIncome
import com.fernwallet.wallet.ui.theme.toComposeColor
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID

@Suppress("LongMethod")
@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Composable
fun TransactionCard(
    baseData: AppBaseData,
    transaction: Transaction,
    onPayOrGet: (Transaction) -> Unit,
    modifier: Modifier = Modifier,
    onSkipTransaction: (Transaction) -> Unit = {},
    highlight: String? = null,
    selection: RowSelection? = null,
    onClick: (Transaction) -> Unit,
) {
    // Looked up once per card and data change instead of on every recomposition.
    val account = remember(baseData.accounts, transaction.accountId) {
        baseData.accounts.find { it.id == transaction.accountId }
    }
    val toAccount = remember(baseData.accounts, transaction.toAccountId) {
        baseData.accounts.find { it.id == transaction.toAccountId }
    }
    val selectionLabels = SelectionLabels(
        stringResource(R.string.selection_select),
        stringResource(R.string.selection_selected),
        stringResource(R.string.selection_not_selected),
    )
    val accent = FernTheme.palette[ColorToken.Accent]

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 10.dp)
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
        val transactionCurrency = account?.currency ?: baseData.baseCurrency

        val toAccountCurrency = toAccount?.currency ?: baseData.baseCurrency

        // Compact vertical rhythm: transaction cards are scanned in long lists.
        Spacer(Modifier.height(12.dp))

        TransactionHeaderRow(
            transaction = transaction,
            categories = baseData.categories,
            accounts = baseData.accounts,
            time = transactionTime(transaction.dateTime, LocalTimeConverter.current, LocalTimeFormatter.current),
        )

        Spacer(Modifier.height(10.dp))

        val style = amountTypeStyle(
            transactionType = transaction.type,
            dueDate = with(LocalTimeConverter.current) { transaction.dueDate?.toLocalDateTime() },
            background = UI.colors.medium,
            palette = FernTheme.palette,
        )
        TransactionBodyRow(
            modifier = Modifier.padding(horizontal = BodyHorizontalPadding),
            icon = { TransactionTypeIcon(style) },
            text = {
                TransactionCardTexts(
                    transaction = transaction,
                    untitledText = untitledText(transaction, baseData.categories, includeTime = false),
                    highlight = highlight,
                    convertedAmount = transaction.takeIf {
                        it.type == TransactionType.TRANSFER && toAccountCurrency != transactionCurrency
                    }?.let {
                        "${
                            it.toAmount.toDouble().format(FernCurrency.getDecimalPlaces(toAccountCurrency))
                        } $toAccountCurrency"
                    },
                )
            },
            amount = { TransactionAmountText(transaction.amount.toDouble(), transactionCurrency, style.textColor) },
        )

        if (transaction.dueDate != null && transaction.dateTime == null) {
            // Pay/Get button
            Spacer(Modifier.height(12.dp))
            val isExpense = transaction.type == TransactionType.EXPENSE
            val payGetButtonColor = FernTheme.palette.let { it[if (isExpense) it.expenseInk() else ColorToken.Income] }
            Row {
                FernButton(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 24.dp),
                    text = stringResource(R.string.skip),
                    wrapContentMode = false,
                    backgroundGradient = Gradient.solid(UI.colors.pure),
                    textStyle = UI.typo.b2.style(
                        color = UI.colors.pureInverse,
                        fontWeight = FontWeight.Bold
                    )
                ) {
                    onSkipTransaction(transaction)
                }

                Spacer(Modifier.width(8.dp))

                FernButton(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 24.dp),
                    text = if (isExpense) stringResource(R.string.pay) else stringResource(R.string.get),
                    wrapContentMode = false,
                    backgroundGradient = if (isExpense) gradientExpenses() else gradientIncome(),
                    textStyle = UI.typo.b2.style(
                        color = payGetButtonColor.contentColor(),
                        fontWeight = FontWeight.Bold
                    )
                ) {
                    onPayOrGet(transaction)
                }
            }
        }

        if (transaction.tags.isNotEmpty()) {
            TransactionTags(transaction.tags)
        }

        Spacer(Modifier.height(12.dp))
    }
}

// What an untitled row leads with instead of only its account chip: the category, else (compact rows, which have no
// time of their own) the time. The card shows its time in the top row.
@Composable
internal fun untitledText(transaction: Transaction, categories: List<Category>, includeTime: Boolean = true): String? =
    when {
        transaction.title.isNotNullOrBlank() -> null
        else -> category(transaction.categoryId, categories)?.name?.value
            ?: if (includeTime) {
                transactionTime(transaction.dateTime, LocalTimeConverter.current, LocalTimeFormatter.current)
            } else {
                null
            }
    }

/**
 * The time of day of a transaction that happened, in the device's 12 or 24 hour format; null for a planned one. Not
 * composable: a composable that returns a value can't be skipped (the compose-stability check rejects it).
 */
internal fun transactionTime(dateTime: Instant?, converter: TimeConverter, formatter: TimeFormatter): String? {
    val local = with(converter) { dateTime?.toLocalDateTime() }
    return with(formatter) { local?.toLocalTime()?.format() }
}

@Composable
private fun TransactionCardTexts(
    transaction: Transaction,
    untitledText: String?,
    highlight: String?,
    convertedAmount: String?,
) {
    val mark = SpanStyle(
        background = FernTheme.palette[ColorToken.Accent].copy(alpha = HighlightAlpha),
        fontWeight = FontWeight.Black,
    )
    // Emits only what exists, so a card with just a title has no gaps for the missing lines.
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TransactionDueDateText(transaction)
        TransactionTitleText(transaction, untitledText, highlight, mark)
        TransactionDescriptionText(transaction, highlight, mark)
        if (convertedAmount != null) {
            Text(text = convertedAmount, style = UI.typo.nB2.style(color = Gray, fontWeight = FontWeight.Normal))
        }
    }
}

@Composable
private fun TransactionDueDateText(transaction: Transaction) {
    if (transaction.dueDate != null) {
        val timeFormatter = LocalTimeFormatter.current
        val timeProvider = LocalTimeProvider.current
        Text(
            text = stringResource(
                R.string.due_on,
                with(timeFormatter) {
                    transaction.dueDate!!.formatLocal(
                        TimeFormatter.Style.DateOnly(includeWeekDay = true)
                    )
                }
            ).uppercase(),
            style = UI.typo.nC.style(
                color = if (transaction.dueDate!!.isAfter(timeProvider.utcNow())) {
                    UI.colors.orange
                } else {
                    UI.colors.gray
                },
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@Composable
private fun TransactionTitleText(
    transaction: Transaction,
    untitledText: String?,
    highlight: String?,
    mark: SpanStyle,
) {
    if (transaction.title.isNotNullOrBlank()) {
        Text(
            modifier = Modifier.testTag("transaction_title"),
            text = highlightMatches(transaction.title!!, highlight, mark),
            style = UI.typo.b1.style(
                fontWeight = FontWeight.ExtraBold,
                color = UI.colors.pureInverse
            )
        )
    } else if (untitledText != null) {
        Text(
            text = untitledText,
            style = UI.typo.b1.style(
                fontWeight = FontWeight.ExtraBold,
                color = UI.colors.pureInverse
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TransactionDescriptionText(
    transaction: Transaction,
    highlight: String?,
    mark: SpanStyle,
) {
    val description = getTransactionDescription(transaction)
    if (!description.isNullOrBlank()) {
        Text(
            text = highlightMatches(description, highlight, mark),
            style = UI.typo.nC.style(
                color = UI.colors.gray,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
internal const val HighlightAlpha = 0.3f

/** [text] with every case-insensitive occurrence of [query] styled with [mark]. */
fun highlightMatches(text: String, query: String?, mark: SpanStyle): AnnotatedString {
    val needle = query?.trim().orEmpty()
    if (needle.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var from = text.indexOf(needle, ignoreCase = true)
        while (from >= 0) {
            addStyle(mark, from, from + needle.length)
            from = text.indexOf(needle, startIndex = from + needle.length, ignoreCase = true)
        }
    }
}

@Composable
private fun ColumnScope.TransactionTags(tags: ImmutableList<LegacyTag>) {
    Spacer(Modifier.height(12.dp))

    // A plain scrollable Row: a nested lazy layout per card is costly for a few short tags.
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        // Tag Text
        Text(
            text = "Tags:",
            style = UI.typo.nC.style(
                color = UI.colors.gray,
                fontWeight = FontWeight.Normal
            )
        )

        Spacer(modifier = Modifier.width(8.dp))

        tags.forEach { tag ->
            Text(
                text = "#${tag.name}",
                style = UI.typo.nC.style(
                    color = BlueLight,
                    fontWeight = FontWeight.Normal
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransactionHeaderRow(
    transaction: Transaction,
    categories: List<Category>,
    accounts: List<Account>,
    time: String?,
) {
    val nav = navigation()

    val category = category(
        categoryId = transaction.categoryId,
        categories = categories
    )

    // The chips lead and the time closes the row, on the same right edge as the amount below (BodyHorizontalPadding).
    TransactionHeaderLayout(
        modifier = Modifier.padding(start = 20.dp, end = BodyHorizontalPadding),
        chips = {
            if (transaction.type == TransactionType.TRANSFER) {
                Column {
                    if (category != null) {
                        CategoryBadgeDisplay(category, nav)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    TransferHeader(
                        accounts = accounts,
                        transaction = transaction,
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (category != null) {
                        CategoryBadgeDisplay(category, nav)
                    }

                    val account = account(
                        accountId = transaction.accountId,
                        accounts = accounts
                    )

                    val colored = LocalAccountColorsInTransactions.current && account != null
                    val accountBackgroundColor by animateColorAsState(
                        targetValue = account?.takeIf { colored }?.primaryColor() ?: UI.colors.pure,
                        animationSpec = FernMotion.standard(ChipCrossfadeMillis),
                        label = "account_chip",
                    )

                    TransactionBadge(
                        text = account?.name ?: stringResource(R.string.deleted),
                        backgroundColor = accountBackgroundColor,
                        icon = account?.icon,
                        defaultIcon = R.drawable.ic_custom_account_s,
                        modifier = Modifier.testTag("transaction_account_chip"),
                        logo = account?.takeIf { colored },
                    ) {
                        account?.let {
                            nav.navigateTo(
                                TransactionsScreen(
                                    accountId = account.id,
                                    categoryId = null
                                )
                            )
                        }
                    }
                }
            }
        },
        // Neutral on purpose: the colour belongs to the amount, never to the time.
        time = time?.let {
            {
                Text(
                    modifier = Modifier.testTag("transaction_time"),
                    text = it,
                    style = UI.typo.nC.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
    )
}

@Composable
fun CategoryBadgeDisplay(
    category: Category,
    nav: Navigation,
) {
    TransactionBadge(
        text = category.name.value,
        backgroundColor = category.color.value.toComposeColor(),
        icon = category.icon?.id,
        defaultIcon = R.drawable.ic_custom_category_s
    ) {
        // Navigation logic
        nav.navigateTo(
            TransactionsScreen(
                accountId = null,
                categoryId = category.id.value
            )
        )
    }
}

@Composable
private fun getTransactionDescription(transaction: Transaction): String? {
    val paidFor = with(LocalTimeConverter.current) {
        transaction.paidFor?.toLocalDateTime()
    }
    return when {
        transaction.description.isNotNullOrBlank() -> transaction.description!!
        transaction.recurringRuleId != null &&
                transaction.dueDate == null &&
                paidFor != null -> {
            stringResource(
                R.string.bill_paid,
                paidFor.month.name.lowercase().capitalizeLocal(),
                paidFor.year.toString()
            )
        }

        else -> null
    }
}

@Composable
private fun TransactionBadge(
    text: String,
    backgroundColor: Color,
    icon: String?,
    @DrawableRes
    defaultIcon: Int,
    modifier: Modifier = Modifier,
    // An account whose logo, if it has one, replaces the icon.
    logo: Account? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(UI.shapes.rFull)
            .background(backgroundColor, UI.shapes.rFull)
            .clickable {
                onClick()
            }
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpacerHor(width = 8.dp)

        val contrastColor = findContrastTextColor(backgroundColor)

        TransactionAccountLogoOrIcon(account = logo, iconName = icon, defaultIcon = defaultIcon, tint = contrastColor)

        SpacerHor(width = 4.dp)

        FernText(
            text = text,
            typo = UI.typo.c.style(
                color = contrastColor,
                fontWeight = FontWeight.ExtraBold
            )
        )

        SpacerHor(width = 20.dp)
    }
}

private const val ChipCrossfadeMillis = 200
private val TransferPillCorner = 24.dp

/**
 * From -> To pill. With account colours on, it runs from the From account's colour to the To
 * account's (their gradient's ends, for gradient backgrounds), each side's text picking black or
 * white for its own colour. The colours cross-fade when the setting changes and are read only
 * while drawing, so the fade doesn't recompose the row.
 */
@Composable
private fun TransferHeader(
    accounts: List<Account>,
    transaction: Transaction,
) {
    val account = remember(accounts, transaction) {
        accounts.find { transaction.accountId == it.id }
    }
    val toAccount = remember(accounts, transaction) {
        accounts.find { transaction.toAccountId == it.id }
    }
    val colored = LocalAccountColorsInTransactions.current && account != null && toAccount != null
    val neutral = UI.colors.pure
    val spec = FernMotion.standard<Color>(ChipCrossfadeMillis)
    val fromColor by animateColorAsState(
        if (colored) account!!.primaryColor() else neutral,
        spec,
        label = "transfer_from",
    )
    val toColor by animateColorAsState(
        if (colored) toAccount!!.primaryColor(last = true) else neutral,
        spec,
        label = "transfer_to",
    )

    val fromContrast = if (colored) findContrastTextColor(fromColor) else UI.colors.pureInverse
    val toContrast = if (colored) findContrastTextColor(toColor) else UI.colors.pureInverse

    TransferRouteLayout(
        modifier = Modifier
            .testTag("transfer_route")
            // Corners as round as the single line's capsule, but not an oval when the route takes two lines.
            .clip(RoundedCornerShape(TransferPillCorner)),
        // Read while drawing only, so the cross-fade doesn't recompose the row.
        fromColor = { fromColor },
        toColor = { toColor },
        fromInk = fromContrast,
        toInk = toContrast,
        fromIcon = {
            TransactionAccountLogoOrIcon(
                account = account?.takeIf { colored },
                iconName = account?.icon,
                defaultIcon = R.drawable.ic_custom_account_s,
                tint = fromContrast,
            )
        },
        fromName = {
            TransferAccountName(
                // used toString() in case of null
                name = account?.name.toString(),
                color = fromContrast,
                tag = "transfer_from_name",
            )
        },
        arrow = { tint -> FernIcon(icon = R.drawable.ic_arrow_right, tint = tint) },
        toIcon = {
            TransactionAccountLogoOrIcon(
                account = toAccount?.takeIf { colored },
                iconName = toAccount?.icon,
                defaultIcon = R.drawable.ic_custom_account_s,
                tint = toContrast,
            )
        },
        toName = {
            TransferAccountName(
                name = toAccount?.name ?: stringResource(R.string.deleted),
                color = toContrast,
                tag = "transfer_to_name",
            )
        },
    )
}

// Wraps to two lines and only then ends in an ellipsis, on purpose: more than that would make the card tall
// (see TransferRouteLayout, which also moves the route to two lines before it shortens a name).
@Composable
private fun TransferAccountName(name: String, color: Color, tag: String) {
    Text(
        modifier = Modifier
            .padding(vertical = 8.dp)
            .testTag(tag),
        text = name,
        style = UI.typo.c.style(fontWeight = FontWeight.ExtraBold, color = color),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Shows an account logo when available, otherwise its regular icon. */
@Composable
private fun TransactionAccountLogoOrIcon(
    account: Account?,
    iconName: String?,
    @DrawableRes defaultIcon: Int,
    tint: Color,
) {
    if (account != null) {
        AccountMark(
            appearance = account.appearance,
            name = account.name,
            color = account.color.toComposeColor(),
            iconName = iconName,
            tint = tint,
            defaultIcon = defaultIcon,
            size = 18.dp,
        )
    } else {
        ItemIconSDefaultIcon(iconName = iconName, defaultIcon = defaultIcon, tint = tint)
    }
}

// The colour the account stands for on chips: its colour, or its gradient's start (or end).
internal fun Account.primaryColor(last: Boolean = false): Color =
    appearance.primaryColors(color.toComposeColor()).let { if (last) it.last() else it.first() }

@Composable
fun TypeAmountCurrency(
    transactionType: TransactionType,
    dueDate: LocalDateTime?,
    currency: String,
    amount: Double,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("type_amount_currency"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(24.dp))

        val style = amountTypeStyle(transactionType, dueDate, UI.colors.medium, FernTheme.palette)

        TransactionTypeIcon(style)

        Spacer(Modifier.width(12.dp))
        Spacer(Modifier.weight(1f))

        TransactionAmountText(amount, currency, style.textColor)

        Spacer(Modifier.width(24.dp))
    }
}

@Composable
private fun TransactionTypeIcon(style: AmountTypeStyle) {
    FernIcon(
        modifier = Modifier
            .testTag("transaction_type_icon")
            .background(style.gradient.asHorizontalBrush(), CircleShape),
        icon = style.icon,
        tint = style.iconTint
    )
}

// Right-aligned so amounts line up down the list; the currency is secondary, so smaller. Never cut: see
// TransactionAmountLayout.
@Composable
private fun TransactionAmountText(amount: Double, currency: String, color: Color) {
    TransactionAmountLayout(
        modifier = Modifier.testTag("transaction_amount"),
        amount = {
            Text(
                modifier = Modifier.testTag("amount_currency_b1"),
                text = amount.format(currency),
                style = UI.typo.nB1.style(fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.End),
            )
        },
        currency = {
            Text(
                modifier = Modifier.testTag("transaction_currency"),
                text = currency,
                style = UI.typo.nC.style(fontWeight = FontWeight.Normal, color = color, textAlign = TextAlign.End),
            )
        },
    )
}

private val BodyHorizontalPadding = 24.dp

/** Colours and icon of an amount by what kind of transaction it is (shared by the card and the compact row). */
internal fun amountTypeStyle(
    transactionType: TransactionType,
    dueDate: LocalDateTime?,
    background: Color,
    palette: FernPalette,
): AmountTypeStyle {
    // Colours come from Settings > Appearance; text is nudged until it reads on the card.
    fun styleOf(@DrawableRes icon: Int, token: ColorToken, money: Boolean = false) = palette[token].let { color ->
        AmountTypeStyle(
            icon = icon,
            gradient = Gradient(color, color),
            // Income and expense badges carry a white arrow where it reads (3:1), as on Home's overview cards, and
            // a dark one where it does not (the default income green); the other kinds keep the pick that reads best.
            iconTint = if (money) color.onBadge() else color.contentColor(),
            textColor = color.readableOn(background),
        )
    }
    return when (transactionType) {
        TransactionType.INCOME -> styleOf(R.drawable.ic_income, ColorToken.Income, money = true)
        TransactionType.EXPENSE -> when {
            dueDate != null && dueDate.isAfter(timeNowUTC()) ->
                styleOf(R.drawable.ic_expense, ColorToken.Upcoming)

            dueDate != null && dueDate.isBefore(dateNowUTC().atStartOfDay()) ->
                styleOf(R.drawable.ic_overdue, ColorToken.Overdue)

            else -> styleOf(R.drawable.ic_expense, ColorToken.Expense, money = true)
        }

        TransactionType.TRANSFER -> styleOf(R.drawable.ic_transfer, ColorToken.Transfer)
    }
}

internal data class AmountTypeStyle(
    @DrawableRes val icon: Int,
    val gradient: Gradient,
    val iconTint: Color,
    val textColor: Color
)

@Preview
@Composable
private fun PreviewUpcomingExpense() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val cash = Account(name = "Cash", Green.toArgb())
            val food = Category(
                name = NotBlankTrimmedString.unsafe("Food"),
                color = ColorInt(Blue.toArgb()),
                icon = null,
                id = CategoryId(UUID.randomUUID()),
                orderNum = 0.0,
            )

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(food),
                        accounts = persistentListOf(cash)
                    ),
                    transaction = Transaction(
                        accountId = cash.id,
                        title = "Lidl pazar",
                        categoryId = food.id.value,
                        amount = 250.75.toBigDecimal(),
                        dueDate = timeNowUTC().plusDays(5).toInstant(ZoneOffset.UTC),
                        dateTime = null,
                        type = TransactionType.EXPENSE,
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewUpcomingExpenseBadgeSecondRow() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val cash = Account(name = "Cash", Green.toArgb())
            val food = Category(
                name = NotBlankTrimmedString.unsafe("Food-Travel-Entertaiment-Food"),
                color = ColorInt(Blue.toArgb()),
                icon = null,
                id = CategoryId(UUID.randomUUID()),
                orderNum = 0.0,
            )

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(food),
                        accounts = persistentListOf(cash)
                    ),
                    transaction = Transaction(
                        accountId = cash.id,
                        title = "Lidl pazar",
                        categoryId = food.id.value,
                        amount = 250.75.toBigDecimal(),
                        dueDate = timeNowUTC().plusDays(5).toInstant(ZoneOffset.UTC),
                        dateTime = null,
                        type = TransactionType.EXPENSE,
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewOverdueExpense() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val cash = Account(name = "Cash", color = Green.toArgb())
            val food = Category(
                name = NotBlankTrimmedString.unsafe("Rent"),
                color = ColorInt(Green.toArgb()),
                icon = null,
                id = CategoryId(UUID.randomUUID()),
                orderNum = 0.0,
            )

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(food),
                        accounts = persistentListOf(cash)
                    ),
                    transaction = Transaction(
                        accountId = cash.id,
                        title = "Rent",
                        categoryId = food.id.value,
                        amount = 500.0.toBigDecimal(),
                        dueDate = timeNowUTC().minusDays(5).toInstant(ZoneOffset.UTC),
                        dateTime = null,
                        type = TransactionType.EXPENSE
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewNormalExpense() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val cash = Account(name = "Cash", color = Green.toArgb())
            val food = Category(
                name = NotBlankTrimmedString.unsafe("Bitovi"),
                color = ColorInt(Orange.toArgb()),
                icon = IconAsset.unsafe("groceries"),
                id = CategoryId(UUID.randomUUID()),
                orderNum = 0.0,
            )

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(food),
                        accounts = persistentListOf(cash)
                    ),
                    transaction = Transaction(
                        accountId = cash.id,
                        title = "Близкия магазин",
                        categoryId = food.id.value,
                        amount = 32.51.toBigDecimal(),
                        dateTime = timeNowUTC().toInstant(ZoneOffset.UTC),
                        type = TransactionType.EXPENSE
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewIncome() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val cash = Account(name = "DSK Bank", color = Green.toArgb())
            val category = Category(
                name = NotBlankTrimmedString.unsafe("Salary"),
                color = ColorInt(GreenDark.toArgb()),
                icon = null,
                id = CategoryId(UUID.randomUUID()),
                orderNum = 0.0,
            )

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(category),
                        accounts = persistentListOf(cash)
                    ),
                    transaction = Transaction(
                        accountId = cash.id,
                        title = "Qredo Salary May",
                        categoryId = category.id.value,
                        amount = 8049.70.toBigDecimal(),
                        dateTime = timeNowUTC().toInstant(ZoneOffset.UTC),
                        type = TransactionType.INCOME
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewTransfer() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val acc1 = Account(name = "DSK Bank", color = Green.toArgb(), icon = "bank")
            val acc2 = Account(name = "Revolut", color = FernDark.toArgb(), icon = "revolut")

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(),
                        accounts = persistentListOf(acc1, acc2)
                    ),
                    transaction = Transaction(
                        accountId = acc1.id,
                        toAccountId = acc2.id,
                        title = "Top-up revolut",
                        amount = 1000.0.toBigDecimal(),
                        dateTime = timeNowUTC().toInstant(ZoneOffset.UTC),
                        type = TransactionType.TRANSFER
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}

@Preview
@Composable
private fun PreviewTransfer_differentCurrency() {
    FernWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val acc1 = Account(name = "DSK Bank", color = Green.toArgb(), icon = "bank")
            val acc2 = Account(
                name = "Revolut",
                currency = "EUR",
                color = FernDark.toArgb(),
                icon = "revolut"
            )

            item {
                TransactionCard(
                    baseData = AppBaseData(
                        baseCurrency = "BGN",
                        categories = persistentListOf(),
                        accounts = persistentListOf(acc1, acc2)
                    ),
                    transaction = Transaction(
                        accountId = acc1.id,
                        toAccountId = acc2.id,
                        title = "Top-up revolut",
                        amount = 1000.0.toBigDecimal(),
                        toAmount = 510.toBigDecimal(),
                        dateTime = timeNowUTC().toInstant(ZoneOffset.UTC),
                        type = TransactionType.TRANSFER
                    ),
                    onPayOrGet = {},
                ) {
                }
            }
        }
    }
}
