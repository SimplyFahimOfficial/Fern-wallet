@file:Suppress("MagicNumber")

package com.fernwallet.budgets

import com.fernwallet.legacy.SampleClock
import com.fernwallet.ui.component.listItemMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import android.annotation.SuppressLint
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fernwallet.budgets.model.DisplayBudget
import com.fernwallet.domain.budget.BudgetPeriod
import com.fernwallet.domain.budget.BudgetProgress
import com.fernwallet.legacy.datamodel.Budget
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.base.legacy.Theme
import kotlinx.collections.immutable.persistentListOf
import com.fernwallet.design.api.LocalTimeFormatter
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.legacy.ui.theme.components.BudgetBattery
import com.fernwallet.legacy.utils.clickableNoIndication
import com.fernwallet.legacy.utils.format
import com.fernwallet.legacy.utils.rememberInteractionSource
import com.fernwallet.navigation.BudgetScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.ui.component.FernEmptyState
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.components.ReorderButton
import com.fernwallet.wallet.ui.theme.components.ReorderModalSingleType
import com.fernwallet.wallet.ui.theme.wallet.AmountCurrencyB1
import androidx.compose.ui.semantics.Role

@Composable
fun BoxWithConstraintsScope.BudgetScreen(screen: BudgetScreen) {
    val viewModel: BudgetViewModel = screenScopedViewModel()
    val uiState = viewModel.uiState()

    UI(
        state = uiState,
        onEvent = viewModel::onEvent
    )
}

private const val EmptyStateHeightFraction = 0.6f

@Composable
private fun BoxWithConstraintsScope.UI(
    state: BudgetScreenState,
    onEvent: (BudgetScreenEvent) -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
    ) {
        item(key = "toolbar") {
            Spacer(Modifier.height(32.dp))

            Toolbar(
                timeRange = state.timeRange,
                totalRemainingBudgetText = state.totalRemainingBudgetText,
                baseCurrency = state.baseCurrency,
                appBudgetMax = state.appBudgetMax,
                categoryBudgetsTotal = state.categoryBudgetsTotal,
                setReorderModalVisible = {
                    onEvent(BudgetScreenEvent.OnReorderModalVisible(it))
                }
            )

            Spacer(Modifier.height(8.dp))
        }

        items(state.budgets, key = { it.budget.id }) { item ->
            Column(listItemMotion()) {
                Spacer(Modifier.height(24.dp))

                BudgetItem(
                    displayBudget = item,
                    baseCurrency = state.baseCurrency
                ) {
                    onEvent(
                        BudgetScreenEvent.OnBudgetModalData(
                            BudgetModalData(
                                budget = item.budget,
                                baseCurrency = state.baseCurrency,
                                categories = state.categories,
                                accounts = state.accounts,
                                autoFocusKeyboard = false
                            )
                        )
                    )
                }
            }
        }

        if (state.timeRange != null && state.budgets.isEmpty()) { // timeRange is set once the budgets were read
            item(key = "empty") {
                Box(Modifier.fillParentMaxHeight(EmptyStateHeightFraction), contentAlignment = Alignment.Center) {
                    NoBudgetsEmptyState(
                        emptyStateTitle = stringResource(R.string.no_budgets),
                        emptyStateText = stringResource(R.string.no_budgets_text)
                    )
                }
            }
        }

        item(key = "end") {
            Spacer(Modifier.height(150.dp)) // scroll hack
        }
    }

    val nav = navigation()
    BudgetBottomBar(
        onAdd = {
            onEvent(
                BudgetScreenEvent.OnBudgetModalData(
                    BudgetModalData(
                        budget = null,
                        baseCurrency = state.baseCurrency,
                        categories = state.categories,
                        accounts = state.accounts
                    )
                )
            )
        },
        onClose = {
            nav.back()
        },
    )

    ReorderModalSingleType(
        visible = state.reorderModalVisible,
        initialItems = state.budgets,
        dismiss = {
            onEvent(BudgetScreenEvent.OnReorderModalVisible(false))
        },
        onReordered = { onEvent(BudgetScreenEvent.OnReorder(it)) }
    ) { _, item ->
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 24.dp)
                .padding(vertical = 8.dp),
            text = item.budget.name,
            style = UI.typo.b1.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.Bold
            )
        )
    }

    BudgetModal(
        modal = state.budgetModalData,
        onCreate = { onEvent(BudgetScreenEvent.OnCreateBudget(it)) },
        onEdit = { onEvent(BudgetScreenEvent.OnEditBudget(it)) },
        onDelete = { onEvent(BudgetScreenEvent.OnDeleteBudget(it)) },
        dismiss = {
            onEvent(BudgetScreenEvent.OnBudgetModalData(null))
        }
    )
}

