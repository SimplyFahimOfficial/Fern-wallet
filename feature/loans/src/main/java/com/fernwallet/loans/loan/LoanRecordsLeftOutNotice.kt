package com.fernwallet.loans.loan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.navigation.ExchangeRatesScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import kotlinx.collections.immutable.ImmutableList

/**
 * Says that loan records in these currencies were saved without a conversion, so the loan figures leave them out
 * (FIN-03). Adding the rate is not enough for such a record: it has to be opened and saved again to be converted.
 */
@Composable
fun LoanRecordsLeftOutNotice(currencies: ImmutableList<String>, modifier: Modifier = Modifier) {
    if (currencies.isEmpty()) return
    val nav = navigation()
    Text(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { nav.navigateTo(ExchangeRatesScreen) }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        text = stringResource(R.string.loan_records_left_out_notice, currencies.joinToString()),
        style = UI.typo.c.style(color = UI.colors.orange),
    )
}
