package com.fernwallet.accounts

import com.fernwallet.ui.component.listItemMotion
import com.fernwallet.ui.glass.ContextAction
import com.fernwallet.ui.glass.FernContextMenu
import com.fernwallet.ui.glass.touchSheen
import com.fernwallet.ui.glass.CardSquash
import com.fernwallet.ui.glass.CardPressedScale
import com.fernwallet.design.system.motion.pressScale
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import com.fernwallet.legacy.ui.component.MissingRatesNotice
import com.fernwallet.legacy.ui.component.account.AccountPaint
import com.fernwallet.legacy.ui.component.account.accountBackground
import com.fernwallet.legacy.ui.component.account.accountPaint
import com.fernwallet.legacy.ui.component.account.AccountMark
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.creditcards.ui.CreditCardTile
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.AccountData
import com.fernwallet.legacy.utils.clickableNoIndication
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.horizontalSwipeListener
import com.fernwallet.legacy.utils.rememberInteractionSource
import com.fernwallet.legacy.utils.rememberSwipeListenerState
import com.fernwallet.navigation.CreditCardDetailsScreen
import com.fernwallet.navigation.EditCreditCardScreen
import com.fernwallet.navigation.SharedKeys
import com.fernwallet.navigation.TransactionsScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.sharedContainer
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.HiddenAmount
import com.fernwallet.ui.amount.LocalAmountPrivacy
import com.fernwallet.ui.amount.hiddenAmount
import com.fernwallet.ui.glass.FloatingBarMetrics
import com.fernwallet.ui.glass.hideBarsOnScroll
import com.fernwallet.ui.rememberScrollPositionListState
import com.fernwallet.wallet.ui.theme.Fern
import com.fernwallet.wallet.ui.theme.components.BalanceRow
import com.fernwallet.wallet.ui.theme.components.BalanceRowMini
import com.fernwallet.wallet.ui.theme.components.ReorderButton
import com.fernwallet.wallet.ui.theme.components.ReorderModalSingleType
import com.fernwallet.wallet.ui.theme.toComposeColor
import kotlinx.collections.immutable.persistentListOf
import java.util.UUID

@Composable
fun BoxWithConstraintsScope.AccountsTab(
    modifier: Modifier = Modifier,
    selected: Boolean = true,
    onBarsVisibleChange: (Boolean) -> Unit = {},
) {
    val viewModel: AccountsViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()

    var wasHidden by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (!selected) wasHidden = true else if (wasHidden) viewModel.onEvent(AccountsEvent.Refresh)
    }

    UI(
        state = uiState,
        onEvent = viewModel::onEvent,
        modifier = modifier,
        barsActive = selected,
        onBarsVisibleChange = onBarsVisibleChange,
    )
}