@Composable
private fun Toolbar(
    timeRange: com.fernwallet.legacy.data.model.FromToTimeRange?,
    totalRemainingBudgetText: String?,
    baseCurrency: String,
    appBudgetMax: Double,
    categoryBudgetsTotal: Double,
    setReorderModalVisible: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 24.dp, end = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.budgets),
                style = UI.typo.h2.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.ExtraBold
                )
            )

            if (timeRange != null) {
                Spacer(Modifier.height(4.dp))

                Text(
                    text = timeRange.toDisplay(LocalTimeFormatter.current),
                    style = UI.typo.b2.style(
                        color = UI.colors.pureInverse,
                        fontWeight = FontWeight.Medium
                    )
                )
            }

            if (categoryBudgetsTotal > 0 || appBudgetMax > 0) {
                Spacer(Modifier.height(4.dp))

                val categoryBudgetText = if (categoryBudgetsTotal > 0) {
                    stringResource(
                        R.string.for_categories,
                        categoryBudgetsTotal.format(baseCurrency),
                        baseCurrency
                    )
                } else {
                    ""
                }

                val appBudgetMaxText = if (appBudgetMax > 0) {
                    stringResource(
                        R.string.app_budget,
                        appBudgetMax.format(baseCurrency),
                        baseCurrency
                    )
                } else {
                    ""
                }

                val hasBothBudgetTypes =
                    categoryBudgetText.isNotBlank() && appBudgetMaxText.isNotBlank()
                Text(
                    modifier = Modifier.testTag("budgets_info_text"),
                    text = if (hasBothBudgetTypes) {
                        stringResource(
                            R.string.budget_info_both,
                            categoryBudgetText,
                            appBudgetMaxText
                        )
                    } else {
                        stringResource(R.string.budget_info, categoryBudgetText, appBudgetMaxText)
                    },
                    style = UI.typo.nC.style(
                        color = Gray,
                        fontWeight = FontWeight.ExtraBold
                    )
                )

                if (totalRemainingBudgetText != null) {
                    Text(
                        text = totalRemainingBudgetText,
                        style = UI.typo.nC.style(
                            color = Gray,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
                }
            }
        }

        ReorderButton {
            setReorderModalVisible(true)
        }

        Spacer(Modifier.width(24.dp))
    }
}

@SuppressLint("ComposeContentEmitterReturningValues", "ComposeMultipleContentEmitters")
@Composable
private fun BudgetItem(
    displayBudget: DisplayBudget,
    baseCurrency: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickableNoIndication(rememberInteractionSource(), role = Role.Button) {
                onClick()
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 24.dp)
        ) {
            Text(
                text = displayBudget.budget.name,
                style = UI.typo.b1.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.ExtraBold
                )
            )

            Spacer(Modifier.height(2.dp))

            Text(
                text = determineBudgetType(displayBudget.budget.parseCategoryIds().size),
                style = UI.typo.c.style(
                    color = Gray
                )
            )

            BudgetPeriodCaption(displayBudget)
        }

        AmountCurrencyB1(
            amount = displayBudget.budget.amount,
            currency = baseCurrency,
            amountFontWeight = FontWeight.ExtraBold
        )

        Spacer(Modifier.width(32.dp))
    }

    Spacer(Modifier.height(12.dp))

    BudgetBattery(
        modifier = Modifier.padding(horizontal = 16.dp),
        currency = baseCurrency,
        expenses = displayBudget.spentAmount,
        budget = displayBudget.budget.amount,
        backgroundNotFilled = UI.colors.medium
    ) {
        onClick()
    }

    displayBudget.progress?.let {
        BudgetHistory(period = displayBudget.period, history = it.history, currency = baseCurrency)
    }
}

@Composable
private fun NoBudgetsEmptyState(
    emptyStateTitle: String,
    emptyStateText: String,
    modifier: Modifier = Modifier
) {
    FernEmptyState(
        modifier = modifier,
        icon = R.drawable.ic_budget_xl,
        title = emptyStateTitle,
        body = emptyStateText,
    )
}

/** For screenshot testing: a monthly and a weekly budget, the weekly one over its limit. */
@Composable
fun BudgetScreenUiTest(isDark: Boolean) {
    fun bucket(index: Int, from: String, to: String) = com.fernwallet.data.insights.MonthBucket(
        index,
        java.time.Instant.parse("${from}T00:00:00Z"),
        java.time.Instant.parse("${to}T00:00:00Z"),
    )
    fun result(limit: Int, spent: Int, index: Int, from: String, to: String) =
        com.fernwallet.domain.budget.BudgetResult(
            bucket(index, from, to),
            java.math.BigDecimal(limit),
            java.math.BigDecimal(spent),
            emptyList(),
        )
    val food = Budget(
        "Food",
        400.0,
        categoryIdsSerialized = java.util.UUID.randomUUID().toString(),
        accountIdsSerialized = null,
        orderId = 0.0
    )
    val coffee = Budget(
        "Coffee",
        20.0,
        categoryIdsSerialized = null,
        accountIdsSerialized = null,
        orderId = 1.0,
        period = "WEEK"
    )
    val state = BudgetScreenState(
        baseCurrency = "EUR",
        budgets = persistentListOf(
            DisplayBudget(
                food,
                310.0,
                BudgetPeriod.MONTH,
                BudgetProgress(
                    result(400, 310, 6, "2026-12-01", "2027-01-01"),
                    listOf(result(400, 380, 5, "2026-11-01", "2026-12-01"))
                ),
            ),
            DisplayBudget(
                coffee,
                26.5,
                BudgetPeriod.WEEK,
                BudgetProgress(
                    result(20, 26, 6, "2026-12-07", "2026-12-14"),
                    listOf(result(20, 12, 5, "2026-11-30", "2026-12-07"))
                ),
            ),
        ),
        categories = persistentListOf(),
        accounts = persistentListOf(),
        categoryBudgetsTotal = 400.0,
        appBudgetMax = 0.0,
        totalRemainingBudgetText = null,
        timeRange = com.fernwallet.legacy.data.model.FromToTimeRange(
            java.time.Instant.parse("2026-12-01T00:00:00Z"),
            java.time.Instant.parse("2026-12-31T23:59:59Z"),
        ),
        reorderModalVisible = false,
        budgetModalData = null,
    )
    FernWalletPreview(if (isDark) Theme.DARK else Theme.LIGHT) {
        SampleClock { androidx.compose.foundation.layout.BoxWithConstraints { UI(state = state) } }
    }
}
