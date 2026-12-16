package com.ivy.legacy.ui.component.transaction

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import com.ivy.design.system.appearance.FernPalette
import com.ivy.design.system.motion.IvyMotion
import com.ivy.legacy.ui.component.account.AccountMark
import com.ivy.legacy.ui.component.account.LocalAccountColorsInTransactions
import com.ivy.legacy.ui.component.account.primaryColors
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ivy.base.legacy.LegacyTag
import com.ivy.base.legacy.Transaction
import com.ivy.base.model.TransactionType
import com.ivy.data.model.Category
import com.ivy.data.model.CategoryId
import com.ivy.data.model.primitive.ColorInt
import com.ivy.data.model.primitive.IconAsset
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.design.api.LocalTimeConverter
import com.ivy.design.api.LocalTimeFormatter
import com.ivy.design.api.LocalTimeProvider
import com.ivy.design.l0_system.BlueLight
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.design.l1_buildingBlocks.IvyText
import com.ivy.design.l1_buildingBlocks.SpacerHor
import com.ivy.legacy.IvyWalletPreview
import com.ivy.legacy.data.AppBaseData
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.utils.capitalizeLocal
import com.ivy.legacy.utils.dateNowUTC
import com.ivy.legacy.utils.format
import com.ivy.legacy.utils.isNotNullOrBlank
import com.ivy.legacy.utils.timeNowUTC
import com.ivy.design.system.appearance.ColorToken
import com.ivy.design.system.appearance.FernTheme
import com.ivy.design.system.appearance.contentColor
import com.ivy.design.system.appearance.get
import com.ivy.design.system.appearance.readableOn
import com.ivy.navigation.Navigation
import com.ivy.navigation.SharedKeys
import com.ivy.navigation.TransactionsScreen
import com.ivy.navigation.sharedContainer
import com.ivy.navigation.navigation
import com.ivy.ui.R
import com.ivy.ui.time.TimeFormatter
import com.ivy.wallet.domain.data.IvyCurrency
import com.ivy.wallet.ui.theme.Blue
import com.ivy.wallet.ui.theme.Gradient
import com.ivy.wallet.ui.theme.Gray
import com.ivy.wallet.ui.theme.Green
import com.ivy.wallet.ui.theme.GreenDark
import com.ivy.wallet.ui.theme.IvyDark
import com.ivy.wallet.ui.theme.Orange
import com.ivy.wallet.ui.theme.components.ItemIconSDefaultIcon
import com.ivy.wallet.ui.theme.components.IvyButton
import com.ivy.wallet.ui.theme.components.IvyIcon
import com.ivy.wallet.ui.theme.findContrastTextColor
import com.ivy.wallet.ui.theme.gradientExpenses
import com.ivy.wallet.ui.theme.gradientIncome
import com.ivy.wallet.ui.theme.toComposeColor
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID

