package com.fernwallet.exchangerates.modal

import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.smallText
import com.fernwallet.legacy.utils.formatRate
import com.fernwallet.ui.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.SpacerVer
import com.fernwallet.exchangerates.RatesEvent
import com.fernwallet.exchangerates.data.RateUi
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.wallet.ui.theme.components.FernNameTextField
import com.fernwallet.wallet.ui.theme.modal.FernModal
import com.fernwallet.wallet.ui.theme.modal.ModalAdd
import com.fernwallet.wallet.ui.theme.modal.ModalTitle
import com.fernwallet.wallet.ui.theme.modal.edit.AmountModal
import java.util.UUID

@Composable
fun BoxWithConstraintsScope.AddRateModal(
    visible: Boolean,
    baseCurrency: String,
    dismiss: () -> Unit,
    onAdd: (RatesEvent.AddRate) -> Unit,
) {
    var toCurrency by remember { mutableStateOf(selectEndTextFieldValue("")) }
    var amountModalVisible by remember { mutableStateOf(false) }
    var rate by remember { mutableStateOf<Double?>(null) }

    FernModal(
        id = null,
        visible = visible,
        dismiss = dismiss,
        PrimaryAction = {
            ModalAdd {
                val to = toCurrency
                val finalRate = rate
                onAdd(
                    RatesEvent.AddRate(
                        RateUi(
                            from = baseCurrency,
                            to = to.text,
                            rate = finalRate ?: 0.0,
                            updatedAt = null, // set when saved
                            mayBeOutdated = false,
                        )
                    )
                )
                dismiss()
            }
        }
    ) {
        SpacerVer(height = 16.dp)
        ModalTitle(text = stringResource(R.string.exchange_rate_add_title))
        SpacerVer(height = 24.dp)

        FernNameTextField(
            modifier = Modifier.padding(horizontal = 32.dp),
            underlineModifier = Modifier.padding(horizontal = 24.dp),
            value = toCurrency,
            hint = stringResource(R.string.exchange_rate_currency_hint)
        ) {
            toCurrency = it
        }

        SpacerVer(height = 12.dp)
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    amountModalVisible = true
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            text = "$baseCurrency-${toCurrency.text} = ${rate?.let(::formatRate) ?: "???"}",
            style = UI.typo.nH2.style(
                color = FernTheme.palette.smallText(ColorToken.Upcoming),
                textAlign = TextAlign.Center,
            )
        )
        SpacerVer(height = 24.dp)
    }

    AmountModal(
        id = remember { UUID.randomUUID() },
        visible = amountModalVisible,
        currency = "",
        initialAmount = rate,
        decimalCountMax = 12,
        dismiss = { amountModalVisible = false },
        onAmountChanged = {
            rate = it
        }
    )
}

@Preview
@Composable
private fun Preview() {
    FernWalletPreview {
        AddRateModal(
            visible = true,
            baseCurrency = "USD",
            dismiss = {},
            onAdd = {},
        )
    }
}
