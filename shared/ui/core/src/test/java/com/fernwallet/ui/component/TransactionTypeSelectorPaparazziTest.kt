package com.fernwallet.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fernwallet.base.model.TransactionType
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernTheme
import com.fernwallet.design.system.appearance.get
import com.fernwallet.ui.PaparazziScreenshotTest
import com.fernwallet.ui.PaparazziTheme
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import org.junit.Test
import org.junit.runner.RunWith

/** The inline type selector: three types for a transaction, two for a planned payment. */
@RunWith(TestParameterInjector::class)
class TransactionTypeSelectorPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    @Test
    fun `income expense and transfer, and without transfer`() {
        snapshot(theme) {
            // The theme alone only swaps the Material colours: the screen behind must follow it too, or the light
            // snapshot is a light control on a dark page.
            Column(
                Modifier.fillMaxSize().background(FernTheme.palette[ColorToken.Background]).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TransactionTypeSelector(type = TransactionType.EXPENSE, onSelect = {})
                TransactionTypeSelector(type = TransactionType.TRANSFER, onSelect = {})
                TransactionTypeSelector(type = TransactionType.INCOME, onSelect = {}, includeTransfer = false)
            }
        }
    }
}
