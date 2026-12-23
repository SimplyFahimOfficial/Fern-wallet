package com.fernwallet.main

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.accounts.AccountsTab
import com.fernwallet.base.model.TransactionType
import com.fernwallet.home.HomeTab
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.fernWalletCtx
import com.fernwallet.legacy.ui.component.OrphanTransfersRecovery
import com.fernwallet.legacy.utils.onScreenStart
import com.fernwallet.navigation.EditCreditCardScreen
import com.fernwallet.navigation.EditPlannedScreen
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.glass.glassSource
import com.fernwallet.ui.glass.rememberGlassState
import com.fernwallet.ui.glass.rememberGlassTier
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModal
import com.fernwallet.wallet.ui.theme.modal.edit.AccountModalData
import androidx.activity.compose.BackHandler

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.MainScreen(screen: MainScreen) {
    val viewModel: MainViewModel = viewModel()

    val currency by viewModel.currency.observeAsState("")

    onScreenStart {
        viewModel.start()
    }

    val fernContext = fernWalletCtx()
    // Back on Accounts returns to Home; on Home it leaves the app, which the system handles
    // (with its predictive "back to home" preview) because nothing here intercepts it.
    // Open modals (registered with Navigation) close first; only while Main is the shown screen.
    val nav = navigation()
    BackHandler(
        enabled = fernContext.mainTab == MainTab.ACCOUNTS && nav.currentScreen == screen && !nav.hasOpenModal()
    ) {
        viewModel.selectTab(MainTab.HOME)
    }
    UI(
        screen = screen,
        tab = fernContext.mainTab,
        baseCurrency = currency,
        selectTab = viewModel::selectTab,
        onCreateAccount = viewModel::createAccount,
        fabExtended = viewModel.fabLabelVisible,
        onFabLabelSeen = viewModel::onFabLabelSeen,
    )
    // Transfers left pointing at accounts that older versions deleted: ask once, never fix silently.
    OrphanTransfersRecovery(autoOpen = true, showNotice = false)
}

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    screen: MainScreen,
    tab: MainTab,

    baseCurrency: String,

    selectTab: (MainTab) -> Unit,
    onCreateAccount: (CreateAccountData) -> Unit,
    fabExtended: Boolean = false,
    onFabLabelSeen: () -> Unit = {},
) {
    // Home and Accounts hide the bar and + while reading down and show them on scroll up (one rule, one value).
    val bars = rememberTabBarsVisibility(tab)
    // One backdrop for the screen: the tabs are what the bar's glass samples (nothing else, never the lock screen).
    val glass = rememberGlassState()
    val glassTier = rememberGlassTier()
    MainTabs(
        sourceModifier = Modifier.glassSource(glass, glassTier),
        tab = tab,
        home = {
            HomeTab(
                modifier = it,
                selected = tab == MainTab.HOME,
                onBarsVisibleChange = bars::onChange,
            )
        },
        accounts = {
            AccountsTab(
                modifier = it,
                selected = tab == MainTab.ACCOUNTS,
                onBarsVisibleChange = bars::onChange,
            )
        },
    )

    var accountModalData: AccountModalData? by remember { mutableStateOf(null) }
    var addMenuVisible by remember { mutableStateOf(false) }

    val nav = navigation()
    BottomBar(
        tab = tab,
        selectTab = selectTab,

        onAddIncome = {
            nav.navigateTo(
                EditTransactionScreen(
                    initialTransactionId = null,
                    type = TransactionType.INCOME
                )
            )
        },
        onAddExpense = {
            nav.navigateTo(
                EditTransactionScreen(
                    initialTransactionId = null,
                    type = TransactionType.EXPENSE
                )
            )
        },
        onAddTransfer = {
            nav.navigateTo(
                EditTransactionScreen(
                    initialTransactionId = null,
                    type = TransactionType.TRANSFER
                )
            )
        },
        onAddPlannedPayment = {
            nav.navigateTo(
                EditPlannedScreen(
                    type = TransactionType.EXPENSE,
                    plannedPaymentRuleId = null
                )
            )
        },

        // On the Accounts tab the + offers an account or a credit card.
        showAddAccountModal = { addMenuVisible = true },
        barsVisible = bars.visible,
        fabExtended = fabExtended,
        onFabLabelSeen = onFabLabelSeen,
        glass = glass,
        glassTier = glassTier,
    )

    if (addMenuVisible) {
        AddAccountSheet(
            onAddAccount = {
                accountModalData = AccountModalData(account = null, balance = 0.0, baseCurrency = baseCurrency)
            },
            onAddCreditCard = { nav.navigateTo(EditCreditCardScreen(accountId = null)) },
            onDismiss = { addMenuVisible = false },
        )
    }

    AccountModal(
        modal = accountModalData,
        onCreateAccount = onCreateAccount,
        onEditAccount = { _, _ -> },
        dismiss = {
            accountModalData = null
        }
    )
}

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Preview
@Composable
private fun PreviewMainScreen() {
    FernWalletPreview {
        UI(
            screen = MainScreen,
            tab = MainTab.HOME,
            baseCurrency = "BGN",
            selectTab = {},
            onCreateAccount = { }
        )
    }
}