@Composable
private fun BoxWithConstraintsScope.UI(
    state: AccountsState,
    modifier: Modifier = Modifier,
    onEvent: (AccountsEvent) -> Unit = {},
    // Accounts stays composed under the Home tab: only the tab on screen may show or hide the bar.
    barsActive: Boolean = true,
    onBarsVisibleChange: (Boolean) -> Unit = {},
) {
    val nav = navigation()
    val fernContext = com.fernwallet.legacy.fernWalletCtx()
    var listState = rememberLazyListState()
    if (!state.accountsData.isEmpty()) {
        listState = rememberScrollPositionListState(
            key = "accounts_lazy_column",
            initialFirstVisibleItemIndex = fernContext.accountsListState?.firstVisibleItemIndex ?: 0,
            initialFirstVisibleItemScrollOffset = fernContext.accountsListState?.firstVisibleItemScrollOffset
                ?: 0
        )
    }
    // Cards are listed in their own section below; filter once per data change, not per frame.
    val regularAccounts = remember(state.accountsData) {
        state.accountsData.filter { it.account.type != AccountType.CREDIT_CARD }
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("accounts_lazy_column")
            // The same rule as Home: the bottom bar and + hide while reading down and show on scroll up.
            .hideBarsOnScroll(listState = listState, active = barsActive, onBarsVisibleChange = onBarsVisibleChange)
            .horizontalSwipeListener(
                sensitivity = 200,
                state = rememberSwipeListenerState(),
                onSwipeLeft = {
                    fernContext.selectMainTab(com.fernwallet.legacy.data.model.MainTab.HOME)
                },
                onSwipeRight = {
                    fernContext.selectMainTab(com.fernwallet.legacy.data.model.MainTab.HOME)
                }
            ),
        state = listState,
        // The last card clears the floating bar and the + that stands above it.
        contentPadding = PaddingValues(bottom = FloatingBarMetrics.ContentClearance),
    ) {
        item {
            Spacer(Modifier.height(32.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(24.dp))

                Column {
                    Text(
                        text = stringResource(R.string.accounts),
                        style = UI.typo.b1.style(
                            color = UI.colors.pureInverse,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                }

                Spacer(Modifier.weight(1f))

                ReorderButton {
                    onEvent(
                        AccountsEvent.OnReorderModalVisible(reorderVisible = true)
                    )
                }

                Spacer(Modifier.width(24.dp))
            }
            if (!state.hideTotalBalance) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    // Both numbers are balances, not income and expenses.
                    val privacy = LocalAmountPrivacy.current
                    IncomeExpensesRow(
                        currency = state.baseCurrency,
                        incomeLabel = stringResource(id = R.string.total_balance),
                        income = state.totalBalanceWithoutExcluded.toDoubleOrNull() ?: 0.00,
                        expensesLabel = stringResource(id = R.string.total_balance_excluded),
                        expenses = state.totalBalanceWithExcluded.toDoubleOrNull() ?: 0.00,
                        incomeHidden = privacy.balanceHidden,
                        expensesHidden = privacy.balanceHidden,
                        onReveal = privacy::revealBalance,
                    )
                }
                MissingRatesNotice(currencies = state.missingRates)
                Spacer(Modifier.height(16.dp))
            }
        }
        items(
            items = regularAccounts,
            key = { it.account.id.value },
            contentType = { "account" },
        ) {
            Column(listItemMotion()) {
                Spacer(Modifier.height(16.dp))
                AccountCard(
                    baseCurrency = state.baseCurrency,
                    accountData = it,
                    compactModeEnabled = state.compactAccountsModeEnabled,
                    onReorder = { onEvent(AccountsEvent.OnReorderModalVisible(reorderVisible = true)) },
                    onBalanceClick = {
                        nav.navigateTo(
                            TransactionsScreen(
                                accountId = it.account.id.value,
                                categoryId = null
                            )
                        )
                    }
                ) {
                    nav.navigateTo(
                        TransactionsScreen(
                            accountId = it.account.id.value,
                            categoryId = null
                        )
                    )
                }
            }
        }

        creditCardsSection(
            state = state,
            onAddCard = { nav.navigateTo(EditCreditCardScreen(accountId = null)) },
            onCardClick = { nav.navigateTo(CreditCardDetailsScreen(it)) },
            onCardEdit = { nav.navigateTo(EditCreditCardScreen(accountId = it)) },
        )
    }

    ReorderModalSingleType(
        visible = state.reorderVisible,
        initialItems = state.accountsData,
        dismiss = {
            onEvent(AccountsEvent.OnReorderModalVisible(reorderVisible = false))
        },
        onReordered = {
            onEvent(AccountsEvent.OnReorder(reorderedList = it))
        }
    ) { _, item ->
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 24.dp)
                .padding(vertical = 8.dp),
            text = item.account.name.value,
            style = UI.typo.b1.style(
                color = item.account.color.value.toComposeColor(),
                fontWeight = FontWeight.Bold
            )
        )
    }
}

/** What all the cards owe. A balance: hidden with the rest, shown by a tap. */
@Composable
fun CardsOutstandingTotal(total: Double, currency: String, modifier: Modifier = Modifier) {
    val privacy = LocalAmountPrivacy.current
    val hidden = privacy.balanceHidden
    val style = UI.typo.nC.style(color = UI.colors.gray)
    Row(modifier) {
        Text(text = "${stringResource(R.string.cc_total_outstanding)}: ", style = style)
        Text(
            modifier = if (hidden) Modifier.hiddenAmount(privacy::revealBalance) else Modifier,
            text = if (hidden) HiddenAmount else "${total.format(currency)} $currency",
            style = style,
        )
    }
}

