package com.fernwallet.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.PaparazziScreenshotTest
import com.fernwallet.ui.PaparazziTheme
import org.junit.Test
import org.junit.runner.RunWith

private data class SampleRow(
    val title: String,
    val secondary: String,
    val amount: String,
    val token: ColorToken,
    val dot: Color?,
)

private val Samples = listOf(
    SampleRow("Groceries", "Everyday · Food", "86.40", ColorToken.Expense, dot = Color(0xFF3F51B5)),
    SampleRow("Salary", "Everyday · Income", "4,250.00", ColorToken.Income, dot = null),
    SampleRow("Transfer to savings", "Everyday → Savings · 8,300.00 INR", "100.00", ColorToken.Transfer, dot = null),
    SampleRow(
        title = "A very long title that goes on and on until there is no room left for it on one line",
        secondary = "Cash · A very long category name that also does not fit",
        amount = "1,234,567.89",
        token = ColorToken.Expense,
        dot = Color(0xFF00897B),
    ),
)

@Composable
private fun SampleRowUi(row: SampleRow) {
    val palette = FernTheme.palette
    Box(Modifier.padding(top = 4.dp).background(palette[ColorToken.Card], RoundedCornerShape(16.dp))) {
        FernTransactionRow(
            title = AnnotatedString(row.title),
            secondary = row.secondary,
            amount = row.amount,
            currency = "USD",
            amountColor = palette[row.token],
            accountDot = row.dot,
            leading = { Box(Modifier.size(24.dp).background(palette[row.token], CircleShape)) },
        )
    }
}

/** DSN-03: the compact row with a long title, a transfer and the account dot. */
@RunWith(TestParameterInjector::class)
class FernTransactionRowPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `rows`() {
        snapshot(theme) {
            Column(
                Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background]).padding(16.dp),
            ) {
                Samples.forEach { SampleRowUi(it) }
            }
        }
    }
}
