package com.fernwallet.piechart

import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.contentColor
import com.fernwallet.design.system.appearance.expenseInk
import com.fernwallet.design.system.appearance.get
import com.fernwallet.wallet.ui.theme.gradientExpenses
import com.fernwallet.wallet.ui.theme.gradientIncome
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.utils.navigationBarInset
import com.fernwallet.legacy.utils.toDensityDp
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.ActionsRow
import com.fernwallet.wallet.ui.theme.components.CloseButton
import com.fernwallet.wallet.ui.theme.components.FernButton
import com.fernwallet.wallet.ui.theme.gradientCutBackgroundTop

@Composable
fun BoxWithConstraintsScope.PieChartStatisticBottomBar(
    type: TransactionType,
    onClose: () -> Unit,
    onAdd: (TransactionType) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = navigationBarInset().toDensityDp()
) {
    ActionsRow(
        modifier = modifier
            .align(Alignment.BottomCenter)
            .gradientCutBackgroundTop(UI.colors.pure, LocalDensity.current)
            .padding(bottom = bottomInset)
            .padding(bottom = 16.dp)
    ) {
        Spacer(Modifier.width(20.dp))

        CloseButton {
            onClose()
        }

        Spacer(Modifier.weight(1f))

        val isIncome = type == TransactionType.INCOME
        val palette = FernTheme.palette
        val addContent = palette[if (isIncome) ColorToken.Income else palette.expenseInk()].contentColor()
        FernButton(
            iconStart = R.drawable.ic_plus,
            text = if (isIncome) {
                stringResource(
                    id = R.string.add_income
                )
            } else {
                stringResource(id = R.string.add_expense)
            },
            backgroundGradient = if (isIncome) gradientIncome() else gradientExpenses(),
            textStyle = UI.typo.b2.style(
                color = addContent,
                fontWeight = FontWeight.ExtraBold
            ),
            iconTint = addContent
        ) {
            onAdd(type)
        }

        Spacer(Modifier.width(20.dp))
    }
}

@Preview
@Composable
private fun PreviewBottomBar() {
    com.fernwallet.legacy.FernWalletPreview {
        PieChartStatisticBottomBar(
            type = TransactionType.INCOME,
            bottomInset = 16.dp,
            onAdd = {},
            onClose = {}
        )
    }
}
