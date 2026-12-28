package com.fernwallet.legacy.ui.component.transaction

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.base.legacy.stringRes
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.system.motion.FernMotion
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.LegacyDueSection
import com.fernwallet.legacy.ui.component.account.LocalCompactTransactionRows
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.ui.component.FernEmptyState
import com.fernwallet.wallet.domain.data.TransactionHistoryDateDivider
import com.fernwallet.wallet.ui.theme.Black
import com.fernwallet.wallet.ui.theme.Gradient
import com.fernwallet.wallet.ui.theme.White
import com.fernwallet.wallet.ui.theme.components.FernButton

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
fun LazyListScope.transactions(
    baseData: AppBaseData,

    upcoming: LegacyDueSection?,
    overdue: LegacyDueSection?,
    history: List<TransactionHistoryItem>,

    emptyStateTitle: String = stringRes(R.string.no_transactions),
    emptyStateText: String,

    dateDividerMarginTop: Dp? = null,
    lastItemSpacer: Dp? = null,
    onPayOrGet: (Transaction) -> Unit,
    setUpcomingExpanded: (Boolean) -> Unit,
    setOverdueExpanded: (Boolean) -> Unit,
    onSkipTransaction: (Transaction) -> Unit = {},
    onSkipAllTransactions: (List<Transaction>) -> Unit = {},
    // Home only: entrance/month motion, and swipe rows (edit/delete) when a delete is given.
    motion: HistoryMotion? = null,
    onDeleteTransaction: ((Transaction) -> Unit)? = null,
    // Search: the query to mark in titles and descriptions.
    highlight: String? = null,
    // Search, Reports and the account and category screens: long-press selects (INT-08).
    selection: TransactionSelection? = null,
) {
    upcomingSection(
        baseData = baseData,
        upcoming = upcoming,
        onPayOrGet = onPayOrGet,
        onSkipTransaction = onSkipTransaction,
        setExpanded = setUpcomingExpanded
    )

    overdueSection(
        baseData = baseData,
        overdue = overdue,

        onPayOrGet = onPayOrGet,
        onSkipTransaction = onSkipTransaction,
        onSkipAllTransactions = onSkipAllTransactions,
        setExpanded = setOverdueExpanded
    )

    historySection(
        baseData = baseData,

        history = history,
        dateDividerMarginTop = dateDividerMarginTop,
        onPayOrGet = onPayOrGet,
        motion = motion,
        onDeleteTransaction = onDeleteTransaction,
        highlight = highlight,
        selection = selection,
    )

    if (
        (upcoming == null || upcoming.trns.isEmpty()) &&
        (overdue == null || overdue.trns.isEmpty()) &&
        history.isEmpty()
    ) {
        item(key = "empty_state", contentType = "empty_state") {
            NoTransactionsEmptyState(
                emptyStateTitle = emptyStateTitle,
                emptyStateText = emptyStateText
            )
        }
    }

    scrollHackSpacer(
        history = history,
        upcoming = upcoming,
        overdue = overdue,
        lastItemSpacer = lastItemSpacer
    )
}

private fun LazyListScope.upcomingSection(
    baseData: AppBaseData,

    upcoming: LegacyDueSection?,
    onPayOrGet: (Transaction) -> Unit,
    onSkipTransaction: (Transaction) -> Unit,
    setExpanded: (Boolean) -> Unit
) {
    if (upcoming == null) return // guard

    if (upcoming.trns.isNotEmpty()) {
        item(
            key = "upcoming_section"
        ) {
            AnimatedItem(Modifier.animateSectionItem(this)) {
            SectionDivider(
                expanded = upcoming.expanded,
                setExpanded = setExpanded,
                title = stringRes(R.string.upcoming),
                titleColor = UI.colors.orange,
                baseCurrency = baseData.baseCurrency,
                income = upcoming.stats.income.toDouble(),
                expenses = upcoming.stats.expense.abs().toDouble()
            )
            }
        }

        if (upcoming.expanded) {
            trnItems(
                baseData = baseData,

                transactions = upcoming.trns,
                onPayOrGet = onPayOrGet,
                onSkipTransaction = onSkipTransaction
            )
        }
    }
}

