package com.fernwallet.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.design.system.FernMaterial3Theme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.PaparazziTheme
import com.fernwallet.ui.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

enum class LargeFont(val scale: Float) { X1_5(1.5f), X2_0(2.0f) }

/**
 * The shared components and the Material text roles at 150% and 200% font size (the system's largest settings):
 * nothing may overlap or run off the screen, long titles end in an ellipsis, amounts are never cut.
 */
@RunWith(TestParameterInjector::class)
class FernLargeFontPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
    @param:TestParameter
    private val font: LargeFont,
) {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_6_PRO.copy(fontScale = font.scale),
        showSystemUi = true,
        maxPercentDifference = 0.001,
    )

    private fun snapshot(content: @Composable () -> Unit) = paparazzi.snapshot {
        FernMaterial3Theme(dark = theme == PaparazziTheme.Dark, isTrueBlack = false) {
            Column(Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background])) { content() }
        }
    }

    @Test
    fun `bars and states`() = snapshot {
        FernTopBar(title = "A screen title that is far too long for one line", onBack = {})
        FernEmptyState(
            icon = R.drawable.ic_notransactions,
            title = "No transactions this month",
            body = "Add your first transaction with the plus button, or change the period.",
            topSpace = 8.dp,
            bottomSpace = 8.dp,
        )
        FernErrorState(
            title = "Could not save",
            body = "Nothing was changed. Your data is safe.",
            onRetry = {},
            bottomSpace = 8.dp,
        )
        FernBottomAction(text = "I accept and agree", onClick = {}, modifier = Modifier.padding(16.dp))
    }

    @Test
    fun `rows and text roles`() = snapshot {
        val palette = FernTheme.palette
        listOf(
            Triple("Groceries", "Everyday · Food", "86.40"),
            Triple("A very long title that goes on and on until no room is left", "Cash · Category", "1,234,567.89"),
        ).forEach { (title, secondary, amount) ->
            Box(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .background(palette[ColorToken.Card], RoundedCornerShape(16.dp)),
            ) {
                FernTransactionRow(
                    title = AnnotatedString(title),
                    secondary = secondary,
                    amount = amount,
                    currency = "USD",
                    amountColor = palette[ColorToken.Expense],
                    leading = { Box(Modifier.size(24.dp).background(palette[ColorToken.Expense], CircleShape)) },
                )
            }
        }
        val type = MaterialTheme.typography
        Column(Modifier.padding(16.dp)) {
            Text("Title large", style = type.titleLarge, color = palette[ColorToken.TextPrimary])
            Text("Body large, the text of a field", style = type.bodyLarge, color = palette[ColorToken.TextPrimary])
            Text("Body small, the supporting text", style = type.bodySmall, color = palette[ColorToken.TextSecondary])
            Text("Label large", style = type.labelLarge, color = palette[ColorToken.TextPrimary])
        }
    }
}