private fun LazyListScope.creditCardsSection(
    state: AccountsState,
    onAddCard: () -> Unit,
    onCardClick: (UUID) -> Unit,
    onCardEdit: (UUID) -> Unit,
) {
    item(key = "credit_cards_header") {
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    modifier = Modifier.semantics { heading() },
                    text = stringResource(R.string.cc_section_title),
                    style = UI.typo.b1.style(color = UI.colors.pureInverse, fontWeight = FontWeight.ExtraBold)
                )
                val total = state.cardsOutstandingTotal
                if (total != null && !state.hideTotalBalance) {
                    CardsOutstandingTotal(total = total, currency = state.baseCurrency)
                }
            }
            Text(
                modifier = Modifier
                    .clip(UI.shapes.rFull)
                    .clickable(role = Role.Button, onClick = onAddCard)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("add_credit_card"),
                text = "+ " + stringResource(R.string.cc_add_card_short),
                style = UI.typo.b2.style(color = Fern, fontWeight = FontWeight.Bold)
            )
        }
        if (state.creditCards.isEmpty()) {
            Text(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                text = stringResource(R.string.cc_no_cards_hint),
                style = UI.typo.nC.style(color = UI.colors.gray)
            )
        }
    }
    items(state.creditCards, key = { "card-${it.accountId}" }, contentType = { "credit_card" }) { tile ->
        Column(listItemMotion()) {
            Spacer(Modifier.height(12.dp))
            CreditCardTile(
                tile = tile,
                today = state.today,
                hideAmounts = LocalAmountPrivacy.current.balanceHidden,
                onClick = { onCardClick(tile.accountId) },
                onEdit = { onCardEdit(tile.accountId) },
                containerKey = SharedKeys.creditCard(tile.accountId),
            )
        }
    }
}

@Composable
private fun AccountCard(
    baseCurrency: String,
    accountData: AccountData,
    compactModeEnabled: Boolean,
    onBalanceClick: () -> Unit,
    onReorder: () -> Unit,
    onClick: () -> Unit
) {
    val press = remember { MutableInteractionSource() }
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .pressScale(press, CardPressedScale, squash = CardSquash)
                // Grows into the account's screen (its coloured header) when opened.
                .sharedContainer(SharedKeys.account(accountData.account.id.value), UI.shapes.r4)
                .clip(UI.shapes.r4)
                // Opaque so nothing shows through while the card moves above the screens.
                .background(UI.colors.pure)
                .border(1.dp, UI.colors.medium, UI.shapes.r4)
                .touchSheen(press)
                .combinedClickable(
                    interactionSource = press,
                    indication = LocalIndication.current,
                    onLongClickLabel = stringResource(R.string.card_menu_actions),
                    onLongClick = { menuOpen = true },
                    onClick = onClick,
                )
        ) {
            val account = accountData.account
            val surface = UI.colors.medium
            val accountColor = account.color.value.toComposeColor()
            val paint = remember(account.appearance, accountColor, surface) {
                accountPaint(account.appearance, accountColor, surface)
            }
            val contrastColor = paint.ink
            val currency = account.asset.code

            AccountHeader(
                accountData = accountData,
                currency = currency,
                baseCurrency = baseCurrency,
                contrastColor = contrastColor,
                paint = paint,
                onBalanceClick = onBalanceClick
            )

            if (!compactModeEnabled) {
                Spacer(Modifier.height(12.dp))

                val privacy = LocalAmountPrivacy.current
                IncomeExpensesRow(
                    currency = currency,
                    incomeLabel = stringResource(R.string.month_income),
                    income = accountData.monthlyIncome,
                    expensesLabel = stringResource(R.string.month_expenses),
                    expenses = accountData.monthlyExpenses,
                    incomeHidden = privacy.incomeHidden,
                    onReveal = privacy::revealIncome,
                )

                Spacer(Modifier.height(12.dp))
            }
        }
        FernContextMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            actions = listOf(
                ContextAction(stringResource(R.string.card_menu_open), onClick),
                ContextAction(stringResource(R.string.reorder), onReorder),
            ),
        )
    }
}