private fun LazyListScope.overdueSection(
    baseData: AppBaseData,

    overdue: LegacyDueSection?,
    onPayOrGet: (Transaction) -> Unit,
    onSkipTransaction: (Transaction) -> Unit,
    onSkipAllTransactions: (List<Transaction>) -> Unit,
    setExpanded: (Boolean) -> Unit
) {
    if (overdue == null) return

    if (overdue.trns.isNotEmpty()) {
        item(
            key = "overdue_section"
        ) {
            AnimatedItem(Modifier.animateSectionItem(this)) {
            SectionDivider(
                expanded = overdue.expanded,
                setExpanded = setExpanded,
                title = stringRes(R.string.overdue),
                titleColor = UI.colors.red,
                baseCurrency = baseData.baseCurrency,
                income = overdue.stats.income.toDouble(),
                expenses = overdue.stats.expense.abs().toDouble()
            )
            }
        }

        if (overdue.expanded) {
            item(key = "overdue_skip_all") {
                val isLightTheme = UI.colors.pure == White
                FernButton(
                    modifier = Modifier
                        .animateSectionItem(this)
                        .padding(horizontal = 24.dp),
                    text = stringRes(R.string.skip_all),
                    wrapContentMode = false,
                    backgroundGradient = if (isLightTheme) {
                        Gradient(White, White)
                    } else {
                        Gradient(
                            Black,
                            Black
                        )
                    },
                    textStyle = UI.typo.b2.style(
                        color = if (isLightTheme) Black else White,
                        fontWeight = FontWeight.Bold
                    )
                ) {
                    onSkipAllTransactions(overdue.trns)
                }
            }

            trnItems(
                baseData = baseData,

                transactions = overdue.trns,
                onPayOrGet = onPayOrGet,
                onSkipTransaction = onSkipTransaction
            )
        }
    }
}

private fun LazyListScope.trnItems(
    baseData: AppBaseData,

    transactions: List<Transaction>,
    onPayOrGet: (Transaction) -> Unit,
    onSkipTransaction: (Transaction) -> Unit,
) {
    items(
        items = transactions,
        key = { it.id },
        contentType = { ContentTypeTransaction },
    ) {
        val nav = navigation()
        TransactionCard(
            modifier = Modifier.animateSectionItem(this),
            baseData = baseData,

            transaction = it,
            onPayOrGet = onPayOrGet,
            onSkipTransaction = onSkipTransaction
        ) { trn ->
            onTransactionClick(
                nav = nav,
                transaction = trn
            )
        }
    }
}

