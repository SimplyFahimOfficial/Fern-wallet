package com.fernwallet.legacy.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.annotation.StringRes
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
 * Says which currencies the totals around it can't convert, and opens Exchange rates to add them (FIN-03).
 * [message] takes the currencies as its one argument.
 */
@Composable
fun MissingRatesNotice(
    currencies: ImmutableList<String>,
    modifier: Modifier = Modifier,
    @StringRes message: Int = R.string.missing_exchange_rates_notice,
) {
    if (currencies.isEmpty()) return
    val nav = navigation()
    Text(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { nav.navigateTo(ExchangeRatesScreen) }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        text = stringResource(message, currencies.joinToString()),
        style = UI.typo.c.style(color = UI.colors.orange),
    )
}
