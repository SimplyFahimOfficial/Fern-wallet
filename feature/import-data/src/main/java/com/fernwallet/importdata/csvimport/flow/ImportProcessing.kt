package com.fernwallet.importdata.csvimport.flow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.GradientGreen
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.components.FernDividerLine

@Composable
fun ImportProcessing(
    progressPercent: Int
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(80.dp))

        Text(
            text = stringResource(R.string.please_wait),
            style = UI.typo.h2.style(
                fontWeight = FontWeight.Black
            )
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = "$progressPercent%",
            style = UI.typo.b2.style(
                color = Gray,
                fontWeight = FontWeight.Bold
            )
        )

        Spacer(Modifier.height(24.dp))

        FernDividerLine(
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = stringResource(R.string.importing_the_csv_file),
            style = UI.typo.b2.style(
                fontWeight = FontWeight.Bold
            )
        )

        Spacer(Modifier.height(16.dp))

        ProgressBar(
            progressPercent = progressPercent
        )

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun ProgressBar(
    progressPercent: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .padding(horizontal = 24.dp)
            .background(UI.colors.medium, UI.shapes.rFull),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (progressPercent > 0) {
            Spacer(
                modifier = Modifier
                    .weight(progressPercent.toFloat())
                    .height(32.dp)
                    .background(GradientGreen.asHorizontalBrush(), UI.shapes.rFull),
            )
        }

        val uncompletedPercent = 100 - progressPercent
        if (uncompletedPercent > 0) {
            Spacer(
                modifier = Modifier
                    .weight(uncompletedPercent.toFloat())
            )
        }
    }
}

@Preview
@Composable
private fun Preview() {
    com.fernwallet.legacy.FernWalletPreview {
        ImportProcessing(
            progressPercent = 49
        )
    }
}