private fun LazyListScope.historySection(
    baseData: AppBaseData,

    history: List<TransactionHistoryItem>,
    dateDividerMarginTop: Dp? = null,

    onPayOrGet: (Transaction) -> Unit,
    motion: HistoryMotion?,
    onDeleteTransaction: ((Transaction) -> Unit)?,
    highlight: String?,
    selection: TransactionSelection?,
) {
    if (history.isNotEmpty()) {
        itemsIndexed(
            items = history,
            key = { _, item ->
                when (item) {
                    is Transaction -> item.id.toString()
                    is TransactionHistoryDateDivider -> item.date.toString()
                    else -> "unknown"
                }
            },
            // Cards and date dividers have different layouts: let Compose reuse each with its own kind.
            contentType = { _, item ->
                when (item) {
                    is TransactionHistoryDateDivider -> ContentTypeDateDivider
                    else -> ContentTypeTransaction
                }
            }
        ) { index, item ->
            when (item) {
                is Transaction -> {
                    val nav = navigation()
                    val compact = usesCompactRow(LocalCompactTransactionRows.current, item)
                    val rowSelection = selection?.rowFor(item)
                    val card = @Composable {
                        if (compact) {
                            CompactTransactionRow(
                                baseData = baseData,
                                transaction = item,
                                highlight = highlight,
                                selection = rowSelection,
                            ) { trn ->
                                onTransactionClick(
                                    nav = nav,
                                    transaction = trn
                                )
                            }
                        } else {
                            TransactionCard(
                                baseData = baseData,

                                transaction = item,
                                onPayOrGet = onPayOrGet,
                                highlight = highlight,
                                selection = rowSelection,
                            ) { trn ->
                                onTransactionClick(
                                    nav = nav,
                                    transaction = trn
                                )
                            }
                        }
                    }
                    AnimatedItem(Modifier.animateHistoryItem(this).historyMotion(motion, index)) {
                        if (onDeleteTransaction != null && rowSelection?.active != true) {
                            SwipeableTransaction(
                                onEdit = { onTransactionClick(nav, item) },
                                onDelete = { onDeleteTransaction(item) },
                                topPadding = if (compact) CompactRowTopPadding else CardTopPadding,
                                content = card,
                            )
                        } else {
                            androidx.compose.foundation.layout.Box {
                                card()
                                if (rowSelection != null) {
                                    SelectionBadge(
                                        rowSelection,
                                        Modifier
                                            .align(androidx.compose.ui.Alignment.TopStart)
                                            .padding(
                                                start = 22.dp,
                                                top = (if (compact) CompactRowTopPadding else CardTopPadding) + 6.dp,
                                            ),
                                    )
                                }
                            }
                        }
                    }
                }

                is TransactionHistoryDateDivider -> {
                    AnimatedItem(Modifier.animateHistoryItem(this).historyMotion(motion, index)) {
                    HistoryDateDivider(
                        date = item.date,
                        spacerTop = dateDividerMarginTop
                            ?: if (item == history.firstOrNull()) 24.dp else 32.dp,
                        baseCurrency = baseData.baseCurrency,
                        income = item.income,
                        expenses = item.expenses
                    )
                    }
                }
            }
        }
    }
}

private fun onTransactionClick(
    nav: Navigation,
    transaction: Transaction
) {
    ReturnPulse.opened(transaction.id)
    OpenedTransaction.remember(transaction)
    nav.navigateTo(
        EditTransactionScreen(
            initialTransactionId = transaction.id,
            type = transaction.type
        )
    )
}

@Composable
private fun LazyItemScope.NoTransactionsEmptyState(
    emptyStateTitle: String,
    emptyStateText: String,
) {
    FernEmptyState(
        icon = R.drawable.ic_notransactions,
        title = emptyStateTitle,
        body = emptyStateText,
    )
}

private fun LazyListScope.scrollHackSpacer(
    history: List<TransactionHistoryItem>,
    upcoming: LegacyDueSection?,
    overdue: LegacyDueSection?,

    lastItemSpacer: Dp?,
) {
    item(key = "last_spacer", contentType = "last_spacer") {
        if (lastItemSpacer != null) {
            Spacer(Modifier.height(lastItemSpacer))
        } else {
            // last spacer - scroll hack
            val trnCount = history.size.plus(
                if (upcoming != null && upcoming.expanded) upcoming.trns.size else 0
            ).plus(
                if (overdue != null && overdue.expanded) overdue.trns.size else 0
            )
            if (trnCount <= 5) {
                Spacer(Modifier.height(300.dp))
            } else {
                Spacer(Modifier.height(150.dp))
            }
        }
    }
}

// Groups an item's sibling nodes so the lazy list can animate them as one.
@Composable
private fun AnimatedItem(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier) { content() }
}

// Upcoming/overdue rows appear and disappear as their section expands or collapses: they fade,
// and the rows below glide to their new place instead of jumping.
private fun Modifier.animateSectionItem(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = FernMotion.standard(FernMotion.Duration.Medium),
        placementSpec = FernMotion.Springs.surface(),
        fadeOutSpec = FernMotion.standard(FernMotion.Duration.Short),
    )
}

// History rows: a new transaction fades in and the others make room smoothly; a deleted one
// leaves at once (no ghost overlapping the rows that slide up). Rows already on screen when the
// list first appears, or scrolled into view, don't animate.
private fun Modifier.animateHistoryItem(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = FernMotion.standard(FernMotion.Duration.Medium),
        placementSpec = FernMotion.Springs.surface(),
        fadeOutSpec = null,
    )
}

private const val ContentTypeTransaction = "transaction"
private const val ContentTypeDateDivider = "date_divider"
