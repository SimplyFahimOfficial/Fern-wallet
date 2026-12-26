package com.fernwallet.exchangerates.component

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.l1_buildingBlocks.SpacerHor
import com.fernwallet.design.l1_buildingBlocks.SpacerWeight
import com.fernwallet.exchangerates.data.RateUi
import com.fernwallet.legacy.FernWalletComponentPreview
import com.fernwallet.legacy.utils.format
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.components.DeleteButton
import java.text.DecimalFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun RateItem(
    rate: RateUi,
    onDelete: (() -> Unit)?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(
                horizontal = 16.dp
            )
            .clickable(role = Role.Button, onClick = onClick)
            .border(2.dp, UI.colors.medium, UI.shapes.r4)

    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically

        ) {
            val currencyValue: Double = 1.0
            RateColumn(
                label = stringResource(R.string.exchange_rate_sell),
                rate = rate.from,
                value = currencyValue.format(currencyCode = rate.from)
            )

            SpacerHor(width = 16.dp)
            Icon(
                painter = painterResource(R.drawable.ic_chrome_arrow_forward),
                contentDescription = null // decorative
            )
            SpacerHor(width = 16.dp)
            RateColumn(
                label = stringResource(R.string.exchange_rate_buy),
                rate = rate.to,
                value = formatRate(rate.rate)
            )

            if (onDelete != null) {
                SpacerWeight(weight = 1f)
                DeleteButton(onClick = onDelete)
            }
        }
        UpdatedLine(rate.updatedAt, rate.mayBeOutdated)
    }
}

/** As typed (up to 12 decimals): rounding to money's 2 shows small rates as 0.00. */
internal fun formatRate(rate: Double): String = DecimalFormat("#,##0.00##########").format(rate)

/** "Updated 3 Dec 2026", with a warning when that is long ago or unknown: Fern never updates rates itself. */
@Composable
private fun UpdatedLine(updatedAt: Instant?, mayBeOutdated: Boolean) {
    val text = when {
        updatedAt == null -> stringResource(R.string.exchange_rate_updated_unknown)
        mayBeOutdated -> stringResource(R.string.exchange_rate_updated_outdated, updatedAt.localDate())
        else -> stringResource(R.string.exchange_rate_updated_on, updatedAt.localDate())
    }
    Text(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        text = text,
        style = UI.typo.c.style(
            color = if (mayBeOutdated) UI.colors.orange else UI.colors.gray,
            fontWeight = FontWeight.Normal,
        ),
    )
}

private fun Instant.localDate(): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(atZone(ZoneId.systemDefault()))

@Composable
private fun RateColumn(label: String, rate: String, value: String) {
    Column {
        Text(
            text = label,
            style = UI.typo.c.style(
                fontWeight = FontWeight.Normal
            )
        )
        Text(
            text = rate,
            style = UI.typo.nB1.style(
                fontWeight = FontWeight.ExtraBold
            )
        )
        Text(
            text = value,
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Normal
            )
        )
    }
}

// region Preview
@Preview
@Composable
private fun Preview() {
    FernWalletComponentPreview {
        RateItem(
            rate = RateUi(
            from = "BGN",
            to = "EUR",
            rate = 1.95583,
            updatedAt = null,
            mayBeOutdated = true,
        ),
            onDelete = null,
            onClick = {}
        )
    }
}

@Preview
@Composable
private fun Preview_Delete() {
    FernWalletComponentPreview {
        RateItem(
            rate = RateUi(
                from = "BGN",
                to = "EUR",
                rate = 1.95583,
                updatedAt = java.time.Instant.parse("2026-12-01T10:00:00Z"),
                mayBeOutdated = false,
        ),
            onDelete = { },
            onClick = {}
        )
    }
}
// endregion