@Composable
private fun AccountHeader(
    accountData: AccountData,
    currency: String,
    baseCurrency: String,
    contrastColor: Color,
    paint: AccountPaint,
    onBalanceClick: () -> Unit
) {
    val account = accountData.account

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(UI.shapes.r4Top)
            .accountBackground(paint)
    ) {
        Spacer(Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(20.dp))

            AccountMark(
                appearance = account.appearance,
                name = account.name.value,
                color = account.color.value.toComposeColor(),
                iconName = account.icon?.id,
                defaultIcon = R.drawable.ic_custom_account_s,
                tint = contrastColor,
                size = 28.dp,
            )

            Spacer(Modifier.width(8.dp))

            Text(
                text = account.name.value,
                style = UI.typo.b1.style(
                    color = contrastColor,
                    fontWeight = FontWeight.ExtraBold
                )
            )

            if (!account.includeInBalance) {
                Spacer(Modifier.width(8.dp))

                Text(
                    text = stringResource(R.string.excluded),
                    style = UI.typo.c.style(
                        color = paint.secondaryInk
                    )
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        val privacy = LocalAmountPrivacy.current
        // A hidden balance is shown for a moment by tapping it; once shown, the tap opens the account.
        val onBalanceTap = if (privacy.balanceHidden) privacy::revealBalance else onBalanceClick
        BalanceRow(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                    onBalanceTap()
                },
            textColor = contrastColor,
            currency = currency,
            balance = accountData.balance,
            hiddenMode = privacy.balanceHidden,

            balanceFontSize = 30.sp,
            currencyFontSize = 30.sp,

            currencyUpfront = false
        )

        if (currency != baseCurrency && accountData.balanceBaseCurrency != null) {
            BalanceRowMini(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                        onBalanceTap()
                    }
                    .testTag("baseCurrencyEquivalent"),
                textColor = paint.secondaryInk,
                currency = baseCurrency,
                balance = accountData.balanceBaseCurrency!!,
                hiddenMode = privacy.balanceHidden,
                currencyUpfront = false
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** Generic sample data for previews and README screenshots (no real accounts or amounts). */
@Suppress("MagicNumber")
private fun sampleAccountsState(compact: Boolean): AccountsState {
    fun account(
        name: String,
        color: Long,
        icon: String?,
        includeInBalance: Boolean = true,
        currency: String = "USD",
    ) = Account(
        id = AccountId(UUID.nameUUIDFromBytes(name.toByteArray())),
        name = NotBlankTrimmedString.unsafe(name),
        color = ColorInt(color.toInt()),
        asset = AssetCode.unsafe(currency),
        icon = icon?.let { IconAsset.unsafe(it) },
        includeInBalance = includeInBalance,
        orderNum = 0.0,
    )
    return AccountsState(
        baseCurrency = "USD",
        accountsData = persistentListOf(
            AccountData(
                account = account("Everyday", 0xFF3F51B5, null),
                balance = 3482.15,
                balanceBaseCurrency = null,
                monthlyExpenses = 1640.32,
                monthlyIncome = 4250.0
            ),
            AccountData(
                // Foreign-currency account: covers the converted-balance row (BalanceRowMini).
                account = account("Savings", 0xFFF29F30, null, currency = "EUR"),
                balance = 7590.0,
                balanceBaseCurrency = 8250.0,
                monthlyExpenses = 0.0,
                monthlyIncome = 460.0
            ),
            AccountData(
                account = account("Cash", 0xFF00897B, "cash"),
                balance = 186.5,
                balanceBaseCurrency = null,
                monthlyExpenses = 228.0,
                monthlyIncome = 0.0
            ),
            AccountData(
                account = account("Travel card", 0xFFD81B60, null, includeInBalance = false),
                balance = 562.0,
                balanceBaseCurrency = null,
                monthlyExpenses = 0.0,
                monthlyIncome = 0.0
            ),
        ),
        totalBalanceWithExcluded = "12480.65",
        totalBalanceWithExcludedText = "USD 12,480.65",
        totalBalanceWithoutExcluded = "11918.65",
        totalBalanceWithoutExcludedText = "USD 11,918.65",
        reorderVisible = false,
        compactAccountsModeEnabled = compact,
        hideTotalBalance = false
    )
}

@Preview
@Composable
private fun PreviewAccountsTabCompactModeDisabled(theme: Theme = Theme.LIGHT) {
    FernWalletPreview(theme = theme) {
        UI(state = sampleAccountsState(compact = false))
    }
}

@Preview
@Composable
private fun PreviewAccountsTabCompactModeEnabled(theme: Theme = Theme.LIGHT) {
    FernWalletPreview(theme = theme) {
        UI(state = sampleAccountsState(compact = true))
    }
}

/**
 * Accounts with sample data, for UI tests that scroll it: [barsActive] and [onBarsVisibleChange] are what the Main
 * screen passes the real tab.
 */
@Composable
fun BoxWithConstraintsScope.AccountsSampleUi(
    modifier: Modifier = Modifier,
    barsActive: Boolean = true,
    onBarsVisibleChange: (Boolean) -> Unit = {},
) {
    UI(
        state = sampleAccountsState(compact = false),
        modifier = modifier,
        barsActive = barsActive,
        onBarsVisibleChange = onBarsVisibleChange,
    )
}

/** For screen shot testing **/
@Composable
fun AccountsTabNonCompactUITest(dark: Boolean) {
    val theme = when (dark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    PreviewAccountsTabCompactModeDisabled(theme)
}

/** For screen shot testing **/
@Composable
fun AccountsTabCompactUITest(dark: Boolean) {
    val theme = when (dark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    PreviewAccountsTabCompactModeEnabled(theme)
}
