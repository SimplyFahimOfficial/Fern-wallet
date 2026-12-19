package com.fernwallet.settings

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fernwallet.navigation.ExchangeRatesScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.navigation.screenScopedViewModel
import com.fernwallet.ui.R
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.ui.theme.modal.ChooseStartDateOfMonthModal
import com.fernwallet.wallet.ui.theme.modal.CurrencyModal

/** Settings > Financial preferences: base currency, exchange rates, start of the month, transfers in totals. */
@Composable
fun BoxWithConstraintsScope.FinancialPreferencesScreenImpl() {
    val viewModel: SettingsViewModel = screenScopedViewModel()
    FinancialPreferencesUi(uiState = viewModel.uiState(), onEvent = viewModel::onEvent)
}

@Composable
internal fun BoxWithConstraintsScope.FinancialPreferencesUi(
    uiState: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
) {
    val nav = navigation()
    var currencyModalVisible by remember { mutableStateOf(false) }
    var startDateModalVisible by remember { mutableStateOf(false) }

    SettingsPage(
        title = stringResource(R.string.settings_financial_title),
        intro = stringResource(R.string.settings_financial_description),
    ) {
        SettingsGroup(title = stringResource(R.string.settings_financial_currency)) {
            SettingsNavRow(
                icon = R.drawable.ic_currency,
                title = stringResource(R.string.settings_base_currency),
                description = stringResource(R.string.settings_base_currency_description),
                value = uiState.currencyCode,
                onClick = { currencyModalVisible = true },
            )
            SettingsNavRow(
                icon = R.drawable.ic_currency,
                title = stringResource(R.string.exchange_rates),
                onClick = { nav.navigateTo(ExchangeRatesScreen) },
            )
        }
        SettingsGroup(title = stringResource(R.string.settings_financial_reporting)) {
            SettingsNavRow(
                icon = R.drawable.ic_custom_calendar_m,
                iconPadding = 2.dp,
                title = stringResource(R.string.start_date_of_month),
                value = uiState.startDateOfMonth,
                onClick = { startDateModalVisible = true },
            )
            SettingsSwitchRow(
                icon = R.drawable.ic_custom_transfer_m,
                title = stringResource(R.string.transfers_as_income_expense),
                description = stringResource(R.string.transfers_as_income_expense_description),
                checked = uiState.treatTransfersAsIncomeExpense,
                onChange = { onEvent(SettingsEvent.SetTransfersAsIncomeExpense(it)) },
            )
        }
    }

    CurrencyModal(
        title = stringResource(R.string.set_currency),
        initialCurrency = FernCurrency.fromCode(uiState.currencyCode),
        visible = currencyModalVisible,
        dismiss = { currencyModalVisible = false }
    ) {
        onEvent(SettingsEvent.SetCurrency(it))
    }

    ChooseStartDateOfMonthModal(
        visible = startDateModalVisible,
        selectedStartDateOfMonth = uiState.startDateOfMonth.toInt(),
        dismiss = { startDateModalVisible = false }
    ) {
        onEvent(SettingsEvent.SetStartDateOfMonth(it))
    }
}
