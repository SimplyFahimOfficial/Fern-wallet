package com.fernwallet.exchangerates

import com.fernwallet.ui.component.listEmpty
import com.fernwallet.ui.component.ListEmpty
import com.fernwallet.ui.component.FernEmptyState
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.base.legacy.Theme
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.ColumnRoot
import com.fernwallet.design.l1_buildingBlocks.DividerW
import com.fernwallet.design.l1_buildingBlocks.SpacerHor
import com.fernwallet.design.l1_buildingBlocks.SpacerVer
import com.fernwallet.exchangerates.component.RateItem
import com.fernwallet.exchangerates.data.RateUi
import com.fernwallet.exchangerates.modal.AddRateModal
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.ui.SearchInput
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.modal.edit.AmountModal
import kotlinx.collections.immutable.persistentListOf
import java.util.UUID

@Composable
fun BoxWithConstraintsScope.ExchangeRatesScreen() {
    val viewModel: ExchangeRatesViewModel = viewModel()
    val state = viewModel.uiState()

    UI(
        state = state,
        onEvent = viewModel::onEvent,
    )
}

@Composable
private fun BoxWithConstraintsScope.UI(
    state: RatesState,
    onEvent: (RatesEvent) -> Unit,
) {
    val nav = navigation()
    var amountModalVisible by remember {
        mutableStateOf(false)
    }
    var rateToUpdate by remember {
        mutableStateOf<RateUi?>(null)
    }
    var amountModalId by remember {
        mutableStateOf(UUID.randomUUID())
    }
    val onRateClick = { rate: RateUi ->
        rateToUpdate = rate
        amountModalId = UUID.randomUUID()
        amountModalVisible = true
    }

    ColumnRoot {
        SpacerVer(height = 16.dp)
        SearchField(onSearch = { onEvent(RatesEvent.Search(it)) })
        SpacerVer(height = 8.dp)
        Text(
            modifier = Modifier.padding(horizontal = 16.dp),
            text = stringResource(R.string.exchange_rates_offline_note),
            style = UI.typo.c.style(color = UI.colors.gray),
        )
        val setByYou = stringResource(R.string.exchange_rates_set_by_you)
        val savedEarlier = stringResource(R.string.exchange_rates_saved_earlier)
        LazyColumn {
            ratesSection(text = setByYou)
            items(items = state.manual) { rate ->
                SpacerVer(height = 4.dp)
                RateItem(
                    rate = rate,
                    onDelete = { onEvent(RatesEvent.DeleteRate(rate)) },
                    onClick = { onRateClick(rate) }
                )
            }
            val empty = listEmpty(state.loaded, state.manual.size + state.savedEarlier.size, state.hasAnyRates)
            if (empty == ListEmpty.NoItems || empty == ListEmpty.NoMatches) {
                item(key = "empty") {
                    val noMatches = empty == ListEmpty.NoMatches
                    val title =
                        if (noMatches) R.string.exchange_rates_no_match_title else R.string.exchange_rates_empty_title
                    val body =
                        if (noMatches) R.string.exchange_rates_no_match_body else R.string.exchange_rates_empty_body
                    FernEmptyState(
                        icon = R.drawable.ic_currency,
                        title = stringResource(title),
                        body = stringResource(body),
                        topSpace = 16.dp,
                        bottomSpace = 0.dp,
                    )
                }
            }
            if (state.savedEarlier.isNotEmpty()) ratesSection(text = savedEarlier)
            items(items = state.savedEarlier) { rate ->
                SpacerVer(height = 4.dp)
                RateItem(
                    rate = rate,
                    onDelete = { onEvent(RatesEvent.DeleteRate(rate)) },
                    onClick = { onRateClick(rate) }
                )
            }
            item(key = "last_item_spacer") {
                SpacerVer(height = 480.dp)
            }
        }
    }

    var addRateModalVisible by remember {
        mutableStateOf(false)
    }

    ExchangeRatesBottomBar(
        onClose = { nav.back() },
        onAddRate = { addRateModalVisible = true }
    )

    AddRateModal(
        visible = addRateModalVisible,
        baseCurrency = state.baseCurrency,
        dismiss = {
            addRateModalVisible = false
        },
        onAdd = onEvent
    )

    AmountModal(
        id = amountModalId,
        visible = amountModalVisible,
        currency = "",
        initialAmount = rateToUpdate?.rate,
        dismiss = {
            amountModalVisible = false
        },
        decimalCountMax = 12,
        Header = {
            rateToUpdate?.let {
                SpacerVer(height = 24.dp)
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    text = "${it.from}-${it.to}",
                    style = UI.typo.nH2.style(
                        textAlign = TextAlign.Center,
                        color = UI.colors.primary
                    )
                )
            }
        },
        onAmountChanged = { newRate ->
            rateToUpdate?.let {
                onEvent(RatesEvent.UpdateRate(rateToUpdate!!, newRate))
            }
        }
    )
}

private fun LazyListScope.ratesSection(
    text: String
) {
    item {
        SpacerVer(height = 24.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            DividerW()
            SpacerHor(width = 16.dp)
            Text(
                text = text,
                style = UI.typo.h2
            )
            SpacerHor(width = 16.dp)
            DividerW()
        }
    }
}

@Composable
private fun SearchField(
    onSearch: (String) -> Unit,
) {
    var searchQueryTextFieldValue by remember {
        mutableStateOf(selectEndTextFieldValue(""))
    }

    SearchInput(
        searchQueryTextFieldValue = searchQueryTextFieldValue,
        hint = stringResource(R.string.exchange_rates_search_hint),
        focus = false,
        showClearIcon = searchQueryTextFieldValue.text.isNotEmpty(),
        onSetSearchQueryTextField = {
            searchQueryTextFieldValue = it
            onSearch(it.text)
        }
    )
}

private val PreviewDay = java.time.Instant.parse("2026-12-01T10:00:00Z")

@Preview
@Composable
private fun Preview(theme: Theme = Theme.LIGHT) {
    FernWalletPreview(theme) {
        UI(
            state = RatesState(
                baseCurrency = "BGN",
                loaded = true,
                hasAnyRates = true,
                manual = persistentListOf(
                    RateUi("BGN", "USD", 1.85, updatedAt = PreviewDay, mayBeOutdated = false),
                    RateUi("BGN", "EUR", 1.96, updatedAt = PreviewDay, mayBeOutdated = true),
                ),
                savedEarlier = persistentListOf(
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                    RateUi("XXX", "YYY", 1.23, updatedAt = null, mayBeOutdated = true),
                )
            ),
            onEvent = {}
        )
    }
}

/** For screenshot testing */
@Composable
fun ExchangeRatesScreenUiTest(isDark: Boolean) {
    val theme = when (isDark) {
        true -> Theme.DARK
        false -> Theme.LIGHT
    }
    Preview(theme)
}