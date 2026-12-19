package com.fernwallet.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.PaparazziScreenshotTest
import com.fernwallet.ui.PaparazziTheme
import com.fernwallet.ui.R
import org.junit.Test
import org.junit.runner.RunWith

/** DSN-02 and DSN-07: the shared bars and states, in both themes. */
@RunWith(TestParameterInjector::class)
class FernComponentsPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {

    @Test
    fun `empty state with and without an action`() {
        snapshot(theme) {
            Column(Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background])) {
                FernEmptyState(
                    icon = R.drawable.ic_notransactions,
                    title = "No transactions",
                    body = "Add your first transaction with the + button.",
                    bottomSpace = 24.dp,
                )
                FernEmptyState(
                    icon = R.drawable.ic_filter_l,
                    title = "No filter",
                    body = "Set a filter to see a report.",
                    bottomSpace = 24.dp,
                ) {
                    FernBottomAction(text = "Set filter", onClick = {}, modifier = Modifier.padding(horizontal = 24.dp))
                }
            }
        }
    }

    @Test
    fun `error state loading rows and bars`() {
        snapshot(theme) {
            Column(Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background])) {
                FernTopBar(title = "Attributions", onBack = {})
                FernErrorState(
                    title = "Could not save",
                    body = "Nothing was changed. Your data is safe.",
                    onRetry = {},
                    bottomSpace = 24.dp,
                )
                FernLoading(placeholderRows = 3, delayMillis = 0)
                FernBottomAction(text = "Save", onClick = {}, enabled = false, modifier = Modifier.padding(16.dp))
            }
        }
    }
}