@Suppress("LongMethod")
@Deprecated("Old design system. Use `:ivy-design` and Material3")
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
            time = transactionTime(transaction),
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
                            it.toAmount.toDouble().format(IvyCurrency.getDecimalPlaces(toAccountCurrency))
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
            val payGetButtonColor = FernTheme.palette[if (isExpense) ColorToken.Expense else ColorToken.Income]
            Row {
                IvyButton(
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

                IvyButton(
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
            ?: if (includeTime) transactionTime(transaction) else null
    }

/** The time of day of a transaction that happened, in the device's 12 or 24 hour format; null for a planned one. */
@Composable
internal fun transactionTime(transaction: Transaction): String? {
    val local = with(LocalTimeConverter.current) { transaction.dateTime?.toLocalDateTime() }
    return with(LocalTimeFormatter.current) { local?.toLocalTime()?.format() }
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
    Row(
        modifier = Modifier.padding(start = 20.dp, end = BodyHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (transaction.type == TransactionType.TRANSFER) {
            Column(modifier = Modifier.weight(1f)) {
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
                modifier = Modifier.weight(1f),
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
                    animationSpec = IvyMotion.standard(ChipCrossfadeMillis),
                    label = "account_chip",
                )

                TransactionBadge(
                    text = account?.name ?: stringResource(R.string.deleted),
                    backgroundColor = accountBackgroundColor,
                    icon = account?.icon,
                    defaultIcon = R.drawable.ic_custom_account_s,
                    logo = account?.takeIf { colored },
                    modifier = Modifier.testTag("transaction_account_chip"),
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

        if (time != null) {
            Spacer(Modifier.width(8.dp))
            // Neutral on purpose: the colour belongs to the amount, never to the time.
            Text(
                modifier = Modifier.testTag("transaction_time"),
                text = time,
                style = UI.typo.nC.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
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

        IvyText(
            text = text,
            typo = UI.typo.c.style(
                color = contrastColor,
                fontWeight = FontWeight.ExtraBold
            )
        )

        SpacerHor(width = 20.dp)
    }
}

private const val TransferHeaderGradientThreshold = 0.35f
private const val ChipCrossfadeMillis = 200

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
    val spec = IvyMotion.standard<Color>(ChipCrossfadeMillis)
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

    Row(
        modifier = Modifier
            .clip(UI.shapes.rFull)
            .drawBehind {
                drawRect(
                    Brush.horizontalGradient(
                        0f to fromColor,
                        TransferHeaderGradientThreshold to fromColor,
                        (1f - TransferHeaderGradientThreshold) to toColor,
                        1f to toColor,
                    )
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(8.dp))

        val accountContrastColor = if (colored) findContrastTextColor(fromColor) else UI.colors.pureInverse

        TransactionAccountLogoOrIcon(
            account = account?.takeIf { colored },
            iconName = account?.icon,
            defaultIcon = R.drawable.ic_custom_account_s,
            tint = accountContrastColor,
        )

        Spacer(Modifier.width(4.dp))

        Text(
            modifier = Modifier
                .padding(vertical = 8.dp),
            // used toString() in case of null
            text = account?.name.toString(),
            style = UI.typo.c.style(
                fontWeight = FontWeight.ExtraBold,
                color = accountContrastColor
            )
        )

        Spacer(Modifier.width(12.dp))

        IvyIcon(icon = R.drawable.ic_arrow_right, tint = accountContrastColor)

        Spacer(Modifier.width(12.dp))

        val toAccountContrastColor = if (colored) findContrastTextColor(toColor) else UI.colors.pureInverse

        TransactionAccountLogoOrIcon(
            account = toAccount?.takeIf { colored },
            iconName = toAccount?.icon,
            defaultIcon = R.drawable.ic_custom_account_s,
            tint = toAccountContrastColor,
        )

        Spacer(Modifier.width(4.dp))

        Text(
            modifier = Modifier
                .padding(vertical = 8.dp),
            // used toString() in case of null
            text = toAccount?.name.toString(),
            style = UI.typo.c.style(
                fontWeight = FontWeight.ExtraBold,
                color = toAccountContrastColor
            )
        )

        Spacer(Modifier.width(20.dp))
    }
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
    IvyIcon(
        modifier = Modifier.background(style.gradient.asHorizontalBrush(), CircleShape),
        icon = style.icon,
        tint = style.iconTint
    )
}

// Right-aligned so amounts line up down the list; the currency is secondary, so smaller.
@Composable
private fun TransactionAmountText(amount: Double, currency: String, color: Color) {
    Row(Modifier.testTag("transaction_amount")) {
        Text(
            modifier = Modifier
                .alignByBaseline()
                .testTag("amount_currency_b1"),
            text = amount.format(currency),
            style = UI.typo.nB1.style(fontWeight = FontWeight.Bold, color = color),
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            modifier = Modifier.alignByBaseline(),
            text = currency,
            style = UI.typo.nC.style(fontWeight = FontWeight.Normal, color = color),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private val BodyHorizontalPadding = 24.dp
private val BodyGap = 12.dp
private val MinTextWidth = 96.dp

/**
 * Icon on the left, the texts in the middle and the amount on the right, all centred on one line. A long amount
 * (or a large font) that would leave the texts less than [MinTextWidth] moves under them instead, so neither is
 * squeezed to nothing or cut off.
 */
@Composable
private fun TransactionBodyRow(
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    amount: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Box { icon() }
            Box { text() }
            Box { amount() }
        },
    ) { (iconM, textM, amountM), constraints ->
        val gap = BodyGap.roundToPx()
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val iconP = iconM.measure(loose)
        val amountP = amountM.measure(loose)
        val sideBySide = width - iconP.width - amountP.width - 2 * gap >= MinTextWidth.roundToPx()
        val textWidth = if (sideBySide) width - iconP.width - amountP.width - 2 * gap else width - iconP.width - gap
        val textP = textM.measure(Constraints(maxWidth = textWidth.coerceAtLeast(0)))
        val lineHeight = maxOf(iconP.height, textP.height, if (sideBySide) amountP.height else 0)
        val height = if (sideBySide) lineHeight else lineHeight + gap / 2 + amountP.height
        layout(width, height) {
            iconP.placeRelative(0, (lineHeight - iconP.height) / 2)
            textP.placeRelative(iconP.width + gap, (lineHeight - textP.height) / 2)
            if (sideBySide) {
                amountP.placeRelative(width - amountP.width, (lineHeight - amountP.height) / 2)
            } else {
                amountP.placeRelative(width - amountP.width, lineHeight + gap / 2)
            }
        }
    }
}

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
            // Income and expense badges carry a white arrow (black only on a fill too light for it), as on Home's
            // overview cards; the other kinds keep the black-or-white pick that reads best.
            iconTint = if (money) findContrastTextColor(color) else color.contentColor(),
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
    IvyWalletPreview {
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
    IvyWalletPreview {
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
    IvyWalletPreview {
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
    IvyWalletPreview {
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
    IvyWalletPreview {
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
    IvyWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val acc1 = Account(name = "DSK Bank", color = Green.toArgb(), icon = "bank")
            val acc2 = Account(name = "Revolut", color = IvyDark.toArgb(), icon = "revolut")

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
    IvyWalletPreview {
        LazyColumn(Modifier.fillMaxSize()) {
            val acc1 = Account(name = "DSK Bank", color = Green.toArgb(), icon = "bank")
            val acc2 = Account(
                name = "Revolut",
                currency = "EUR",
                color = IvyDark.toArgb(),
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
